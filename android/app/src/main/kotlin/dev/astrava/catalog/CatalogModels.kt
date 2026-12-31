package dev.astrava.catalog

import org.json.JSONArray
import org.json.JSONObject
import java.time.OffsetDateTime

/** The kinds of project the catalog lists. [id] is what the backend stores. */
enum class Category(val id: String, val label: String) {
    ADDONS("addons", "Add-ons"),
    RESOURCE_PACKS("resource_packs", "Resource packs"),
    BEHAVIOR_PACKS("behavior_packs", "Behavior packs"),
    WORLDS("worlds", "Worlds"),
    SKINS("skins", "Skins"),
    MAPS("maps", "Maps"),
    TEXTURE_PACKS("texture_packs", "Texture packs"),
    TEMPLATES("templates", "Templates");

    companion object {
        fun of(id: String) = entries.firstOrNull { it.id == id }
    }
}

enum class CatalogSort(val label: String, val order: String) {
    TRENDING("Trending", "downloads_7d.desc,latest_release_at.desc.nullslast"),
    UPDATED("Recently updated", "latest_release_at.desc.nullslast"),
    DOWNLOADS("Most downloaded", "total_downloads.desc"),
    NEWEST("Newest", "created_at.desc"),
    NAME("Name", "name.asc")
}

data class BrowseQuery(
    val search: String = "",
    val category: Category? = null,
    val sort: CatalogSort = CatalogSort.TRENDING,
    val featuredOnly: Boolean = false,
    val offset: Int = 0,
    val limit: Int = 30
)

data class CatalogProject(
    val id: String,
    val owner: String,
    val repo: String,
    val name: String,
    val summary: String,
    val description: String,
    val category: Category?,
    val tags: List<String>,
    val iconUrl: String?,
    val screenshots: List<String>,
    val minecraftMin: String?,
    val minecraftMax: String?,
    val license: String?,
    val featured: Boolean,
    val stars: Int,
    val totalDownloads: Long,
    val weekDownloads: Long,
    val latestTag: String?,
    val latestReleaseAt: Long?,
    val releaseCount: Int,
    /** `published` or `unpublished`; only the owner sees anything else than published. */
    val status: String,
    /** `visible` or `hidden` by a moderator. */
    val moderation: String,
    val moderationNote: String?
) {
    companion object {
        fun fromJson(json: JSONObject) = CatalogProject(
            id = json.getString("id"),
            owner = json.getString("owner_login"),
            repo = json.getString("repo_name"),
            name = json.getString("name"),
            summary = json.getString("summary"),
            description = json.textOrNull("description").orEmpty(),
            category = Category.of(json.getString("category")),
            tags = json.strings("tags"),
            iconUrl = json.textOrNull("icon_url"),
            screenshots = json.strings("screenshots"),
            minecraftMin = json.textOrNull("mc_min_version"),
            minecraftMax = json.textOrNull("mc_max_version"),
            license = json.textOrNull("license"),
            featured = json.optBoolean("featured"),
            stars = json.optInt("stars"),
            totalDownloads = json.optLong("total_downloads"),
            weekDownloads = json.optLong("downloads_7d"),
            latestTag = json.textOrNull("latest_tag"),
            latestReleaseAt = json.textOrNull("latest_release_at")?.let(::epochSeconds),
            releaseCount = json.optInt("release_count"),
            status = json.textOrNull("status") ?: "published",
            moderation = json.textOrNull("moderation") ?: "visible",
            moderationNote = json.textOrNull("moderation_note")
        )

        private fun epochSeconds(text: String): Long? =
            runCatching { OffsetDateTime.parse(text).toEpochSecond() }.getOrNull()
    }
}

internal fun JSONObject.textOrNull(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }

internal fun JSONObject.strings(key: String): List<String> {
    val array = optJSONArray(key) ?: return emptyList()
    return (0 until array.length()).map { array.getString(it) }
}

internal fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

/** What a creator fills in. The backend checks every field again. */
data class ProjectForm(
    val repositoryUrl: String = "",
    val name: String = "",
    val summary: String = "",
    val description: String = "",
    val category: Category? = null,
    val tags: List<String> = emptyList(),
    val minecraftMin: String = "",
    val minecraftMax: String = "",
    val license: String = "",
    val screenshots: List<String> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject()
        .put("repository_url", repositoryUrl.trim())
        .put("name", name.trim())
        .put("summary", summary.trim())
        .put("description", description.trim())
        .put("category", category?.id ?: "")
        .put("tags", JSONArray(tags))
        .put("mc_min_version", minecraftMin.trim())
        .put("mc_max_version", minecraftMax.trim())
        .put("license", license.trim())
        .put("screenshots", JSONArray(screenshots))

    companion object {
        fun fromJson(json: JSONObject) = ProjectForm(
            repositoryUrl = json.optString("repository_url"),
            name = json.optString("name"),
            summary = json.optString("summary"),
            description = json.optString("description"),
            category = Category.of(json.optString("category")),
            tags = json.strings("tags"),
            minecraftMin = json.optString("mc_min_version"),
            minecraftMax = json.optString("mc_max_version"),
            license = json.optString("license"),
            screenshots = json.strings("screenshots")
        )

        fun of(project: CatalogProject) = ProjectForm(
            repositoryUrl = "https://github.com/${project.owner}/${project.repo}",
            name = project.name,
            summary = project.summary,
            description = project.description,
            category = project.category,
            tags = project.tags,
            minecraftMin = project.minecraftMin.orEmpty(),
            minecraftMax = project.minecraftMax.orEmpty(),
            license = project.license.orEmpty(),
            screenshots = project.screenshots
        )
    }
}
