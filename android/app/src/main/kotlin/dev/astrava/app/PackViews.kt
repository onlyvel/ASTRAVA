package dev.astrava.app

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import dev.astrava.platform.MinecraftIntegration
import org.json.JSONArray
import org.json.JSONObject

/** How each resource kind reported by System Core is presented. */
internal enum class PackKind(val key: String, val label: String, val group: String, val icon: ImageVector) {
    BEHAVIOR("behavior_pack", "Behaviour pack", "Add-ons", AstravaIcons.Mods),
    RESOURCE("resource_pack", "Resource pack", "Textures", AstravaIcons.Resources),
    WORLD("world_template", "World template", "Templates", AstravaIcons.Cube),
    SKIN("skin_pack", "Skin pack", "Skins", AstravaIcons.Person),
    INTERFACE("font_or_ui", "Font or UI", "Interface", AstravaIcons.Overlay),
    UNKNOWN("unknown", "Unknown type", "Other", AstravaIcons.About);

    companion object {
        fun of(item: JSONObject): PackKind =
            values().firstOrNull { it.key == item.optString("kind") } ?: UNKNOWN
    }
}

internal fun versionText(version: JSONArray?): String? =
    if (version != null && version.length() >= 3) {
        "${version.optInt(0)}.${version.optInt(1)}.${version.optInt(2)}"
    } else null

internal fun versionOrder(version: JSONArray?): Long =
    if (version == null) -1L else
        (0 until 3).fold(0L) { total, index -> total * 100_000L + version.optInt(index).coerceIn(0, 99_999) }

internal fun dependencies(pack: JSONObject): List<JSONObject> {
    val array = pack.optJSONArray("dependencies") ?: return emptyList()
    return List(array.length()) { array.optJSONObject(it) }.filterNotNull()
}

internal fun missingUuids(assessment: JSONObject?): Set<String> {
    val array = assessment?.optJSONArray("missing") ?: return emptySet()
    return List(array.length()) { array.optJSONObject(it)?.optString("uuid").orEmpty() }.toSet()
}

/** The one problem worth showing in the list, if any. */
internal fun problemOf(assessment: JSONObject?): String? = when {
    assessment == null -> null
    assessment.optString("status") == "needs_newer_game" ->
        "Needs Minecraft ${versionText(assessment.optJSONArray("required_engine")) ?: "update"}"
    missingUuids(assessment).isNotEmpty() -> "Missing a required pack"
    else -> null
}

/** Everything ASTRA knows about one pack; shared by the inspector and the dialog. */
@Composable
internal fun PackDetails(
    pack: JSONObject,
    library: List<JSONObject>,
    assessment: JSONObject?,
    minecraft: MinecraftIntegration.Status,
    showType: Boolean
) {
    val description = pack.optString("description")
    if (description.isNotBlank()) {
        Text(description, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodyMedium)
    }
    val required = versionText(assessment?.optJSONArray("required_engine"))
        ?: versionText(pack.optJSONArray("min_engine_version"))
    Column {
        if (showType) {
            DataRow("Type", PackKind.of(pack).label)
            DataRow("Version", versionText(pack.optJSONArray("version")) ?: "Unknown")
        }
        DataRow("Needs Minecraft", required?.let { "$it or newer" } ?: "Not stated")
        DataRow(
            "This device",
            when (assessment?.optString("status")) {
                "compatible" -> "Version is new enough"
                "needs_newer_game" -> "Minecraft is too old"
                else -> "Cannot be checked"
            },
            valueColor = when (assessment?.optString("status")) {
                "compatible" -> Astrava.Success
                "needs_newer_game" -> Astrava.Danger
                else -> Astrava.White
            }
        )
        val size = pack.optLong("size_bytes")
        DataRow("Size", if (size > 0) formatBytes(size) else "Unknown")
        val imported = pack.optLong("imported_at_unix")
        if (imported > 0) DataRow("Added", formatDate(imported))
        val scripts = pack.optJSONArray("script_modules")
        if (scripts != null && scripts.length() > 0) {
            DataRow("Script APIs", List(scripts.length()) { scripts.optString(it) }.joinToString("\n"))
        }
    }
    val needs = dependencies(pack)
    if (needs.isNotEmpty()) {
        val missing = missingUuids(assessment)
        SectionTitle("Requires")
        Column {
            needs.forEach { need ->
                val uuid = need.optString("uuid")
                val found = library.firstOrNull { it.optString("header_uuid") == uuid }
                val absent = uuid in missing
                DataRow(
                    found?.optString("name") ?: "Pack ${uuid.take(8)}",
                    when {
                        !absent -> "In library"
                        found != null -> "Needs ${versionText(need.optJSONArray("version"))}"
                        else -> "Not in library"
                    },
                    valueColor = if (absent) Astrava.Danger else Astrava.Success
                )
            }
        }
    }
    TransferNote("pack", minecraft.acceptsPacks)
}

@Composable
internal fun PackDialog(
    pack: JSONObject,
    library: List<JSONObject>,
    assessment: JSONObject?,
    minecraft: MinecraftIntegration.Status,
    onSend: () -> Unit,
    onSave: () -> Unit,
    onRename: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    AstravaDialog(
        title = pack.optString("name", "Unnamed pack"),
        icon = PackKind.of(pack).icon,
        confirmLabel = "Send to Minecraft",
        onConfirm = onSend,
        onDismiss = onDismiss,
        confirmEnabled = minecraft.acceptsPacks,
        actions = {
            SecondaryButton("Save copy", onSave, icon = AstravaIcons.Save)
            IconAction(AstravaIcons.Edit, "Rename", onRename)
            IconAction(AstravaIcons.Trash, "Remove from ASTRA", onRemove, tint = Astrava.Danger)
        }
    ) { PackDetails(pack, library, assessment, minecraft, showType = true) }
}

@Composable
internal fun PackRow(
    item: JSONObject,
    assessment: JSONObject?,
    columns: List<TableColumn>,
    selected: Boolean,
    showKind: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val kind = PackKind.of(item)
    val size = item.optLong("size_bytes")
    val imported = item.optLong("imported_at_unix")
    val cells = columns.map { column ->
        when (column.key) {
            "version" -> versionText(item.optJSONArray("version")) ?: ""
            "size" -> if (size > 0) formatBytes(size) else ""
            "added" -> if (imported > 0) formatDate(imported) else ""
            else -> ""
        }
    }
    val problem = problemOf(assessment)
    TableRow(
        icon = kind.icon,
        title = item.optString("name", "Unnamed pack"),
        cells = cells,
        columns = columns,
        selected = selected,
        onClick = onClick,
        note = problem ?: kind.label.takeIf { showKind },
        noteTone = if (problem != null) Tone.ERROR else Tone.NEUTRAL,
        enabled = enabled
    )
}
