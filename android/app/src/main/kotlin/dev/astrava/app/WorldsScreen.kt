package dev.astrava.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.astrava.platform.MinecraftIntegration
import org.json.JSONObject

private const val WORLD_NAME_LIMIT = 80

private fun JSONObject.textOrNull(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

@Composable
internal fun WorldsScreen(
    worlds: List<JSONObject>,
    loadState: LoadState,
    notice: Notice?,
    onDismissNotice: () -> Unit,
    onImport: () -> Unit,
    onRefresh: () -> Unit,
    minecraft: MinecraftIntegration.Status,
    onOpenInMinecraft: (id: String) -> Unit,
    onSaveCopy: (id: String, name: String) -> Unit,
    onRename: (id: String, name: String) -> Unit,
    onRemove: (id: String) -> Unit
) {
    val importing = notice?.tone == Tone.PROGRESS
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var renameId by rememberSaveable { mutableStateOf<String?>(null) }
    var removeId by rememberSaveable { mutableStateOf<String?>(null) }
    fun find(id: String?) = worlds.firstOrNull { it.optString("id") == id }

    find(detailId)?.let { world ->
        val id = world.optString("id")
        WorldDialog(
            world = world,
            minecraft = minecraft,
            onSend = { detailId = null; onOpenInMinecraft(id) },
            onSave = { detailId = null; onSaveCopy(id, world.optString("name")) },
            onRename = { detailId = null; renameId = id },
            onRemove = { detailId = null; removeId = id },
            onDismiss = { detailId = null }
        )
    }
    find(renameId)?.let { world ->
        var name by remember(renameId) { mutableStateOf(world.optString("name")) }
        AstravaDialog(
            title = "Rename world",
            icon = AstravaIcons.Edit,
            confirmLabel = "SAVE",
            confirmEnabled = name.trim().isNotEmpty(),
            onConfirm = {
                onRename(world.optString("id"), name.trim())
                renameId = null
            },
            onDismiss = { renameId = null }
        ) {
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(WORLD_NAME_LIMIT) },
                label = { Text("Name in ASTRA") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                shape = Astrava.ItemShape,
                supportingText = { Text("The name inside the world file stays as it is.") }
            )
        }
    }
    find(removeId)?.let { world ->
        RemoveDialog(
            name = world.optString("name"),
            warning = null,
            onConfirm = {
                onRemove(world.optString("id"))
                removeId = null
            },
            onDismiss = { removeId = null }
        )
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader(AstravaIcons.Globe, "Worlds", "Exported worlds kept by ASTRA") {
            IconAction(AstravaIcons.Refresh, "Refresh worlds", onRefresh, enabled = loadState != LoadState.Loading)
            PrimaryButton("IMPORT WORLD", onImport, icon = AstravaIcons.Import, busy = importing)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val paneHeight = maxOf(maxHeight, 220.dp)
            val twoPane = maxWidth >= 600.dp
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LazyColumn(Modifier.weight(1f).fillMaxHeight()) {
                    if (notice != null) {
                        item(key = "notice") {
                            Column(Modifier.padding(bottom = 8.dp)) { NoticeBanner(notice, onDismissNotice) }
                        }
                    }
                    if (worlds.isEmpty()) {
                        item(key = "state") {
                            val modifier = Modifier.fillParentMaxWidth().heightIn(min = paneHeight)
                            when (loadState) {
                                LoadState.Loading -> StateView(
                                    "Loading worlds", "Reading your library.", modifier, tone = Tone.PROGRESS
                                )
                                is LoadState.Failed -> StateView(
                                    "Worlds unavailable", loadState.message, modifier,
                                    icon = AstravaIcons.Alert, tone = Tone.ERROR
                                ) { SecondaryButton("TRY AGAIN", onRefresh, icon = AstravaIcons.Refresh) }
                                LoadState.Ready -> StateView(
                                    "No worlds yet",
                                    "In Minecraft, edit a world and choose Export World. Then import that .mcworld here.",
                                    modifier, icon = AstravaIcons.Globe
                                ) {
                                    PrimaryButton("CHOOSE A WORLD", onImport, icon = AstravaIcons.Import, busy = importing)
                                }
                            }
                        }
                    } else {
                        itemsIndexed(
                            worlds,
                            key = { index, item -> item.optString("id").ifBlank { "world-$index" } }
                        ) { index, world ->
                            WorldRow(
                                world,
                                Modifier.entrance(index.coerceAtMost(6))
                                    .sheetRow(first = index == 0, last = index == worlds.lastIndex),
                                enabled = !importing
                            ) { detailId = world.optString("id") }
                        }
                    }
                }
                if (twoPane) {
                    SidePane(Modifier.width(216.dp).fillMaxHeight()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StatBlock(worlds.size.toString(), "Worlds", Modifier.weight(1f))
                        }
                        DataRow("Stored", formatBytes(worlds.sumOf { it.optLong("size_bytes") }))
                        SectionHeading("Good to know", Modifier.padding(top = 6.dp))
                        Text(
                            "These are copies. Playing in Minecraft does not change them, so export again " +
                                "to keep newer progress.",
                            color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorldRow(world: JSONObject, modifier: Modifier, enabled: Boolean, onDetails: () -> Unit) {
    val details = listOfNotNull(
        world.textOrNull("game_mode"),
        world.textOrNull("game_version")?.let { "Saved by $it" },
        formatBytes(world.optLong("size_bytes")),
        world.optLong("imported_at_unix").takeIf { it > 0 }?.let { "Imported ${formatDate(it)}" }
    ).joinToString("  ·  ")
    Row(
        modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconTile(AstravaIcons.Globe, 44.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                world.optString("name", "Unnamed world"),
                color = Astrava.White, style = MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(details, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        SecondaryButton("DETAILS", onDetails, enabled = enabled)
    }
}

@Composable
private fun WorldDialog(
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
        confirmLabel = "SEND TO MINECRAFT",
        dismissLabel = "CLOSE",
        onConfirm = onSend,
        onDismiss = onDismiss,
        confirmEnabled = minecraft.acceptsPacks
    ) {
        Column {
            DataRow("Name in file", world.textOrNull("level_name") ?: "Not stored")
            DataRow("Game mode", world.textOrNull("game_mode") ?: "Unknown")
            DataRow("Saved by", world.textOrNull("game_version") ?: "Unknown")
            val played = world.optLong("last_played_unix")
            DataRow("Last played", if (played > 0) formatDate(played) else "Unknown")
            DataRow("Size", formatBytes(world.optLong("size_bytes")))
            DataRow(
                "Packs inside",
                "${world.optInt("behavior_packs")} behaviour · ${world.optInt("resource_packs")} resource",
                divider = false
            )
        }
        TransferNote("world", minecraft.acceptsPacks)
        SecondaryButton("SAVE A COPY…", onSave, Modifier.fillMaxWidth(), icon = AstravaIcons.Import)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("RENAME", onRename, Modifier.weight(1f), icon = AstravaIcons.Edit)
            SecondaryButton(
                "REMOVE", onRemove, Modifier.weight(1f), icon = AstravaIcons.Trash, color = Astrava.Danger
            )
        }
    }
}
