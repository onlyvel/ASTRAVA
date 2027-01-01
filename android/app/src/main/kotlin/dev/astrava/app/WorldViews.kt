package dev.astrava.app

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.setValue
import dev.astrava.platform.MinecraftIntegration
import org.json.JSONObject

internal fun JSONObject.textOrNull(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

@Composable
internal fun WorldRow(
    world: JSONObject,
    columns: List<TableColumn>,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val imported = world.optLong("imported_at_unix")
    val cells = columns.map { column ->
        when (column.key) {
            "mode" -> world.textOrNull("game_mode") ?: ""
            "version" -> world.textOrNull("game_version") ?: ""
            "size" -> formatBytes(world.optLong("size_bytes"))
            "added" -> if (imported > 0) formatDate(imported) else ""
            else -> ""
        }
    }
    // Columns that don't fit are summarised under the name instead.
    val shown = columns.map { it.key }.toSet()
    val note = listOfNotNull(
        world.textOrNull("game_mode").takeIf { "mode" !in shown },
        world.textOrNull("game_version")?.let { "saved by $it" }.takeIf { "version" !in shown }
    ).joinToString(", ").takeIf { it.isNotEmpty() }
    TableRow(
        icon = AstravaIcons.Globe,
        title = world.optString("name", "Unnamed world"),
        cells = cells,
        columns = columns,
        selected = selected,
        onClick = onClick,
        note = note,
        enabled = enabled
    )
}

@Composable
internal fun WorldDetails(world: JSONObject, minecraft: MinecraftIntegration.Status) {
    Column {
        DataRow("Name in file", world.textOrNull("level_name") ?: "Not stored")
        DataRow("Game mode", world.textOrNull("game_mode") ?: "Unknown")
        DataRow("Saved by", world.textOrNull("game_version") ?: "Unknown")
        val played = world.optLong("last_played_unix")
        DataRow("Last played", if (played > 0) formatDate(played) else "Unknown")
        DataRow("Size", formatBytes(world.optLong("size_bytes")))
        DataRow(
            "Packs inside",
            "${world.optInt("behavior_packs")} behaviour, ${world.optInt("resource_packs")} resource",
            divider = false
        )
    }
    TransferNote("world", minecraft.acceptsPacks)
}

@Composable
internal fun WorldDialog(
    world: JSONObject,
    minecraft: MinecraftIntegration.Status,
    onSend: () -> Unit,
    onSave: () -> Unit,
    onRename: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    AstravaDialog(
        title = world.optString("name", "World"),
        icon = AstravaIcons.Globe,
        confirmLabel = "Send to Minecraft",
        onConfirm = onSend,
        onDismiss = onDismiss,
        confirmEnabled = minecraft.acceptsPacks,
        actions = {
            SecondaryButton("Save copy", onSave, icon = AstravaIcons.Save)
            IconAction(AstravaIcons.Edit, "Rename", onRename)
            IconAction(AstravaIcons.Trash, "Remove from ASTRA", onRemove, tint = Astrava.Danger)
        }
    ) { WorldDetails(world, minecraft) }
}
