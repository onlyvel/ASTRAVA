package dev.astrava.catalog

import dev.astrava.github.Asset
import dev.astrava.github.Release
import dev.astrava.net.Http
import dev.astrava.net.UrlPolicy
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.time.OffsetDateTime

/** Public settings of the catalog backend. The key only allows what RLS allows anyone. */
data class CatalogConfig(val url: String, val key: String) {
    val isConfigured get() = url.startsWith("http") && key.isNotBlank()
}

class CatalogException(val code: String, message: String) : IOException(message)

/** A project as its owner sees it, with the releases the catalog last synchronised. */
class CatalogClient(
    private val config: CatalogConfig,
    private val policy: UrlPolicy? = null
) {
    val isConfigured get() = config.isConfigured

    fun browse(query: BrowseQuery): List<CatalogProject> {
        val parameters = mutableListOf(
            "select" to "*",
            "order" to query.sort.order,
            "offset" to query.offset.toString(),
            "limit" to query.limit.toString()
        )
        query.category?.let { parameters += "category" to "eq.${it.id}" }
        if (query.featuredOnly) parameters += "featured" to "is.true"
        // Each word must appear; characters that mean something to the filter are dropped.
        query.search.lowercase().split(Regex("\\s+"))
            .map { word -> word.filterNot { it in "*%,.():\"\\" } }
            .filter { it.isNotEmpty() }
            .take(6)
            .forEach { parameters += "search_text" to "ilike.*$it*" }
        return rows("public_projects", parameters).map(CatalogProject::fromJson)
    }

    fun project(id: String): CatalogProject? =
        rows("public_projects", listOf("select" to "*", "id" to "eq.$id")).firstOrNull()?.let(CatalogProject::fromJson)

    /** The catalog's own copy of the releases, for when GitHub cannot be asked. */
    fun releases(projectId: String): List<Release> = rows(
        "releases",
        listOf(
            "select" to "github_release_id,tag,name,notes,prerelease,published_at," +
                "assets(github_asset_id,name,size,download_count,download_url,digest)",
            "project_id" to "eq.$projectId",
            "order" to "published_at.desc"
        )
    ).map(::releaseOf)

    fun publish(key: String, form: ProjectForm, iconBase64: String): CatalogProject =
        single(call(JSONObject().put("action", "publish").put("key", key).put("form", form.toJson())
            .put("icon", iconBase64)))

    fun update(key: String, id: String, form: ProjectForm, iconBase64: String?): CatalogProject =
        single(call(JSONObject().put("action", "update").put("key", key).put("project_id", id)
            .put("form", form.toJson()).put("icon", iconBase64 ?: JSONObject.NULL)))

    fun refresh(id: String, key: String?): CatalogProject =
        single(call(JSONObject().put("action", "refresh").put("project_id", id).put("key", key ?: JSONObject.NULL)))

    fun setPublished(key: String, id: String, published: Boolean): CatalogProject =
        single(call(JSONObject().put("action", "set_status").put("key", key).put("project_id", id)
            .put("published", published)))

    fun delete(key: String, id: String) {
        call(JSONObject().put("action", "delete").put("key", key).put("project_id", id))
    }

    /** Every project registered with this key, published or not. */
    fun mine(key: String): List<CatalogProject> {
        val data = call(JSONObject().put("action", "mine").put("key", key))
        return (data.optJSONArray("projects") ?: JSONArray()).objects().map(CatalogProject::fromJson)
    }

    private fun single(data: JSONObject) = CatalogProject.fromJson(data.getJSONObject("project"))

    private fun rows(table: String, parameters: List<Pair<String, String>>): List<JSONObject> {
        val query = parameters.joinToString("&") { (name, value) -> "$name=${URLEncoder.encode(value, "UTF-8")}" }
        val (code, body) = send("GET", "rest/v1/$table?$query", null)
        if (code !in 200..299) throw CatalogException("CATALOG", "The catalog answered with an error (HTTP $code).")
        return read { JSONArray(body).objects() }
    }

    private fun call(payload: JSONObject): JSONObject {
        val (code, body) = send("POST", "functions/v1/catalog", payload.toString().toByteArray())
        val json = runCatching { JSONObject(body) }.getOrNull()
        if (code in 200..299 && json?.optBoolean("ok") == true) return json.optJSONObject("data") ?: JSONObject()
        val error = json?.optJSONObject("error")
        throw CatalogException(
            error?.optString("code") ?: "CATALOG",
            error?.optString("message")?.takeIf { it.isNotBlank() }
                ?: "The catalog answered with an error (HTTP $code)."
        )
    }

    private fun send(method: String, path: String, body: ByteArray?): Pair<Int, String> {
        if (!config.isConfigured) throw CatalogException("NOT_CONFIGURED", "The catalog is not connected yet.")
        val base = config.url.trimEnd('/')
        val headers = buildMap {
            put("apikey", config.key)
            // Older anon keys are tokens and also go here; newer publishable keys are not.
            if (config.key.startsWith("eyJ")) put("Authorization", "Bearer ${config.key}")
            put("Accept", "application/json")
            if (body != null) put("Content-Type", "application/json")
        }
        return try {
            Http.open("$base/$path", policy ?: UrlPolicy.httpsHost(base), method, headers, body)
                .use { it.code to it.text() }
        } catch (error: CatalogException) {
            throw error
        } catch (_: IOException) {
            throw CatalogException("OFFLINE", "Could not reach the catalog. Check your connection.")
        }
    }

    private fun <T> read(block: () -> T): T = try {
        block()
    } catch (_: JSONException) {
        throw CatalogException("CATALOG", "The catalog sent an unreadable reply.")
    }

    private fun releaseOf(json: JSONObject) = Release(
        id = json.getLong("github_release_id"),
        tag = json.getString("tag"),
        name = json.textOrNull("name").orEmpty(),
        notes = json.textOrNull("notes").orEmpty(),
        prerelease = json.optBoolean("prerelease"),
        publishedAt = OffsetDateTime.parse(json.getString("published_at")).toEpochSecond(),
        assets = (json.optJSONArray("assets") ?: JSONArray()).objects().map { asset ->
            Asset(
                id = asset.getLong("github_asset_id"),
                name = asset.getString("name"),
                size = asset.getLong("size"),
                downloads = asset.optLong("download_count"),
                url = asset.getString("download_url"),
                sha256 = asset.textOrNull("digest")
            )
        }
    )
}
