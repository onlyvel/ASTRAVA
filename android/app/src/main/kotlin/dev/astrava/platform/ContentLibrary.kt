package dev.astrava.platform

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dev.astrava.content.ArchiveInspector
import dev.astrava.content.ContentException
import dev.astrava.content.HistoryEntry
import dev.astrava.content.HistoryKind
import dev.astrava.content.HistoryOutcome
import dev.astrava.content.HistoryStore
import dev.astrava.content.ImportReport
import dev.astrava.content.PackFile
import dev.astrava.content.WorldFile
import dev.astrava.diagnostics.AstraLog
import dev.astrava.runtime.AstravaRuntime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.coroutineContext

/**
 * The files behind ASTRA's library. System Core owns the records; this class owns
 * the archives in ASTRA's private storage and keeps the two in step. Content only
 * arrives through a document the user picked or a download they started, and
 * nothing of Minecraft's is read.
 */
class ContentLibrary(
    context: Context,
    private val runtime: AstravaRuntime
) {
    private val appContext = context.applicationContext
    private val lock = Mutex()
    private val staging get() = File(appContext.filesDir, STAGING_DIRECTORY)

    /** Imports and downloads, newest first. */
    val history = HistoryStore(File(appContext.filesDir, HISTORY_FILE))

    data class Usage(val packs: Long, val worlds: Long, val temporary: Long, val free: Long)

    /** Icons, screenshots and GitHub answers kept to save requests. */
    private val networkCache get() = File(appContext.filesDir, NETWORK_DIRECTORY)

    /** Brings in a document the user picked. */
    suspend fun import(uri: Uri): ImportReport = lock.withLock {
        withContext(Dispatchers.IO) {
            require(uri.scheme == "content") { "Select a document using Android's file picker." }
            val (name, size) = describe(uri)
            var copied = 0L
            try {
                val report = staged(name, size, uri.toString()) { target ->
                    copyBounded(uri, target)
                    copied = target.length()
                }
                record(name, report, copied)
                report
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                history.add(
                    HistoryEntry(
                        HistoryKind.IMPORT, HistoryOutcome.FAILED, name,
                        error.message ?: "Import failed.", "device", copied
                    )
                )
                throw error
            }
        }
    }

    /**
     * Brings in a verified download. The file is moved, not copied, and the
     * caller records it in the download history.
     */
    suspend fun importDownload(file: File, name: String): ImportReport = lock.withLock {
        withContext(Dispatchers.IO) {
            staged(name, file.length(), null) { target ->
                if (!file.renameTo(target)) file.copyTo(target, overwrite = true)
            }
        }
    }

    /**
     * Places one archive in the staging folder, works out what it holds and adds
     * it. The file's content decides what it is, not its name.
     */
    private suspend fun staged(
        name: String,
        size: Long?,
        sourceUri: String?,
        place: (File) -> Unit
    ): ImportReport {
        staging.deleteRecursively()
        check(staging.mkdirs()) { "Unable to create ASTRA working storage." }
        try {
            // The copy, plus room to re-pack what is inside it.
            requireSpace((size ?: 0L) * 3)
            val source = File(staging, "source.zip")
            place(source)
            val budget = (appContext.filesDir.usableSpace - SPACE_MARGIN)
                .coerceIn(0L, MAX_UNPACKED_BYTES)
            val inspection = ArchiveInspector(staging, budget).inspect(source)
            coroutineContext.ensureActive()
            var report = ImportReport()
            // Records and files are committed together even if the screen goes away.
            withContext(NonCancellable) {
                inspection.world?.let { report = addWorld(it, name, report) }
                for (pack in inspection.packs) report = addPack(pack, name, sourceUri, report)
            }
            AstraLog.info("Import of $name: ${report.message()}")
            return report
        } catch (error: Exception) {
            AstraLog.error("Import of $name failed", error)
            throw error
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun record(name: String, report: ImportReport, size: Long) {
        val outcome = when {
            report.isFailure -> HistoryOutcome.FAILED
            report.changedLibrary -> HistoryOutcome.COMPLETED
            else -> HistoryOutcome.SKIPPED
        }
        history.add(HistoryEntry(HistoryKind.IMPORT, outcome, name, report.message(), "device", size))
    }

    /** Changes the name ASTRA shows; the pack file is untouched. */
    suspend fun renamePack(id: String, name: String) = lock.withLock {
        withContext(Dispatchers.IO) {
            require(isId(id)) { "Unknown item." }
            val response = runtime.dispatch("resource.rename", JSONObject().put("id", id).put("name", name))
            check(response.optString("status") == "ok") { errorMessage(response) }
        }
    }

    private suspend fun addPack(pack: PackFile, fileName: String, sourceUri: String?, report: ImportReport): ImportReport {
        val label = pack.langName ?: manifestName(pack.manifest) ?: fileName
        val size = pack.archive.length()
        val response = runtime.dispatch(
            "resource.import",
            JSONObject()
                .put("manifest_json", pack.manifest)
                .put("source_uri", sourceUri ?: JSONObject.NULL)
                .put("display_name", pack.langName ?: JSONObject.NULL)
                .put("display_description", pack.langDescription ?: JSONObject.NULL)
                .put("size_bytes", size)
        )
        if (response.optString("status") != "ok") {
            return if (errorCode(response) == "DUPLICATE_RESOURCE") {
                report.copy(skipped = report.skipped + label)
            } else {
                report.copy(failed = report.failed + "$label (${errorMessage(response)})")
            }
        }
        val data = response.getJSONObject("data")
        val record = data.getJSONObject("resource")
        val id = record.getString("id")
        check(isId(id)) { "System Core returned an invalid resource ID." }
        val name = record.optString("name", label)
        val replaced = data.optBoolean("replaced")
        val directory = packDirectory()
        val target = File(directory, "$id.${if (pack.isWorldTemplate) "mctemplate" else "mcpack"}")
        if (!store(pack.archive, target)) {
            if (!replaced) runtime.dispatch("resource.remove", JSONObject().put("id", id))
            return report.copy(failed = report.failed + "$name (the file could not be stored)")
        }
        return if (replaced) report.copy(updated = report.updated + name)
        else report.copy(added = report.added + name)
    }

    private suspend fun addWorld(world: WorldFile, fileName: String, report: ImportReport): ImportReport {
        val level = world.level
        val fallback = fileName.substringBeforeLast('.')
        val response = runtime.dispatch(
            "world.add",
            JSONObject()
                .put("level_name", level.levelName ?: fallback)
                .put("game_mode", level.gameMode ?: JSONObject.NULL)
                .put("last_played_unix", level.lastPlayedUnix ?: JSONObject.NULL)
                .put("game_version", level.gameVersion ?: JSONObject.NULL)
                .put("size_bytes", world.archive.length())
                .put("behavior_packs", world.behaviorPacks)
                .put("resource_packs", world.resourcePacks)
        )
        val label = level.levelName ?: fallback
        if (response.optString("status") != "ok") {
            return if (errorCode(response) == "DUPLICATE_WORLD") {
                report.copy(skipped = report.skipped + label)
            } else {
                report.copy(failed = report.failed + "$label (${errorMessage(response)})")
            }
        }
        val record = response.getJSONObject("data").getJSONObject("world")
        val id = record.getString("id")
        check(isId(id)) { "System Core returned an invalid world ID." }
        if (!store(world.archive, File(worldDirectory(), "$id.mcworld"))) {
            runtime.dispatch("world.remove", JSONObject().put("id", id))
            return report.copy(failed = report.failed + "$label (the file could not be stored)")
        }
        return report.copy(worlds = report.worlds + record.optString("name", label))
    }

    /** Forgets a pack and deletes ASTRA's copy. A copy already in Minecraft is unaffected. */
    suspend fun removePack(id: String) = remove("resource.remove", id) {
        packFiles(appContext, id).forEach { it.delete() }
    }

    suspend fun removeWorld(id: String) = remove("world.remove", id) {
        File(worldDirectory(), "$id.mcworld").delete()
    }

    private suspend fun remove(action: String, id: String, deleteFiles: () -> Unit) = lock.withLock {
        withContext(Dispatchers.IO + NonCancellable) {
            require(isId(id)) { "Unknown item." }
            val response = runtime.dispatch(action, JSONObject().put("id", id))
            check(response.optString("status") == "ok") { errorMessage(response) }
            deleteFiles()
            AstraLog.info("$action $id")
        }
    }

    /** Clears what an interrupted import or export left behind, and on request the network cache. */
    suspend fun cleanUp(includeNetworkCache: Boolean = false) = lock.withLock {
        withContext(Dispatchers.IO) {
            if (includeNetworkCache) networkCache.deleteRecursively()
            staging.deleteRecursively()
            appContext.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
            packDirectory().listFiles { file -> file.name.endsWith(".part") }?.forEach { it.delete() }
            // Written by earlier builds; file names now carry the same information.
            File(appContext.filesDir, "resource-archive-index.json").delete()
            Unit
        }
    }

    suspend fun usage(): Usage = withContext(Dispatchers.IO) {
        Usage(
            packs = sizeOf(packDirectory()),
            worlds = sizeOf(worldDirectory()),
            temporary = sizeOf(staging) + sizeOf(appContext.cacheDir) + sizeOf(networkCache),
            free = appContext.filesDir.usableSpace
        )
    }

    private fun packDirectory() = File(appContext.filesDir, PACK_DIRECTORY).apply { mkdirs() }

    private fun worldDirectory() = File(appContext.filesDir, WORLD_DIRECTORY).apply { mkdirs() }

    /** Same volume, so this is a rename and replaces an older file of the same pack. */
    private fun store(source: File, target: File): Boolean {
        val stored = source.renameTo(target)
        if (stored && target.extension != "mcworld") {
            packFiles(appContext, target.nameWithoutExtension)
                .filter { it.name != target.name }
                .forEach { it.delete() }
        }
        return stored
    }

    private fun sizeOf(file: File): Long = file.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    private fun requireSpace(bytes: Long) {
        if (appContext.filesDir.usableSpace < bytes + SPACE_MARGIN) {
            throw ContentException("Not enough free storage to import this file.")
        }
    }

    private fun describe(uri: Uri): Pair<String, Long?> {
        appContext.contentResolver.query(
            uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameColumn = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeColumn = cursor.getColumnIndex(OpenableColumns.SIZE)
                val name = if (nameColumn >= 0) cursor.getString(nameColumn) else null
                val size = if (sizeColumn >= 0 && !cursor.isNull(sizeColumn)) cursor.getLong(sizeColumn) else null
                if (!name.isNullOrBlank()) return name to size
            }
        }
        throw ContentException("Unable to read the selected document name.")
    }

    private fun copyBounded(uri: Uri, destination: File) {
        val input = appContext.contentResolver.openInputStream(uri)
            ?: throw IOException("Android could not open the selected document.")
        input.use { source ->
            FileOutputStream(destination).use { output ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    total += count
                    if (total > MAX_ARCHIVE_BYTES) throw ContentException("The file is larger than the 1 GiB limit.")
                    if (total % (16 * 1024 * 1024) < count) requireSpace(0)
                    output.write(buffer, 0, count)
                }
                output.fd.sync()
            }
        }
        if (destination.length() == 0L) throw ContentException("The selected file is empty.")
    }

    private fun manifestName(manifest: String): String? = runCatching {
        JSONObject(manifest).getJSONObject("header").getString("name").takeIf { it != "pack.name" }
    }.getOrNull()

    private fun errorCode(response: JSONObject) = response.optJSONObject("error")?.optString("code")

    private fun errorMessage(response: JSONObject) =
        response.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
            ?: "System Core rejected it"

    companion object {
        private const val STAGING_DIRECTORY = "staging"
        private const val PACK_DIRECTORY = "resources/imports"
        private const val WORLD_DIRECTORY = "worlds"
        private const val HISTORY_FILE = "history/history.json"
        const val NETWORK_DIRECTORY = "network"
        private const val MAX_ARCHIVE_BYTES = 1024L * 1024 * 1024
        private const val MAX_UNPACKED_BYTES = 2L * 1024 * 1024 * 1024
        private const val SPACE_MARGIN = 64L * 1024 * 1024

        private fun isId(id: String) = runCatching { UUID.fromString(id) }.isSuccess

        private fun packFiles(context: Context, id: String): List<File> = listOf("mcpack", "mctemplate")
            .map { File(File(context.filesDir, PACK_DIRECTORY), "$id.$it") }
            .filter { it.isFile }

        /** The archive ASTRA stored for a pack, or null if it has none. */
        fun packArchive(context: Context, id: String): File? =
            if (isId(id)) packFiles(context, id).firstOrNull() else null

        fun worldArchive(context: Context, id: String): File? =
            if (isId(id)) File(File(context.filesDir, WORLD_DIRECTORY), "$id.mcworld").takeIf { it.isFile } else null
    }
}
