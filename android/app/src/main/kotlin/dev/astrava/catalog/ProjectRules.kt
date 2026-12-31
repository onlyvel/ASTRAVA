package dev.astrava.catalog

import dev.astrava.github.RepoRef
import dev.astrava.github.Release
import dev.astrava.github.Repository
import java.net.URI

/** The publishing rules, mirrored from the backend so problems show before sending. */
object ProjectRules {
    const val MAX_NAME = 80
    const val MAX_SUMMARY = 160
    const val MAX_DESCRIPTION = 10_000
    const val MAX_TAGS = 12
    const val MAX_SCREENSHOTS = 8

    private val TAG = Regex("[a-z0-9][a-z0-9-]{0,31}")
    private val VERSION = Regex("\\d{1,3}(\\.\\d{1,3}){1,3}")

    /** Why this repository cannot be published; empty when it can. */
    fun repositoryProblems(repository: Repository, releases: List<Release>): List<String> = buildList {
        if (repository.private) add("The repository is private. Only public repositories can be listed.")
        if (repository.disabled) add("GitHub has disabled this repository.")
        if (releases.isEmpty()) {
            add("It has no published release. Publish a release on GitHub first.")
        } else if (releases.none { release -> release.assets.any { it.supported && it.size > 0 } }) {
            add("No release has a .mcpack, .mcaddon, .mcworld, .mctemplate or .zip file attached.")
        }
    }

    /** Problems by field name; empty when the form is complete. */
    fun formProblems(form: ProjectForm, hasIcon: Boolean): Map<String, String> = buildMap {
        if (RepoRef.parse(form.repositoryUrl) == null) {
            put("repository", "Enter a GitHub repository address, such as github.com/owner/name.")
        }
        if (form.name.trim().length !in 3..MAX_NAME) put("name", "Use 3 to $MAX_NAME characters.")
        if (form.summary.trim().length !in 10..MAX_SUMMARY) put("summary", "Use 10 to $MAX_SUMMARY characters.")
        if (form.description.trim().length !in 20..MAX_DESCRIPTION) {
            put("description", "Use 20 to $MAX_DESCRIPTION characters.")
        }
        if (form.category == null) put("category", "Choose a category.")
        if (!hasIcon) put("icon", "Choose a project icon.")
        if (form.tags.size > MAX_TAGS || form.tags.any { !TAG.matches(it) }) {
            put("tags", "Up to $MAX_TAGS tags of letters, numbers and dashes.")
        }
        val min = form.minecraftMin.trim()
        val max = form.minecraftMax.trim()
        if (min.isNotEmpty() && !VERSION.matches(min)) put("mc_min", "Use a version such as 1.21.0.")
        if (max.isNotEmpty() && !VERSION.matches(max)) put("mc_max", "Use a version such as 1.21.90.")
        if (VERSION.matches(min) && VERSION.matches(max) && GameVersion.compare(min, max) > 0) {
            put("mc_max", "The newest version is older than the oldest one.")
        }
        if (form.license.trim().length > 60) put("license", "Use up to 60 characters.")
        if (form.screenshots.size > MAX_SCREENSHOTS || form.screenshots.any { !isAllowedImage(it) }) {
            put("screenshots", "Up to $MAX_SCREENSHOTS image links hosted on GitHub.")
        }
    }

    /** Screenshots are only loaded from GitHub, so viewing a page tells no third party. */
    fun isAllowedImage(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val host = uri.host?.lowercase() ?: return false
        return uri.scheme == "https" && uri.userInfo == null &&
            (host == "github.com" || host.endsWith(".githubusercontent.com"))
    }

    fun parseTags(text: String): List<String> = text.lowercase().split(',', ' ', '\n')
        .map { it.trim().trimStart('#') }.filter { it.isNotEmpty() }.distinct()
}

/** Minecraft version numbers, including the year-based names used since 2026. */
object GameVersion {
    enum class Fit { COMPATIBLE, NEEDS_NEWER, TOO_NEW, UNKNOWN }

    fun parse(text: String?): List<Int>? {
        val parts = text?.trim()?.split('.')?.map { it.toIntOrNull() ?: return null } ?: return null
        if (parts.size < 2) return null
        // 26.10 is the store's name for what packs call 1.26.10.
        return if (parts[0] >= 20) listOf(1) + parts else parts
    }

    fun compare(a: String, b: String): Int = compare(parse(a).orEmpty(), parse(b).orEmpty())

    private fun compare(a: List<Int>, b: List<Int>): Int {
        for (index in 0 until maxOf(a.size, b.size)) {
            val difference = a.getOrElse(index) { 0 }.compareTo(b.getOrElse(index) { 0 })
            if (difference != 0) return difference
        }
        return 0
    }

    fun fit(installed: String?, min: String?, max: String?): Fit {
        val game = parse(installed) ?: return Fit.UNKNOWN
        val low = parse(min)
        val high = parse(max)
        return when {
            low == null && high == null -> Fit.UNKNOWN
            low != null && compare(game, low) < 0 -> Fit.NEEDS_NEWER
            // "1.21" as the newest version covers every 1.21.x.
            high != null && compare(game.take(high.size), high) > 0 -> Fit.TOO_NEW
            else -> Fit.COMPATIBLE
        }
    }

    fun describe(min: String?, max: String?): String = when {
        min != null && max != null -> "$min to $max"
        min != null -> "$min or newer"
        max != null -> "Up to $max"
        else -> "Not stated"
    }
}
