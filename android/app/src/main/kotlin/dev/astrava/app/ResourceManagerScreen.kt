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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.astrava.platform.MinecraftIntegration
import org.json.JSONArray
import org.json.JSONObject

private const val ALL = "all"

/** How each resource kind reported by System Core is presented. */
internal enum class PackKind(val key: String, val label: String, val group: String, val icon: ImageVector) {
    BEHAVIOR("behavior_pack", "Behaviour pack", "Add-ons", AstravaIcons.Code),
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

private val Columns = listOf(
    TableColumn("version", "Version", 64.dp, minTable = 420.dp),
    TableColumn("size", "Size", 68.dp, minTable = 300.dp),
    TableColumn("added", "Added", 92.dp, minTable = 480.dp)
)

@Composable
internal fun ResourceManagerScreen(
    resources: List<JSONObject>,
    assessments: Map<String, JSONObject>,
    loadState: LoadState,
    notice: Notice?,
    onDismissNotice: () -> Unit,
    onImport: () -> Unit,
    onRefresh: () -> Unit,
    minecraft: MinecraftIntegration.Status,
    onOpenInMinecraft: (id: String) -> Unit,
    onSaveCopy: (id: String, name: String) -> Unit,
    onRemove: (id: String) -> Unit,
    focusId: String?,
    onFocusHandled: () -> Unit
) {
    val importing = notice?.tone == Tone.PROGRESS
    var filter by rememberSaveable { mutableStateOf(ALL) }
    var query by rememberSaveable { mutableStateOf("") }
    var sortKey by rememberSaveable { mutableStateOf("added") }
    var ascending by rememberSaveable { mutableStateOf(false) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var removeId by rememberSaveable { mutableStateOf<String?>(null) }

    // Opened from Home: show that pack, whatever was filtered before.
    LaunchedEffect(focusId) {
        if (focusId != null) {
            filter = ALL
            query = ""
            selectedId = focusId
            onFocusHandled()
        }
    }

    val counts = resources.groupingBy { PackKind.of(it) }.eachCount()
    // Add-ons and textures are always offered; rarer kinds appear once there is one.
    val kinds = PackKind.values().filter {
        it == PackKind.BEHAVIOR || it == PackKind.RESOURCE || (counts[it] ?: 0) > 0
    }
    // A view whose kind has gone falls back to showing everything.
    val activeFilter = filter.takeIf { key -> kinds.any { it.key == key } } ?: ALL
    val sort = SortState(sortKey, ascending)
    val shown = resources
        .filter { activeFilter == ALL || PackKind.of(it).key == activeFilter }
        .filter { query.isBlank() || it.optString("name").contains(query.trim(), ignoreCase = true) }
        .let { list ->
            val ordered = when (sort.key) {
                NAME_COLUMN -> list.sortedBy { it.optString("name").lowercase() }
                "version" -> list.sortedBy { versionOrder(it.optJSONArray("version")) }
                "size" -> list.sortedBy { it.optLong("size_bytes") }
                "added" -> list.sortedBy { it.optLong("imported_at_unix") }
                else -> list
            }
            if (sort.ascending) ordered else ordered.asReversed()
        }

    fun find(id: String?) = resources.firstOrNull { it.optString("id") == id }

    find(removeId)?.let { pack ->
        val uuid = pack.optString("header_uuid")
        val dependants = resources.count { other -> dependencies(other).any { it.optString("uuid") == uuid } }
        RemoveDialog(
            name = pack.optString("name"),
            warning = if (dependants == 0) null else
                "$dependants ${if (dependants == 1) "pack in the library depends" else "packs in the library depend"} on this one.",
            onConfirm = {
                onRemove(pack.optString("id"))
                removeId = null
            },
            onDismiss = { removeId = null }
        )
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val roomForSearch = maxWidth / LocalDensity.current.fontScale >= 600.dp
            val subtitle = if (resources.isEmpty()) "Private to ASTRA, separate from Minecraft" else
                "${plural(resources.size, "pack")}, ${formatBytes(resources.sumOf { it.optLong("size_bytes") })}, private to ASTRA"
            PageHeader("Library", subtitle) {
                if (roomForSearch && (resources.size > 3 || query.isNotEmpty())) {
                    SearchField(query, { query = it }, "Search packs", Modifier.width(200.dp))
                }
                IconAction(AstravaIcons.Refresh, "Refresh library", onRefresh,
                    enabled = loadState != LoadState.Loading)
                PrimaryButton("Import", onImport, icon = AstravaIcons.Import, busy = importing)
            }
        }
        Workspace(
            Modifier.weight(1f).fillMaxWidth(),
            list = { modifier, twoPane ->
                if (!twoPane) {
                    find(selectedId)?.let { pack ->
                        PackDialog(
                            pack = pack,
                            library = resources,
                            assessment = assessments[pack.optString("id")],
                            minecraft = minecraft,
                            onSend = { selectedId = null; onOpenInMinecraft(pack.optString("id")) },
                            onSave = { selectedId = null; onSaveCopy(pack.optString("id"), pack.optString("name")) },
                            onRemove = { removeId = pack.optString("id"); selectedId = null },
                            onDismiss = { selectedId = null }
                        )
                    }
                }
                val current = if (twoPane) (shown.firstOrNull { it.optString("id") == selectedId }
                    ?: shown.firstOrNull())?.optString("id") else null
                Column(modifier.paneSurface()) {
                    if (resources.isNotEmpty()) {
                        SegmentedTabs(
                            listOf(Segment(ALL, "All", resources.size)) +
                                kinds.map { Segment(it.key, it.group, counts[it] ?: 0) },
                            activeFilter,
                            { filter = it },
                            Modifier.fillMaxWidth().hairlineBelow()
                        )
                    }
                    if (notice != null) {
                        Column(Modifier.padding(8.dp)) { NoticeBanner(notice, onDismissNotice) }
                    }
                    if (loadState is LoadState.Failed && resources.isNotEmpty()) {
                        Column(Modifier.padding(8.dp)) { NoticeBanner(Notice(loadState.message, Tone.ERROR)) }
                    }
                    when {
                        resources.isEmpty() -> LibraryState(
                            loadState, importing, onImport, onRefresh,
                            Modifier.weight(1f).fillMaxWidth().pageScroll()
                        )
                        shown.isEmpty() -> NothingHere(
                            activeFilter, query, importing, onImport, { query = "" },
                            Modifier.weight(1f).fillMaxWidth().pageScroll()
                        )
                        else -> BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                            val columns = visibleColumns(Columns, maxWidth)
                            val listState = rememberLazyListState()
                            // A new order or view starts from the top.
                            LaunchedEffect(sortKey, ascending, activeFilter) { listState.scrollToItem(0) }
                            Column {
                                TableHeader(columns, sort) { sortKey = it.key; ascending = it.ascending }
                                LazyColumn(state = listState) {
                                    items(shown, key = { it.optString("id") }) { item ->
                                        PackRow(
                                            item,
                                            assessments[item.optString("id")],
                                            columns,
                                            selected = item.optString("id") == current,
                                            showKind = activeFilter == ALL,
                                            enabled = !importing
                                        ) { selectedId = item.optString("id") }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            inspector = { modifier ->
                val pack = shown.firstOrNull { it.optString("id") == selectedId } ?: shown.firstOrNull()
                if (pack == null) {
                    ImportRules(modifier)
                } else {
                    val id = pack.optString("id")
                    key(id) {
                        Inspector(
                            modifier,
                            actions = {
                                PrimaryButton(
                                    "Send to Minecraft", { onOpenInMinecraft(id) }, Modifier.fillMaxWidth(),
                                    icon = AstravaIcons.Send, enabled = minecraft.acceptsPacks && !importing
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SecondaryButton(
                                        "Save copy", { onSaveCopy(id, pack.optString("name")) },
                                        Modifier.weight(1f), icon = AstravaIcons.Save, enabled = !importing
                                    )
                                    IconAction(AstravaIcons.Trash, "Remove from ASTRA", { removeId = id },
                                        enabled = !importing, tint = Astrava.Danger)
                                }
                            }
                        ) {
                            val kind = PackKind.of(pack)
                            InspectorTitle(
                                kind.icon, pack.optString("name", "Unnamed pack"),
                                listOfNotNull(kind.label, versionText(pack.optJSONArray("version")))
                                    .joinToString(", ")
                            )
                            PackDetails(pack, resources, assessments[id], minecraft, showType = false)
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun LibraryState(
    loadState: LoadState,
    importing: Boolean,
    onImport: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier
) {
    when (loadState) {
        LoadState.Loading -> StateView(
            "Loading resources", "Reading your pack library.", modifier, tone = Tone.PROGRESS
        )
        is LoadState.Failed -> StateView(
            "Resources unavailable", loadState.message, modifier,
            icon = AstravaIcons.Alert, tone = Tone.ERROR
        ) { SecondaryButton("Try again", onRefresh, icon = AstravaIcons.Refresh) }
        LoadState.Ready -> StateView(
            "Your library is empty",
            "Choose a .mcpack or .mcaddon file. ASTRA checks each manifest and keeps a private copy.",
            modifier, icon = AstravaIcons.Import
        ) { PrimaryButton("Choose a pack", onImport, icon = AstravaIcons.Import, busy = importing) }
    }
}

/** A view or search with no match, while the library itself has packs. */
@Composable
private fun NothingHere(
    filter: String,
    query: String,
    importing: Boolean,
    onImport: () -> Unit,
    onClearSearch: () -> Unit,
    modifier: Modifier
) {
    if (query.isNotBlank()) {
        StateView("No match", "No pack here is called “${query.trim()}”.", modifier, icon = AstravaIcons.Search) {
            SecondaryButton("Clear search", onClearSearch, icon = AstravaIcons.Close)
        }
    } else {
        val kind = PackKind.values().firstOrNull { it.key == filter } ?: PackKind.UNKNOWN
        val (title, message) = when (kind) {
            PackKind.BEHAVIOR -> "No add-ons yet" to "Import a .mcaddon file, or a behaviour pack as .mcpack."
            PackKind.RESOURCE -> "No texture packs yet" to "Import a resource pack as .mcpack."
            else -> "Nothing here yet" to "Import a pack to see it in this view."
        }
        StateView(title, message, modifier, icon = kind.icon) {
            SecondaryButton("Import", onImport, icon = AstravaIcons.Import, enabled = !importing)
        }
    }
}

@Composable
private fun ImportRules(modifier: Modifier) {
    Inspector(modifier) {
        SectionTitle("What you can import")
        Column {
            DataRow("Packs and add-ons", ".mcpack, .mcaddon")
            DataRow("Archives", ".zip with a manifest")
            DataRow("Size limit", "1 GiB")
            DataRow("Game folders", "Never modified", divider = false)
        }
        Text(
            "Select a pack in the list to see its details here.",
            color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall
        )
    }
}

private fun versionText(version: JSONArray?): String? =
    if (version != null && version.length() >= 3) {
        "${version.optInt(0)}.${version.optInt(1)}.${version.optInt(2)}"
    } else null

private fun versionOrder(version: JSONArray?): Long =
    if (version == null) -1L else
        (0 until 3).fold(0L) { total, index -> total * 100_000L + version.optInt(index).coerceIn(0, 99_999) }

private fun dependencies(pack: JSONObject): List<JSONObject> {
    val array = pack.optJSONArray("dependencies") ?: return emptyList()
    return List(array.length()) { array.optJSONObject(it) }.filterNotNull()
}

private fun missingUuids(assessment: JSONObject?): Set<String> {
    val array = assessment?.optJSONArray("missing") ?: return emptySet()
    return List(array.length()) { array.optJSONObject(it)?.optString("uuid").orEmpty() }.toSet()
}

/** The one problem worth showing in the list, if any. */
private fun problemOf(assessment: JSONObject?): String? = when {
    assessment == null -> null
    assessment.optString("status") == "needs_newer_game" ->
        "Needs Minecraft ${versionText(assessment.optJSONArray("required_engine")) ?: "update"}"
    missingUuids(assessment).isNotEmpty() -> "Missing a required pack"
    else -> null
}

/** Everything ASTRA knows about one pack; shared by the inspector and the dialog. */
@Composable
private fun PackDetails(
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
private fun PackDialog(
    pack: JSONObject,
    library: List<JSONObject>,
    assessment: JSONObject?,
    minecraft: MinecraftIntegration.Status,
    onSend: () -> Unit,
    onSave: () -> Unit,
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
            IconAction(AstravaIcons.Trash, "Remove from ASTRA", onRemove, tint = Astrava.Danger)
        }
    ) { PackDetails(pack, library, assessment, minecraft, showType = true) }
}

@Composable
private fun PackRow(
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
