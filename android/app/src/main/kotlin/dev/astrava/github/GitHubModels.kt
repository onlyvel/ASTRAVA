package dev.astrava.github

import java.net.URI

/** A public repository named by its owner and name. */
data class RepoRef(val owner: String, val name: String) {
    val fullName get() = "$owner/$name"
    val webUrl get() = "https://github.com/$owner/$name"

    companion object {
        private val OWNER = Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,38})")
        private val NAME = Regex("[A-Za-z0-9._-]{1,100}")

        /** Accepts the address people copy from a browser or a clone button; null for anything else. */
        fun parse(input: String): RepoRef? {
            var text = input.trim()
            if (text.isEmpty()) return null
            if (!text.contains("://")) text = "https://$text"
            val uri = runCatching { URI(text) }.getOrNull() ?: return null
            if (uri.scheme !in setOf("https", "http") || uri.userInfo != null) return null
            if (uri.host?.lowercase() !in setOf("github.com", "www.github.com")) return null
            val parts = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
            if (parts.size < 2) return null
            val owner = parts[0]
            val name = parts[1].removeSuffix(".git")
            if (!OWNER.matches(owner) || !NAME.matches(name) || name == "." || name == "..") return null
            return RepoRef(owner, name)
        }
    }
}

data class Repository(
    val id: Long,
    val owner: String,
    val name: String,
    val private: Boolean,
    val disabled: Boolean,
    val archived: Boolean,
    val description: String,
    val defaultBranch: String,
    val license: String?,
    val stars: Int
) {
    val ref get() = RepoRef(owner, name)
}

data class Asset(
    val id: Long,
    val name: String,
    val size: Long,
    val downloads: Long,
    val url: String,
    /** Hex SHA-256 that GitHub reports for newer uploads. */
    val sha256: String?
) {
    /** True for files ASTRA can validate and import. */
    val supported get() = isSupportedContentName(name)
}

data class Release(
    val id: Long,
    val tag: String,
    val name: String,
    val notes: String,
    val prerelease: Boolean,
    val publishedAt: Long,
    val assets: List<Asset>
) {
    val title get() = name.ifBlank { tag }
}

val CONTENT_EXTENSIONS = listOf("mcpack", "mcaddon", "mcworld", "mctemplate", "zip")

fun isSupportedContentName(name: String): Boolean =
    '/' !in name && '\\' !in name && name.substringAfterLast('.', "").lowercase() in CONTENT_EXTENSIONS

/** The newest release that is not a pre-release; the newest of any kind if there is no other. */
fun List<Release>.latest(): Release? =
    filter { !it.prerelease }.maxByOrNull { it.publishedAt } ?: maxByOrNull { it.publishedAt }
