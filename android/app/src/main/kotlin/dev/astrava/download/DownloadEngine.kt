package dev.astrava.download

import dev.astrava.net.Http
import dev.astrava.net.HttpResponse
import dev.astrava.net.UrlPolicy
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

/** One release file to fetch, with what GitHub says it should be. */
data class DownloadSpec(
    val id: String,
    val url: String,
    val fileName: String,
    val size: Long,
    val sha256: String?,
    val title: String,
    /** Where it came from, such as `github:owner/repo@v1.0`. */
    val source: String
) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("url", url).put("file_name", fileName)
        .put("size", size).put("sha256", sha256 ?: "").put("title", title).put("source", source)

    companion object {
        fun fromJson(json: JSONObject) = DownloadSpec(
            id = json.getString("id"),
            url = json.getString("url"),
            fileName = json.getString("file_name"),
            size = json.getLong("size"),
            sha256 = json.optString("sha256").ifEmpty { null },
            title = json.getString("title"),
            source = json.optString("source")
        )
    }
}

sealed class DownloadException(message: String) : IOException(message) {
    /** The connection failed; what arrived is kept and can be resumed. */
    class Interrupted(detail: String) : DownloadException("The download was interrupted ($detail).")
    class Unavailable : DownloadException("This file is no longer available on GitHub.")
    class RateLimited : DownloadException("GitHub is limiting downloads from this network. Try again later.")
    class Corrupt(detail: String) : DownloadException("The downloaded file is not what GitHub listed: $detail.")
    class NoSpace : DownloadException("Not enough free storage for this download.")
}

/**
 * Fetches a release asset straight from GitHub's download address into ASTRA's
 * private storage, resuming a partial file, and checks it before handing it over.
 */
