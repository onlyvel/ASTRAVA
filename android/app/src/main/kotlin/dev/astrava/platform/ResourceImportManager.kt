package dev.astrava.platform

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import dev.astrava.runtime.AstravaRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import java.util.zip.ZipFile

/**
 * Imports Bedrock .mcpack/.mcaddon archives into ASTRAVA-owned private storage.
 *
 * The source document is opened only through the URI explicitly selected by
 * the user. No Minecraft-owned directories or app data are accessed.
 */
class ResourceImportManager(
    context: Context,
    private val runtime: AstravaRuntime
) {
    private val appContext = context.applicationContext
    private val importMutex = Mutex()

    suspend fun import(uri: Uri): JSONObject = importMutex.withLock {
        withContext(Dispatchers.IO) {
            require(uri.scheme == "content") { "Select a document using Android's file picker." }

            val displayName = queryDisplayName(uri)
            val extension = displayName.substringAfterLast('.', "").lowercase()
            require(extension == "mcpack") {
                "This import flow currently supports .mcpack files. .mcaddon and .mcworld need dedicated multi-pack/world import handling."
            }

            val importDirectory = File(appContext.filesDir, IMPORT_DIRECTORY)
            check(importDirectory.exists() || importDirectory.mkdirs()) {
                "Unable to create ASTRAVA resource storage."
            }

            val temporaryFile = File.createTempFile("import-", ".part", importDirectory)
            try {
                copyBounded(uri, temporaryFile)
                val manifest = readRootManifest(temporaryFile)
                val response = runtime.dispatch(
                    "resource.import",
                    JSONObject()
                        .put("manifest_json", manifest)
                        .put("source_uri", uri.toString())
                )
                check(response.optString("status") == "ok") {
                    response.optJSONObject("error")?.optString("message")
                        ?.takeIf { it.isNotBlank() }
                        ?: "System Core rejected the resource."
                }

                val record = response.optJSONObject("data")?.optJSONObject("resource")
                    ?: error("System Core returned no resource record.")
                val resourceId = record.optString("id")
                check(runCatching { UUID.fromString(resourceId) }.isSuccess) {
                    "System Core returned an invalid resource ID."
                }

                val finalFile = File(importDirectory, "$resourceId.$extension")
                check(!finalFile.exists() && temporaryFile.renameTo(finalFile)) {
                    "Unable to finalize the imported archive."
                }

                try {
                    updateArchiveIndex(resourceId, finalFile.name)
                } catch (error: Exception) {
                    finalFile.delete()
                    runtime.dispatch(
                        "resource.remove",
                        JSONObject().put("id", resourceId)
                    )
                    throw error
                }
                JSONObject(response.toString())
            } catch (error: Throwable) {
                temporaryFile.delete()
                throw error
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String {
        appContext.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) {
                    return cursor.getString(index)?.takeIf { it.isNotBlank() }
                        ?: error("The selected document has no filename.")
                }
            }
        }
        error("Unable to read the selected document name.")
    }

    private fun copyBounded(uri: Uri, destination: File) {
        val input = appContext.contentResolver.openInputStream(uri)
            ?: throw IOException("Android could not open the selected document.")
        input.use { source ->
            FileOutputStream(destination).use { output ->
                val buffer = ByteArray(COPY_BUFFER_BYTES)
                var total = 0L
                while (true) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_ARCHIVE_BYTES) {
                        "Archive exceeds the 512 MiB import limit."
                    }
                    output.write(buffer, 0, count)
                }
                output.fd.sync()
            }
        }
        check(destination.length() > 0L) { "The selected archive is empty." }
    }

    private fun readRootManifest(archive: File): String {
        ZipFile(archive).use { zip ->
            val entry = zip.getEntry("manifest.json")
                ?: throw IllegalArgumentException("Archive must contain manifest.json at its root.")
            require(!entry.isDirectory) { "manifest.json must be a file." }
            if (entry.size > MAX_MANIFEST_BYTES) {
                throw IllegalArgumentException("manifest.json exceeds the 256 KiB limit.")
            }

            zip.getInputStream(entry).use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                var total = 0
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    require(total <= MAX_MANIFEST_BYTES) {
                        "manifest.json exceeds the 256 KiB limit."
                    }
                    output.write(buffer, 0, count)
                }
                return output.toString(Charsets.UTF_8.name())
            }
        }
    }

    private fun updateArchiveIndex(resourceId: String, filename: String) {
        val indexFile = File(appContext.filesDir, ARCHIVE_INDEX)
        val temporaryIndex = File(appContext.filesDir, "$ARCHIVE_INDEX.tmp")
        val index = if (indexFile.exists()) {
            JSONObject(indexFile.readText())
        } else {
            JSONObject()
        }
        index.put(resourceId, filename)
        FileOutputStream(temporaryIndex).use { output ->
            output.write(index.toString().toByteArray(Charsets.UTF_8))
            output.fd.sync()
        }
        check(temporaryIndex.renameTo(indexFile)) {
            "Unable to save the resource archive index."
        }
    }

    companion object {
        private const val IMPORT_DIRECTORY = "resources/imports"
        private const val ARCHIVE_INDEX = "resource-archive-index.json"
        private const val MAX_ARCHIVE_BYTES = 512L * 1024L * 1024L
        private const val MAX_MANIFEST_BYTES = 256 * 1024
        private const val COPY_BUFFER_BYTES = 64 * 1024
    }
}
