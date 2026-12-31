package dev.astrava.github

import dev.astrava.net.Reply
import dev.astrava.net.TestServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GitHubClientTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun release(id: Int, tag: String, date: String, pre: Boolean = false, draft: Boolean = false) = """
        {"id":$id,"tag_name":"$tag","name":null,"body":"Notes","prerelease":$pre,"draft":$draft,
         "published_at":"$date","assets":[
          {"id":${id}1,"name":"pack.mcaddon","size":10,"download_count":7,"state":"uploaded",
           "browser_download_url":"https://github.com/a/b/releases/download/$tag/pack.mcaddon",
           "digest":"sha256:${"ab".repeat(32)}"},
          {"id":${id}2,"name":"source.tar.gz","size":5,"download_count":0,"state":"uploaded",
           "browser_download_url":"https://github.com/a/b/releases/download/$tag/source.tar.gz","digest":null},
          {"id":${id}3,"name":"half.mcpack","size":5,"state":"starter","browser_download_url":"https://github.com/x"}
        ]}"""

    @Test
    fun readsAddressesPeopleCopy() {
        listOf(
            "https://github.com/onlyvel/ASTRAVA", "github.com/onlyvel/ASTRAVA/", "https://github.com/onlyvel/ASTRAVA.git",
            " https://www.github.com/onlyvel/ASTRAVA/releases/latest "
        ).forEach { assertEquals(RepoRef("onlyvel", "ASTRAVA"), RepoRef.parse(it)) }
        listOf(
            "", "https://gitlab.com/a/b", "https://github.com/a", "https://github.com.evil.com/a/b",
            "https://user@github.com/a/b", "ftp://github.com/a/b", "https://github.com/a/..", "https://github.com/-a/b"
        ).forEach { assertNull(it, RepoRef.parse(it)) }
    }

    @Test
    fun readsReleasesAndTheirUsableAssets() {
        val body = "[" + release(1, "v1", "2026-01-01T00:00:00Z") + "," +
            release(2, "v2-beta", "2026-03-01T00:00:00Z", pre = true) + "," +
            release(3, "draft", "2026-04-01T00:00:00Z", draft = true) + "]"
        TestServer { Reply(body = body.toByteArray()) }.use { server ->
            val client = GitHubClient(folder.newFolder(), server.url, server.policy)
            val releases = client.releases(RepoRef("a", "b")).value
            assertEquals(listOf("v2-beta", "v1"), releases.map { it.tag })
            assertEquals("v1", releases.latest()!!.tag)
            assertEquals("v1", releases.latest()!!.title)
            val assets = releases.latest()!!.assets
            assertEquals(listOf("pack.mcaddon", "source.tar.gz"), assets.map { it.name })
            assertEquals(listOf(true, false), assets.map { it.supported })
            assertEquals(7L, assets[0].downloads)
            assertEquals("ab".repeat(32), assets[0].sha256)
            assertNull(assets[1].sha256)
        }
    }

    @Test
    fun usesItsCopyWhileFreshThenAsksWithTheEtag() {
        var now = 1000L
        var limited = false
        TestServer { request ->
            when {
                limited -> Reply(403, mapOf("X-RateLimit-Remaining" to "0"))
                request.headers["if-none-match"] == "\"v1\"" -> Reply(304)
                else -> Reply(headers = mapOf("ETag" to "\"v1\""), body = "[]".toByteArray())
            }
        }.use { server ->
            val client = GitHubClient(folder.newFolder(), server.url, server.policy) { now }
            val ref = RepoRef("a", "b")
            client.releases(ref)
            client.releases(ref)
            assertEquals(1, server.requests.size)
            now += 700
            assertEquals(false, client.releases(ref).stale)
            assertEquals("\"v1\"", server.requests[1].headers["if-none-match"])
            limited = true
            now += 700
            assertTrue(client.releases(ref).stale)
        }
    }

    @Test(expected = GitHubException.NotFound::class)
    fun aMissingRepositorySaysSo() {
        TestServer { Reply(404) }.use { server ->
            GitHubClient(null, server.url, server.policy).repository(RepoRef("a", "b"))
        }
    }

    @Test(expected = GitHubException.RateLimited::class)
    fun aSpentLimitWithoutACopySaysSo() {
        TestServer { Reply(429) }.use { server ->
            GitHubClient(null, server.url, server.policy).repository(RepoRef("a", "b"))
        }
    }
}
