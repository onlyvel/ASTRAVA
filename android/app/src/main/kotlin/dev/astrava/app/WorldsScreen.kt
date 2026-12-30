package dev.astrava.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.astrava.platform.MinecraftIntegration
import org.json.JSONObject

private const val WORLD_NAME_LIMIT = 80

private fun JSONObject.textOrNull(key: String): String? =
    if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

private val Columns = listOf(
    TableColumn("mode", "Mode", 76.dp, minTable = 400.dp),
    TableColumn("version", "Saved by", 68.dp, minTable = 480.dp),
    TableColumn("size", "Size", 68.dp, minTable = 300.dp),
    TableColumn("added", "Added", 92.dp, minTable = 560.dp)
)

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
    onRemove: (id: String) -> Unit,
    focusId: String?,
    onFocusHandled: () -> Unit
) {
    val importing = notice?.tone == Tone.PROGRESS
    var query by rememberSaveable { mutableStateOf("") }
    var sortKey by rememberSaveable { mutableStateOf("added") }
    var ascending by rememberSaveable { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var renameId by rememberSaveable { mutableStateOf<String?>(null) }
    var removeId by rememberSaveable { mutableStateOf<String?>(null) }
    fun find(id: String?) = worlds.firstOrNull { it.optString("id") == id }

    LaunchedEffect(focusId) {
        if (focusId != null) {
            query = ""
            selectedId = focusId
            onFocusHandled()
        }
    }

    val sort = SortState(sortKey, ascending)
    val shown = worlds
        .filter { query.isBlank() || it.optString("name").contains(query.trim(), ignoreCase = true) }
        .let { list ->
            val ordered = when (sort.key) {
                NAME_COLUMN -> list.sortedBy { it.optString("name").lowercase() }
                "mode" -> list.sortedBy { it.textOrNull("game_mode").orEmpty() }
                "version" -> list.sortedBy { it.textOrNull("game_version").orEmpty() }
                "size" -> list.sortedBy { it.optLong("size_bytes") }
                "added" -> list.sortedBy { it.optLong("imported_at_unix") }
                else -> list
            }
            if (sort.ascending) ordered else ordered.asReversed()
        }

    find(renameId)?.let { world ->
        var name by remember(renameId) { mutableStateOf(world.optString("name")) }
        AstravaDialog(
            title = "Rename world",
            icon = AstravaIcons.Edit,
            confirmLabel = "Save",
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
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val roomForSearch = maxWidth / LocalDensity.current.fontScale >= 600.dp
            val subtitle = if (worlds.isEmpty()) "Exported worlds kept by ASTRA" else
                "${plural(worlds.size, "world")}, ${formatBytes(worlds.sumOf { it.optLong("size_bytes") })}, private to ASTRA"
            PageHeader("Worlds", subtitle) {
                if (roomForSearch && (worlds.size > 3 || query.isNotEmpty())) {
                    SearchField(query, { query = it }, "Search worlds", Modifier.width(200.dp))
                }
                IconAction(AstravaIcons.Refresh, "Refresh worlds", onRefresh, enabled = loadState != LoadState.Loading)
                PrimaryButton("Import world", onImport, icon = AstravaIcons.Import, busy = importing)
            }
        }
        Workspace(
            Modifier.weight(1f).fillMaxWidth(),
            list = { modifier, twoPane ->
                if (!twoPane) {
                    find(selectedId)?.let { world ->
                        val id = world.optString("id")
                        WorldDialog(
                            world = world,
                            minecraft = minecraft,
                            onSend = { selectedId = null; onOpenInMinecraft(id) },
                            onSave = { selectedId = null; onSaveCopy(id, world.optString("name")) },
                            onRename = { selectedId = null; renameId = id },
                            onRemove = { selectedId = null; removeId = id },
                            onDismiss = { selectedId = null }
                        )
                    }
                }
                val current = if (twoPane) (shown.firstOrNull { it.optString("id") == selectedId }
                    ?: shown.firstOrNull())?.optString("id") else null
                Column(modifier.paneSurface()) {
                    if (notice != null) {
                        Column(Modifier.padding(8.dp)) { NoticeBanner(notice, onDismissNotice) }
                    }
                    if (loadState is LoadState.Failed && worlds.isNotEmpty()) {
                        Column(Modifier.padding(8.dp)) { NoticeBanner(Notice(loadState.message, Tone.ERROR)) }
                    }
                    val stateModifier = Modifier.weight(1f).fillMaxWidth().pageScroll()
                    when {
                        worlds.isEmpty() -> when (loadState) {
                            LoadState.Loading -> StateView(
                                "Loading worlds", "Reading your library.", stateModifier, tone = Tone.PROGRESS
                            )
                            is LoadState.Failed -> StateView(
                                "Worlds unavailable", loadState.message, stateModifier,
                                icon = AstravaIcons.Alert, tone = Tone.ERROR
                            ) { SecondaryButton("Try again", onRefresh, icon = AstravaIcons.Refresh) }
                            LoadState.Ready -> StateView(
                                "No worlds yet",
                                "In Minecraft, edit a world and choose Export World. Then import that .mcworld here.",
                                stateModifier, icon = AstravaIcons.Globe
                            ) {
                                PrimaryButton("Choose a world", onImport, icon = AstravaIcons.Import, busy = importing)
                            }
                        }
                        shown.isEmpty() -> StateView(
                            "No match", "No world is called “${query.trim()}”.", stateModifier,
                            icon = AstravaIcons.Search
                        ) { SecondaryButton("Clear search", { query = "" }, icon = AstravaIcons.Close) }
                        else -> BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                            val columns = visibleColumns(Columns, maxWidth)
                            val listState = rememberLazyListState()
                            LaunchedEffect(sortKey, ascending) { listState.scrollToItem(0) }
                            Column {
                                TableHeader(columns, sort) { sortKey = it.key; ascending = it.ascending }
                                LazyColumn(state = listState) {
                                    items(shown, key = { it.optString("id") }) { world ->
                                        WorldRow(
                                            world, columns,
                                            selected = world.optString("id") == current,
                                            enabled = !importing
                                        ) { selectedId = world.optString("id") }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            inspector = { modifier ->
                val world = shown.firstOrNull { it.optString("id") == selectedId } ?: shown.firstOrNull()
                if (world == null) {
                    Inspector(modifier) {
                        SectionTitle("About world copies")
                        Text(
                            "ASTRA keeps the .mcworld files you export from Minecraft. They are copies: " +
                                "playing in Minecraft does not change them.",
                            color = Astrava.TextSecondary, style = MaterialTheme.typography.bodyMedium
                        )
                        Column {
                            DataRow("Accepted", ".mcworld")
                            DataRow("Game folders", "Never modified", divider = false)
                        }
                    }
                } else {
                    val id = world.optString("id")
                    key(id) {
                        Inspector(
                            modifier,
                            actions = {
                                PrimaryButton(
                                    "Send to Minecraft", { onOpenInMinecraft(id) }, Modifier.fillMaxWidth(),
                                    icon = AstravaIcons.Send, enabled = minecraft.acceptsPacks && !importing
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SecondaryButton(
                                        "Save copy", { onSaveCopy(id, world.optString("name")) },
                                        Modifier.weight(1f), icon = AstravaIcons.Save, enabled = !importing
                                    )
                                    IconAction(AstravaIcons.Edit, "Rename", { renameId = id }, enabled = !importing)
                                    IconAction(AstravaIcons.Trash, "Remove from ASTRA", { removeId = id },
                                        enabled = !importing, tint = Astrava.Danger)
                                }
                            }
                        ) {
                            InspectorTitle(
                                AstravaIcons.Globe, world.optString("name", "Unnamed world"),
                                listOfNotNull("World", world.textOrNull("game_mode")).joinToString(", ")
                            )
                            WorldDetails(world, minecraft)
                            Text(
                                "This is a copy. Playing in Minecraft does not change it, so export again " +
                                    "to keep newer progress.",
                                color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun WorldRow(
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
private fun WorldDetails(world: JSONObject, minecraft: MinecraftIntegration.Status) {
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
