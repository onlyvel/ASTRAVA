package dev.astrava.content

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** One pack found in an import, as a self-contained archive ready to keep. */
data class PackFile(
    val archive: File,
    val manifest: String,
    val langName: String? = null,
    val langDescription: String? = null,
    val isWorldTemplate: Boolean = false
)

data class WorldFile(
    val archive: File,
    val level: LevelInfo,
    val behaviorPacks: Int,
    val resourcePacks: Int
)

data class Inspection(val packs: List<PackFile> = emptyList(), val world: WorldFile? = null)

/** A problem with the file itself, worded for the person importing it. */
class ContentException(message: String) : IOException(message)

/**
 * Works out what a .mcpack, .mcaddon, .mcworld or .zip holds. Nothing is unpacked
 * to disk under a name taken from the archive: packs and worlds that sit inside a
 * folder are re-zipped into files ASTRA names itself.
 */
class ArchiveInspector(
    private val workDirectory: File,
    private val maxUnpackedBytes: Long = 2L * 1024 * 1024 * 1024
) {
    private var written = 0L
    private var files = 0

    fun inspect(source: File): Inspection {
        written = 0L
        val result = inspect(source, nested = false)
        if (result.world == null && result.packs.isEmpty()) {
            throw ContentException("No pack manifest or world data was found in this file.")
        }
        return result
    }

    private fun inspect(source: File, nested: Boolean): Inspection = open(source).use { zip ->
        val entries = safeEntries(zip)
        worldRoot(entries)?.let { root -> return@use Inspection(world = world(source, zip, entries, root)) }

        val packs = mutableListOf<PackFile>()
        val roots = packRoots(entries)
        for (root in roots) {
            val wholeFile = root.isEmpty()
            val archive = if (wholeFile) source else repack(zip, entries, root, "mcpack")
            packs += pack(zip, entries, root, archive)
        }
        // An .mcaddon is often a zip of .mcpack files.
        if (!nested && roots.none { it.isEmpty() }) {
            for ((name, entry) in entries) {
                val extension = name.substringAfterLast('.', "").lowercase()
                if (extension != "mcpack" && extension != "mcaddon") continue
                if (roots.any { name.startsWith(it) }) continue
                val inner = nextFile("zip")
                zip.getInputStream(entry).use { input -> write(input, inner) }
                packs += inspect(inner, nested = true).packs
            }
        }
        if (packs.size > MAX_PACKS) throw ContentException("This file holds more than $MAX_PACKS packs.")
        Inspection(packs = packs)
    }

    private fun open(source: File): ZipFile = try {
        ZipFile(source)
    } catch (_: ZipException) {
        throw ContentException("This file is not a readable pack or world archive.")
    }

    /** File entries by their forward-slash path; refuses paths that climb out of the archive. */
    private fun safeEntries(zip: ZipFile): Map<String, ZipEntry> {
        val result = LinkedHashMap<String, ZipEntry>()
        val all = zip.entries()
        while (all.hasMoreElements()) {
            val entry = all.nextElement()
            if (entry.isDirectory) continue
            val name = entry.name.replace('\\', '/')
            if (name.startsWith("/") || name.split('/').any { it == ".." } || ':' in name.substringBefore('/')) {
                throw ContentException("This archive contains unsafe file paths and was not imported.")
            }
            result[name] = entry
            if (result.size > MAX_ENTRIES) throw ContentException("This archive holds too many files.")
        }
        return result
    }

    /** The folder holding `level.dat`, unless it belongs to a world template pack. */
    private fun worldRoot(entries: Map<String, ZipEntry>): String? {
        val root = entries.keys
            .filter { it == "level.dat" || (it.endsWith("/level.dat") && it.count { c -> c == '/' } == 1) }
            .map { it.removeSuffix("level.dat") }
            .singleOrNull() ?: return null
        return root.takeIf { "${it}manifest.json" !in entries }
    }

    /** Folders with their own manifest.json, outermost first, at most two folders deep. */
    private fun packRoots(entries: Map<String, ZipEntry>): List<String> {
        val candidates = entries.keys
            .filter { it == "manifest.json" || it.endsWith("/manifest.json") }
            .filterNot { it.startsWith("__MACOSX/") }
            .map { it.removeSuffix("manifest.json") }
            .filter { root -> root.count { it == '/' } <= 2 }
            .sortedBy { it.length }
        val roots = mutableListOf<String>()
        for (candidate in candidates) {
            if (roots.none { candidate.startsWith(it) }) roots += candidate
        }
        return roots
    }

    private fun pack(zip: ZipFile, entries: Map<String, ZipEntry>, root: String, archive: File): PackFile {
        val manifest = text(zip, entries.getValue("${root}manifest.json"), MAX_MANIFEST_BYTES)
            ?: throw ContentException("A manifest.json in this file is larger than 256 KiB.")
        val lang = entries["${root}texts/en_US.lang"]
            ?: entries.entries.firstOrNull {
                it.key.startsWith("${root}texts/en_") && it.key.endsWith(".lang")
            }?.value
        val strings = lang?.let { text(zip, it, MAX_LANG_BYTES) }?.let(::langStrings).orEmpty()
        return PackFile(
            archive = archive,
            manifest = manifest,
            langName = strings["pack.name"],
            langDescription = strings["pack.description"],
            isWorldTemplate = "${root}level.dat" in entries
        )
    }

    private fun world(source: File, zip: ZipFile, entries: Map<String, ZipEntry>, root: String): WorldFile {
        val level = entries.getValue("${root}level.dat").let { entry ->
            bytes(zip, entry, MAX_LEVEL_BYTES)?.let(LevelDat::parse) ?: LevelInfo()
        }
        val storedName = entries["${root}levelname.txt"]
            ?.let { text(zip, it, MAX_NAME_BYTES) }?.lineSequence()?.firstOrNull()?.trim()
        fun packsIn(folder: String) = entries.keys.count {
            it.startsWith("$root$folder/") && it.endsWith("/manifest.json") &&
                it.removePrefix("$root$folder/").count { c -> c == '/' } == 1
        }
        return WorldFile(
            archive = if (root.isEmpty()) source else repack(zip, entries, root, "mcworld"),
            level = level.copy(levelName = level.levelName?.takeIf { it.isNotBlank() } ?: storedName),
            behaviorPacks = packsIn("behavior_packs"),
            resourcePacks = packsIn("resource_packs")
        )
    }

    private fun repack(zip: ZipFile, entries: Map<String, ZipEntry>, root: String, extension: String): File {
        val target = nextFile(extension)
        ZipOutputStream(FileOutputStream(target).buffered()).use { output ->
            for ((name, entry) in entries) {
                if (!name.startsWith(root)) continue
                output.putNextEntry(ZipEntry(name.removePrefix(root)))
                zip.getInputStream(entry).use { copy(it, output) }
                output.closeEntry()
            }
        }
        return target
    }

    private fun nextFile(extension: String): File {
        check(workDirectory.isDirectory || workDirectory.mkdirs()) { "Unable to create a working folder." }
        files += 1
        return File(workDirectory, "part-$files.$extension")
    }

    private fun write(input: InputStream, target: File) =
        FileOutputStream(target).use { copy(input, it) }

    /** Counts what is actually unpacked; the sizes an archive declares can be false. */
    private fun copy(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) return
            written += count
            if (written > maxUnpackedBytes) throw ContentException("This archive unpacks to too much data.")
            output.write(buffer, 0, count)
        }
    }

    /** Null when the entry is larger than [limit]. */
    private fun bytes(zip: ZipFile, entry: ZipEntry, limit: Int): ByteArray? =
        zip.getInputStream(entry).use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (output.size() + count > limit) return@use null
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }

    private fun text(zip: ZipFile, entry: ZipEntry, limit: Int): String? =
        bytes(zip, entry, limit)?.toString(Charsets.UTF_8)

    private fun langStrings(file: String): Map<String, String> = file.removePrefix("\uFEFF")
        .lineSequence()
        .filterNot { it.startsWith("##") || '=' !in it }
        .associate { line ->
            line.substringBefore('=').trim() to
                line.substringAfter('=').substringBefore("\t#").substringBefore("##").trim()
        }

    private companion object {
        const val MAX_ENTRIES = 30_000
        const val MAX_PACKS = 40
        const val MAX_MANIFEST_BYTES = 256 * 1024
        const val MAX_LANG_BYTES = 1024 * 1024
        const val MAX_LEVEL_BYTES = 4 * 1024 * 1024
        const val MAX_NAME_BYTES = 4 * 1024
    }
}
