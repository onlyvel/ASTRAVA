package dev.astrava.download

import dev.astrava.net.Reply
import dev.astrava.net.Request
import dev.astrava.net.TestServer
import dev.astrava.net.UrlPolicy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.security.MessageDigest

class DownloadEngineTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val content = byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4) +
        ByteArray(900_000) { (it * 31).toByte() }
    private val digest = MessageDigest.getInstance("SHA-256").digest(content).joinToString("") { "%02x".format(it) }

    private fun spec(url: String, sha: String? = digest, size: Long = content.size.toLong()) =
        DownloadSpec("d-1", url, "pack.mcaddon", size, sha, "Pack", "github:a/b@v1")

    private fun engine(server: TestServer) =
        DownloadEngine(folder.newFolder(), server.policy, spaceMargin = 0, retryDelays = listOf(1, 1, 1))

    /** Serves the file, honouring ranges, with [cut] bytes delivered before the first drop. */
    private fun serving(cut: Int? = null, ranges: Boolean = true): (Request) -> Reply {
        var first = true
        return { request ->
            val start = request.headers["range"]?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
            val truncate = cut.takeIf { first }
            first = false
            if (start > 0 && ranges) {
                Reply(
                    206, mapOf("Content-Range" to "bytes $start-${content.size - 1}/${content.size}"),
                    content.copyOfRange(start, content.size), truncate
                )
            } else {
                Reply(headers = mapOf("ETag" to "\"a\""), body = content, truncateAfter = truncate)
            }
        }
    }

    @Test
    fun followsTheRedirectAndChecksTheFile() = runBlocking {
        val file = serving()
        TestServer { request ->
            if (request.path == "/release") Reply(302, mapOf("Location" to "/storage")) else file(request)
        }.use { server ->
            var last = 0L
            val result = engine(server).fetch(spec("${server.url}/release")) { done, _ -> last = done }
            assertArrayEquals(content, result.readBytes())
            assertEquals(content.size.toLong(), last)
        }
    }

    @Test
    fun resumesAfterTheConnectionDrops() = runBlocking {
        TestServer(serving(cut = 300_000)).use { server ->
            val result = engine(server).fetch(spec("${server.url}/file"))
            assertArrayEquals(content, result.readBytes())
            assertEquals(2, server.requests.size)
            assertTrue(server.requests[1].headers.getValue("range").startsWith("bytes="))
            assertEquals("\"a\"", server.requests[1].headers["if-range"])
        }
    }

    @Test
    fun startsAgainWhenTheServerIgnoresTheRange() = runBlocking {
        TestServer(serving(cut = 300_000, ranges = false)).use { server ->
            assertArrayEquals(content, engine(server).fetch(spec("${server.url}/file")).readBytes())
        }
    }

    @Test
    fun keepsThePartWhenItGivesUp() {
        TestServer { Reply(503) }.use { server ->
            val engine = engine(server)
            assertThrows(DownloadException.Interrupted::class.java) {
                runBlocking { engine.fetch(spec("${server.url}/file")) }
            }
            assertEquals(4, server.requests.size)
            assertEquals(listOf("d-1"), engine.pending().map { it.id })
        }
    }

    @Test
    fun rejectsAWrongChecksumAndRemovesTheFile() {
        TestServer(serving()).use { server ->
            val engine = engine(server)
            assertThrows(DownloadException.Corrupt::class.java) {
                runBlocking { engine.fetch(spec("${server.url}/file", sha = "0".repeat(64))) }
            }
            assertEquals(0L, engine.bytesOnDisk("d-1"))
            assertFalse(engine.done("d-1").exists())
        }
    }

    @Test
    fun rejectsSomethingThatIsNotAnArchive() {
        TestServer { Reply(body = "<html>".toByteArray()) }.use { server ->
            assertThrows(DownloadException.Corrupt::class.java) {
                runBlocking { engine(server).fetch(spec("${server.url}/file", sha = null, size = 6)) }
            }
        }
    }

    @Test
    fun saysWhenTheFileIsGone() {
        TestServer { Reply(404) }.use { server ->
            assertThrows(DownloadException.Unavailable::class.java) {
                runBlocking { engine(server).fetch(spec("${server.url}/file")) }
            }
        }
    }

    @Test
    fun onlyDownloadsFromGitHub() {
        val engine = DownloadEngine(folder.newFolder(), UrlPolicy.GITHUB_DOWNLOAD, spaceMargin = 0, retryDelays = emptyList())
        assertThrows(DownloadException.Interrupted::class.java) {
            runBlocking { engine.fetch(spec("https://example.com/pack.mcaddon")) }
        }
    }
}
