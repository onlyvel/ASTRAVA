package dev.astrava.net

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** Which addresses a request may go to, redirects included. */
fun interface UrlPolicy {
    fun allows(url: URL): Boolean

    companion object {
        val GITHUB_API = UrlPolicy { it.protocol == "https" && it.host == "api.github.com" }

        /** Release assets start at github.com and are served from GitHub's storage hosts. */
        val GITHUB_DOWNLOAD = UrlPolicy {
            it.protocol == "https" && (it.host == "github.com" || it.host.endsWith(".githubusercontent.com"))
        }

        fun httpsHost(base: String): UrlPolicy {
            val host = URL(base).host
            return UrlPolicy { it.protocol == "https" && it.host == host }
        }
    }
}

class HttpResponse(private val connection: HttpURLConnection, val code: Int) : Closeable {
    fun header(name: String): String? = connection.getHeaderField(name)

    fun stream(): InputStream =
        (if (code >= 400) connection.errorStream else connection.inputStream) ?: ByteArray(0).inputStream()

    /** The body as text, refusing anything larger than [limit] bytes. */
    fun text(limit: Int = 4 * 1024 * 1024): String = stream().use { input ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (output.size() + count > limit) throw IOException("The server's answer is too large.")
            output.write(buffer, 0, count)
        }
        output.toString(Charsets.UTF_8.name())
    }

    override fun close() = connection.disconnect()
}

/** A small client on the platform's own HTTP stack. */
object Http {
    private const val MAX_REDIRECTS = 6
    private val SECRET_HEADERS = setOf("authorization", "apikey")

    fun open(
        url: String,
        policy: UrlPolicy,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        body: ByteArray? = null
    ): HttpResponse {
        var target = URL(url)
        var verb = method
        var payload = body
        var sent = headers
        repeat(MAX_REDIRECTS) {
            if (!policy.allows(target)) throw IOException("Refusing to connect to ${target.protocol}://${target.host}.")
            val connection = target.openConnection() as HttpURLConnection
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.requestMethod = verb
            connection.setRequestProperty("User-Agent", "ASTRA-Launcher")
            sent.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            payload?.let { bytes ->
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val code = connection.responseCode
            val location = connection.getHeaderField("Location")
            if (code !in setOf(301, 302, 303, 307, 308) || location == null) return HttpResponse(connection, code)
            connection.disconnect()
            val next = URL(target, location)
            // Keys never follow a redirect to another host.
            if (next.host != target.host) sent = sent.filterKeys { it.lowercase() !in SECRET_HEADERS }
            if (code == 303) {
                verb = "GET"
                payload = null
            }
            target = next
        }
        throw IOException("The server redirected too many times.")
    }
}
