package dev.astrava.github

import dev.astrava.net.Http
import dev.astrava.net.HttpResponse
import dev.astrava.net.UrlPolicy
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant

sealed class GitHubException(message: String) : IOException(message) {
    class NotFound : GitHubException("GitHub has no public repository at this address.")
    class RateLimited(val resetAt: Long?) :
        GitHubException("GitHub's request limit for this network is used up. Try again later.")
    class Offline : GitHubException("Could not reach GitHub. Check your connection.")
    class Unexpected(detail: String) : GitHubException("GitHub answered unexpectedly ($detail).")
}

/** A value and whether it came from an older copy because GitHub could not be asked. */
data class Fetched<T>(val value: T, val stale: Boolean = false)

/**
 * Reads public repositories and releases without credentials. Answers are kept for
 * [freshFor] seconds, then re-checked with their ETag, to stay inside GitHub's limits.
 */
class GitHubClient(
    private val cacheDirectory: File?,
    private val apiBase: String = "https://api.github.com",
    private val policy: UrlPolicy = UrlPolicy.GITHUB_API,
    private val freshFor: Long = 600,
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 }
) {
    fun repository(ref: RepoRef, force: Boolean = false): Fetched<Repository> =
        get("$apiBase/repos/${ref.fullName}", force).let { page ->
            Fetched(parse { repositoryOf(JSONObject(page.body)) }, page.stale)
        }

    /** Every published release, newest first. */
    fun releases(ref: RepoRef, force: Boolean = false): Fetched<List<Release>> {
        val result = mutableListOf<Release>()
        var stale = false
        for (number in 1..MAX_PAGES) {
            val page = get("$apiBase/repos/${ref.fullName}/releases?per_page=$PAGE&page=$number", force)
            stale = stale || page.stale
            val items = parse { releasesOf(JSONArray(page.body)) }
            result += items.releases
            if (items.received < PAGE) break
        }
        return Fetched(result.sortedByDescending { it.publishedAt }, stale)
    }

    private class Page(val body: String, val stale: Boolean)
    private class Cached(val etag: String?, val fetchedAt: Long, val body: String)

    private fun get(url: String, force: Boolean): Page {
        val cached = read(url)
        if (cached != null && !force && clock() - cached.fetchedAt in 0 until freshFor) {
            return Page(cached.body, stale = false)
        }
        val headers = buildMap {
            put("Accept", "application/vnd.github+json")
            put("X-GitHub-Api-Version", "2022-11-28")
            cached?.etag?.let { put("If-None-Match", it) }
        }
        return try {
            Http.open(url, policy, headers = headers).use { response ->
                when {
                    response.code == 304 && cached != null -> {
                        write(url, Cached(cached.etag, clock(), cached.body))
                        Page(cached.body, stale = false)
                    }
                    response.code == 200 -> {
                        val body = response.text()
                        write(url, Cached(response.header("ETag"), clock(), body))
                        Page(body, stale = false)
                    }
                    response.code == 404 -> {
                        file(url)?.delete()
                        throw GitHubException.NotFound()
                    }
                    isRateLimit(response) -> cached?.let { Page(it.body, stale = true) }
                        ?: throw GitHubException.RateLimited(response.header("X-RateLimit-Reset")?.toLongOrNull())
                    else -> cached?.let { Page(it.body, stale = true) }
                        ?: throw GitHubException.Unexpected("HTTP ${response.code}")
                }
            }
        } catch (error: GitHubException) {
            throw error
        } catch (_: IOException) {
            cached?.let { Page(it.body, stale = true) } ?: throw GitHubException.Offline()
        }
    }

    private fun isRateLimit(response: HttpResponse) = response.code == 429 ||
        (response.code == 403 &&
            (response.header("X-RateLimit-Remaining") == "0" || response.header("Retry-After") != null))

    private fun <T> parse(block: () -> T): T = try {
        block()
    } catch (_: JSONException) {
        throw GitHubException.Unexpected("unreadable reply")
    }

    private fun file(url: String): File? = cacheDirectory?.let { directory ->
        val digest = MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
        File(directory, digest.joinToString("") { "%02x".format(it) }.take(40) + ".json")
    }

    private fun read(url: String): Cached? = runCatching {
        val json = JSONObject(file(url)!!.readText())
        Cached(json.optString("etag").ifEmpty { null }, json.getLong("at"), json.getString("body"))
    }.getOrNull()

    private fun write(url: String, entry: Cached) {
        val target = file(url) ?: return
        runCatching {
            target.parentFile?.mkdirs()
            target.writeText(
                JSONObject().put("etag", entry.etag ?: "").put("at", entry.fetchedAt).put("body", entry.body).toString()
            )
        }
    }

    internal class Parsed(val releases: List<Release>, val received: Int)

    private companion object {
        const val PAGE = 30
        const val MAX_PAGES = 10

        fun JSONObject.text(key: String) = if (isNull(key)) "" else optString(key)

        fun repositoryOf(json: JSONObject) = Repository(
            id = json.getLong("id"),
            owner = json.getJSONObject("owner").getString("login"),
            name = json.getString("name"),
            private = json.getBoolean("private"),
            disabled = json.optBoolean("disabled"),
            archived = json.optBoolean("archived"),
            description = json.text("description"),
            defaultBranch = json.optString("default_branch", "main"),
            license = json.optJSONObject("license")?.text("spdx_id")?.takeIf { it.isNotEmpty() && it != "NOASSERTION" },
            stars = json.optInt("stargazers_count")
        )

        fun releasesOf(array: JSONArray): Parsed {
            val releases = (0 until array.length()).mapNotNull { index ->
                val json = array.getJSONObject(index)
                if (json.optBoolean("draft") || json.isNull("published_at")) return@mapNotNull null
                val assets = json.optJSONArray("assets") ?: JSONArray()
                Release(
                    id = json.getLong("id"),
                    tag = json.getString("tag_name"),
                    name = json.text("name"),
                    notes = json.text("body"),
                    prerelease = json.optBoolean("prerelease"),
                    publishedAt = Instant.parse(json.getString("published_at")).epochSecond,
                    assets = (0 until assets.length()).map { assets.getJSONObject(it) }
                        // An asset still uploading cannot be downloaded.
                        .filter { it.optString("state", "uploaded") == "uploaded" }
                        .map { asset ->
                            Asset(
                                id = asset.getLong("id"),
                                name = asset.getString("name"),
                                size = asset.getLong("size"),
                                downloads = asset.optLong("download_count"),
                                url = asset.getString("browser_download_url"),
                                sha256 = asset.text("digest").removePrefix("sha256:")
                                    .lowercase().takeIf { it.length == 64 }
                            )
                        }
                )
            }
            return Parsed(releases, array.length())
        }
    }
}