class DownloadEngine(
    private val directory: File,
    private val policy: UrlPolicy = UrlPolicy.GITHUB_DOWNLOAD,
    private val maxBytes: Long = 1024L * 1024 * 1024,
    private val spaceMargin: Long = 64L * 1024 * 1024,
    private val retryDelays: List<Long> = listOf(1_000, 3_000, 8_000)
) {
    private fun part(id: String) = File(directory, "$id.part")
    private fun meta(id: String) = File(directory, "$id.json")

    fun done(id: String) = File(directory, "$id.done")

    fun bytesOnDisk(id: String): Long = done(id).takeIf { it.isFile }?.length() ?: part(id).length()

    /** Downloads recorded on disk and not yet discarded. */
    fun pending(): List<DownloadSpec> = directory.listFiles { file -> file.extension == "json" }.orEmpty()
        .sortedBy { it.lastModified() }
        .mapNotNull { file ->
            runCatching { DownloadSpec.fromJson(JSONObject(file.readText()).getJSONObject("spec")) }.getOrNull()
        }

    /** Records the download so it survives the app being closed. */
    fun remember(spec: DownloadSpec) {
        check(isId(spec.id)) { "Invalid download ID." }
        check(directory.isDirectory || directory.mkdirs()) { "Unable to create the downloads folder." }
        if (!meta(spec.id).isFile) writeMeta(spec, null)
    }

    fun discard(id: String) {
        if (!isId(id)) return
        part(id).delete()
        done(id).delete()
        meta(id).delete()
    }

    /** Returns the complete, checked file. Cancelling the coroutine keeps the part. */
    suspend fun fetch(spec: DownloadSpec, onProgress: (Long, Long) -> Unit = { _, _ -> }): File {
        if (spec.size > maxBytes) throw DownloadException.Corrupt("it is larger than ASTRA accepts")
        remember(spec)
        done(spec.id).takeIf { it.isFile && it.length() == spec.size }?.let { return it }
        var failures = 0
        while (true) {
            val before = part(spec.id).length()
            try {
                transfer(spec, onProgress)
                return verify(spec)
            } catch (error: DownloadException.Interrupted) {
                // A connection that keeps delivering is not given up on.
                failures = if (part(spec.id).length() > before) 1 else failures + 1
                if (failures > retryDelays.size) throw error
                delay(retryDelays[failures - 1])
            }
        }
    }

    private suspend fun transfer(spec: DownloadSpec, onProgress: (Long, Long) -> Unit, restarted: Boolean = false) {
        val part = part(spec.id)
        if (spec.size > 0 && part.length() > spec.size) part.delete()
        var have = part.length()
        if (spec.size > 0 && have == spec.size) return
        if (directory.usableSpace < (spec.size - have).coerceAtLeast(0) + spaceMargin) throw DownloadException.NoSpace()

        val etag = runCatching { JSONObject(meta(spec.id).readText()).optString("etag") }.getOrDefault("")
        val headers = buildMap {
            put("Accept", "application/octet-stream")
            // Ranges count bytes of the file itself, so nothing may compress it on the way.
            put("Accept-Encoding", "identity")
            if (have > 0) {
                put("Range", "bytes=$have-")
                if (etag.isNotEmpty()) put("If-Range", etag)
            }
        }
        val response = io { Http.open(spec.url, policy, headers = headers) }
        response.use {
            when (response.code) {
                200 -> have = 0
                206 -> if (response.header("Content-Range")?.startsWith("bytes $have-") != true) {
                    return restart(spec, onProgress, restarted)
                }
                416 -> return restart(spec, onProgress, restarted)
                404, 410 -> {
                    part.delete()
                    throw DownloadException.Unavailable()
                }
                403, 429 -> throw DownloadException.RateLimited()
                else -> throw DownloadException.Interrupted("HTTP ${response.code}")
            }
            writeMeta(spec, response.header("ETag")?.takeIf { !it.startsWith("W/") })
            copy(spec, response, part, have, onProgress)
        }
    }

    private suspend fun restart(spec: DownloadSpec, onProgress: (Long, Long) -> Unit, restarted: Boolean) {
        if (restarted) throw DownloadException.Interrupted("the server would not resume")
        part(spec.id).delete()
        transfer(spec, onProgress, restarted = true)
    }

    private suspend fun copy(
        spec: DownloadSpec,
        response: HttpResponse,
        part: File,
        start: Long,
        onProgress: (Long, Long) -> Unit
    ) {
        var total = start
        var reported = start
        val buffer = ByteArray(64 * 1024)
        val context = currentCoroutineContext()
        val input = io { response.stream() }
        FileOutputStream(part, start > 0).use { output ->
            input.use {
                while (true) {
                    context.ensureActive()
                    val count = io { input.read(buffer) }
                    if (count < 0) break
                    total += count
                    if (total > maxBytes || (spec.size > 0 && total > spec.size)) {
                        output.close()
                        part.delete()
                        throw DownloadException.Corrupt("it is longer than listed")
                    }
                    try {
                        output.write(buffer, 0, count)
                    } catch (_: IOException) {
                        throw DownloadException.NoSpace()
                    }
                    if (total - reported >= 256 * 1024) {
                        reported = total
                        onProgress(total, spec.size)
                    }
                }
                output.fd.sync()
            }
        }
        onProgress(total, spec.size)
        if (spec.size > 0 && total < spec.size) throw DownloadException.Interrupted("the connection closed early")
    }

    private fun verify(spec: DownloadSpec): File {
        val part = part(spec.id)
        fun reject(reason: String): Nothing {
            part.delete()
            throw DownloadException.Corrupt(reason)
        }
        if (spec.size > 0 && part.length() != spec.size) reject("its size differs")
        if (!isZip(part)) reject("it is not a pack or world archive")
        spec.sha256?.let { expected ->
            if (!sha256(part).equals(expected, ignoreCase = true)) reject("its checksum differs")
        }
        val target = done(spec.id)
        target.delete()
        check(part.renameTo(target)) { "Unable to keep the downloaded file." }
        return target
    }

    private fun writeMeta(spec: DownloadSpec, etag: String?) {
        try {
            meta(spec.id).writeText(JSONObject().put("spec", spec.toJson()).put("etag", etag ?: "").toString())
        } catch (_: IOException) {
            throw DownloadException.NoSpace()
        } catch (_: JSONException) {
            throw DownloadException.Corrupt("its description cannot be stored")
        }
    }

    private inline fun <T> io(block: () -> T): T = try {
        block()
    } catch (error: DownloadException) {
        throw error
    } catch (error: IOException) {
        throw DownloadException.Interrupted(error.javaClass.simpleName)
    }

    private fun isZip(file: File): Boolean = file.inputStream().use { input ->
        val head = ByteArray(4)
        input.read(head) == 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() &&
            head[2] == 3.toByte() && head[3] == 4.toByte()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun isId(id: String) = id.isNotEmpty() && id.length <= 80 && id.all { it.isLetterOrDigit() || it == '-' }
}
