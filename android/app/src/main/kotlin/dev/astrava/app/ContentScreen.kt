package dev.astrava.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.astrava.content.HistoryEntry
import dev.astrava.content.HistoryKind
import dev.astrava.content.HistoryOutcome
import dev.astrava.content.HistoryStore
import dev.astrava.download.DownloadItem
import dev.astrava.download.DownloadState
import dev.astrava.platform.MinecraftIntegration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** The views of the Content Manager. The kind views use System Core's kind keys. */
internal object ContentTab {
    const val ALL = "all"
    const val WORLDS = "worlds"
    const val OTHER = "other"
    const val IMPORTS = "imports"
    const val DOWNLOADS = "downloads"
}

private const val PACK_NAME_LIMIT = 120
private const val WORLD_NAME_LIMIT = 80

/** A pack or a world, as one list shows them. [pack] is null for a world. */
private class ContentItem(val record: JSONObject, val pack: PackKind?) {
    val id: String = record.optString("id")
    /** How the rest of the app names this item: `pack:<id>` or `world:<id>`. */
    val key = (if (pack == null) "world:" else "pack:") + id
    val name: String = record.optString("name", if (pack == null) "Unnamed world" else "Unnamed pack")
    val icon: ImageVector get() = pack?.icon ?: AstravaIcons.Globe
    val kind: String get() = pack?.label ?: "World"
    val size: Long get() = record.optLong("size_bytes")
    val added: Long get() = record.optLong("imported_at_unix")
    val version: String?
        get() = if (pack != null) versionText(record.optJSONArray("version")) else record.textOrNull("game_version")

    fun isIn(tab: String): Boolean = when (tab) {
        ContentTab.ALL -> true
        ContentTab.WORLDS -> pack == null
        ContentTab.OTHER -> pack == PackKind.INTERFACE || pack == PackKind.UNKNOWN
        else -> pack?.key == tab
    }
}

private val Columns = listOf(
    TableColumn("version", "Version", 72.dp, minTable = 420.dp),
    TableColumn("size", "Size", 68.dp, minTable = 300.dp),
    TableColumn("added", "Added", 92.dp, minTable = 560.dp)
)

/** What the Content Manager can ask the app to do with one item. */
internal class ContentCommands(
    val open: (key: String) -> Unit,
    val save: (key: String, name: String) -> Unit,
    val rename: (key: String, name: String) -> Unit,
    val remove: (key: String) -> Unit
)

/**
 * Everything ASTRA holds, whether it was imported or downloaded, with the record
 * of how it got there.
 */
@Composable
internal fun ContentScreen(
    tab: String,
    onTab: (String) -> Unit,
    packs: List<JSONObject>,
    worlds: List<JSONObject>,
    assessments: Map<String, JSONObject>,
    loadState: LoadState,
    notice: Notice?,
    onDismissNotice: () -> Unit,
    minecraft: MinecraftIntegration.Status,
    onImport: () -> Unit,
    onRefresh: () -> Unit,
    commands: ContentCommands,
    history: HistoryStore,
    downloads: List<DownloadItem>,
    downloadActions: DownloadActions,
    focusKey: String?,
    onFocusHandled: () -> Unit
) {
    val importing = notice?.tone == Tone.PROGRESS
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var sortKey by rememberSaveable { mutableStateOf("added") }
    var ascending by rememberSaveable { mutableStateOf(false) }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var renameKey by rememberSaveable { mutableStateOf<String?>(null) }
    var removeKey by rememberSaveable { mutableStateOf<String?>(null) }

    val all = remember(packs, worlds) {
        packs.map { ContentItem(it, PackKind.of(it)) } + worlds.map { ContentItem(it, null) }
    }
    fun find(key: String?) = all.firstOrNull { it.key == key }

    // Opened from Home: show that item, whatever was filtered before.
    LaunchedEffect(focusKey) {
        if (focusKey != null) {
            onTab(ContentTab.ALL)
            query = ""
            selectedKey = focusKey
            onFocusHandled()
        }
    }

    val counts = all.mapNotNull { it.pack }.groupingBy { it }.eachCount()
    val templates = counts[PackKind.WORLD] ?: 0
    val other = (counts[PackKind.INTERFACE] ?: 0) + (counts[PackKind.UNKNOWN] ?: 0)
    val active = downloads.count { it.isActive }
    // An empty view carries no number; the tabs then fit more screens.
    fun some(count: Int) = count.takeIf { it > 0 }
    val tabs = buildList {
        add(Segment(ContentTab.ALL, "All", some(all.size)))
        add(Segment(PackKind.BEHAVIOR.key, "Add-ons", some(counts[PackKind.BEHAVIOR] ?: 0)))
        add(Segment(PackKind.RESOURCE.key, "Resource packs", some(counts[PackKind.RESOURCE] ?: 0)))
        add(Segment(ContentTab.WORLDS, "Worlds", some(worlds.size)))
        add(Segment(PackKind.SKIN.key, "Skins", some(counts[PackKind.SKIN] ?: 0)))
        if (templates > 0) add(Segment(PackKind.WORLD.key, "Templates", templates))
        if (other > 0) add(Segment(ContentTab.OTHER, "Other", other))
        add(Segment(ContentTab.IMPORTS, "Imports"))
        add(Segment(ContentTab.DOWNLOADS, "Downloads", active.takeIf { it > 0 }))
    }
    // A view whose kind has gone falls back to showing everything.
    val view = tab.takeIf { key -> tabs.any { it.key == key } } ?: ContentTab.ALL
    val listing = view != ContentTab.IMPORTS && view != ContentTab.DOWNLOADS

    val sort = SortState(sortKey, ascending)
    val shown = all
        .filter { it.isIn(view) }
        .filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }
        .let { list ->
            val ordered = when (sort.key) {
                NAME_COLUMN -> list.sortedBy { it.name.lowercase() }
                "version" -> list.sortedBy { GameSortKey(it.version) }
                "size" -> list.sortedBy { it.size }
                else -> list.sortedBy { it.added }
            }
            if (sort.ascending) ordered else ordered.asReversed()
        }

    find(renameKey)?.let { item ->
        var name by remember(renameKey) { mutableStateOf(item.name) }
        val limit = if (item.pack == null) WORLD_NAME_LIMIT else PACK_NAME_LIMIT
        AstravaDialog(
            title = if (item.pack == null) "Rename world" else "Rename pack",
            icon = AstravaIcons.Edit,
            confirmLabel = "Save",
            confirmEnabled = name.trim().isNotEmpty(),
            onConfirm = {
                commands.rename(item.key, name.trim())
                renameKey = null
            },
            onDismiss = { renameKey = null }
        ) {
            FormField(name, { name = it.take(limit) }, "Name in ASTRA",
                hint = "The name inside the file stays as it is.")
        }
    }
    find(removeKey)?.let { item ->
        val uuid = item.record.optString("header_uuid")
        val dependants = if (item.pack == null) 0 else
            packs.count { other -> dependencies(other).any { it.optString("uuid") == uuid } }
        RemoveDialog(
            name = item.name,
            warning = if (dependants == 0) null else
                "$dependants ${if (dependants == 1) "pack in the library depends" else "packs in the library depend"} on this one.",
            onConfirm = {
                commands.remove(item.key)
                removeKey = null
            },
            onDismiss = { removeKey = null }
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val room = maxWidth / LocalDensity.current.fontScale
        val roomForSearch = room >= 980.dp
        // On smaller screens the views need the width: the library refreshes by itself after
        // every change, and the narrowest drop the button's label too.
        val roomForRefresh = room >= 900.dp
        val roomForLabel = room >= 640.dp
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
            TabbedHeader(tabs, view, onTab) {
                if (listing) {
                    if (roomForSearch) {
                        SearchField(query, { query = it }, "Search your library", Modifier.width(220.dp))
                    } else {
                        IconAction(AstravaIcons.Search, "Search your library", {
                            searching = !searching
                            if (!searching) query = ""
                        })
                    }
                }
                if (roomForRefresh) {
                    IconAction(AstravaIcons.Refresh, "Refresh library", onRefresh,
                        enabled = loadState != LoadState.Loading)
                }
                if (roomForLabel) {
                    PrimaryButton("Import", onImport, icon = AstravaIcons.Import, busy = importing)
                } else {
                    IconAction(AstravaIcons.Import, "Import", onImport, enabled = !importing)
                }
            }
            if (listing && searching && !roomForSearch) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                SearchField(query, { query = it }, "Search your library", Modifier.fillMaxWidth(), focus)
            }
            val rest = Modifier.weight(1f).fillMaxWidth()
            if (!listing) {
                Column(rest.paneSurface()) {
                    if (notice != null) {
                        Column(Modifier.padding(8.dp)) { NoticeBanner(notice, onDismissNotice) }
                    }
                    History(
                        history,
                        if (view == ContentTab.IMPORTS) HistoryKind.IMPORT else HistoryKind.DOWNLOAD,
                        // Anything that may have added an entry.
                        changes = listOf(notice, downloads.map { it.spec.id to it.state.javaClass }),
                        downloads = if (view == ContentTab.DOWNLOADS) downloads else emptyList(),
                        actions = downloadActions,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )
                }
                return@Column
            }
            Workspace(
                rest,
                list = { modifier, twoPane ->
                    if (!twoPane) {
                        find(selectedKey)?.let { item ->
                            ItemDialog(item, packs, assessments, minecraft, commands,
                                onRename = { renameKey = item.key; selectedKey = null },
                                onRemove = { removeKey = item.key; selectedKey = null },
                                onDismiss = { selectedKey = null })
                        }
                    }
                    val current = if (twoPane) (shown.firstOrNull { it.key == selectedKey }
                        ?: shown.firstOrNull())?.key else null
                    Column(modifier.paneSurface()) {
                        if (notice != null) {
                            Column(Modifier.padding(8.dp)) { NoticeBanner(notice, onDismissNotice) }
                        }
                        if (loadState is LoadState.Failed && all.isNotEmpty()) {
                            Column(Modifier.padding(8.dp)) { NoticeBanner(Notice(loadState.message, Tone.ERROR)) }
                        }
                        val body = Modifier.weight(1f).fillMaxWidth()
                        when {
                            all.isEmpty() -> EmptyLibrary(loadState, importing, onImport, onRefresh,
                                body.pageScroll())
                            shown.isEmpty() -> NothingHere(view, query, importing, onImport, { query = "" },
                                body.pageScroll())
                            else -> BoxWithConstraints(body) {
                                val columns = visibleColumns(Columns, maxWidth)
                                val listState = rememberLazyListState()
                                // A new order or view starts from the top.
                                LaunchedEffect(sortKey, ascending, view) { listState.scrollToItem(0) }
                                Column {
                                    TableHeader(columns, sort) { sortKey = it.key; ascending = it.ascending }
                                    LazyColumn(state = listState) {
                                        items(shown, key = { it.key }) { item ->
                                            ItemRow(item, assessments[item.id], columns,
                                                selected = item.key == current,
                                                showKind = view == ContentTab.ALL,
                                                enabled = !importing
                                            ) { selectedKey = item.key }
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                inspector = { modifier, short ->
                    val item = shown.firstOrNull { it.key == selectedKey } ?: shown.firstOrNull()
                    if (item == null) {
                        ImportRules(modifier)
                    } else {
                        key(item.key) {
                            Inspector(
                                modifier,
                                actions = {
                                    ContentActions(
                                        short, minecraft.acceptsPacks, importing,
                                        onSend = { commands.open(item.key) },
                                        onSave = { commands.save(item.key, item.name) },
                                        onRename = { renameKey = item.key },
                                        onRemove = { removeKey = item.key }
                                    )
                                }
                            ) {
                                InspectorTitle(
                                    item.icon, item.name,
                                    listOfNotNull(item.kind, item.pack?.let { item.version }).joinToString(", ")
                                )
                                if (item.pack == null) WorldDetails(item.record, minecraft)
                                else PackDetails(item.record, packs, assessments[item.id], minecraft, showType = false)
                            }
                        }
                    }
                }
            )
        }
    }
}

/** Orders version names by their numbers, so 1.9 comes before 1.21. */
private class GameSortKey(version: String?) : Comparable<GameSortKey> {
    private val parts = version.orEmpty().split('.').map { it.toIntOrNull() ?: 0 }
    override fun compareTo(other: GameSortKey): Int {
        for (index in 0 until maxOf(parts.size, other.parts.size)) {
            val difference = parts.getOrElse(index) { 0 }.compareTo(other.parts.getOrElse(index) { 0 })
            if (difference != 0) return difference
        }
        return 0
    }
}

@Composable
private fun ItemRow(
    item: ContentItem,
    assessment: JSONObject?,
    columns: List<TableColumn>,
    selected: Boolean,
    showKind: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    if (item.pack == null) {
        WorldRow(item.record, columns, selected, enabled, onClick)
    } else {
        PackRow(item.record, assessment, columns, selected, showKind, enabled, onClick)
    }
}

@Composable
private fun ItemDialog(
    item: ContentItem,
    packs: List<JSONObject>,
    assessments: Map<String, JSONObject>,
    minecraft: MinecraftIntegration.Status,
    commands: ContentCommands,
    onRename: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    val send = { onDismiss(); commands.open(item.key) }
    val save = { onDismiss(); commands.save(item.key, item.name) }
    if (item.pack == null) {
        WorldDialog(item.record, minecraft, send, save, onRename, onRemove, onDismiss)
    } else {
        PackDialog(item.record, packs, assessments[item.id], minecraft, send, save, onRename, onRemove, onDismiss)
    }
}

// ---------------------------------------------------------------- history

/** What came in and how it went; for downloads, what is still under way too. */
@Composable
private fun History(
    history: HistoryStore,
    kind: HistoryKind,
    changes: List<Any?>,
    downloads: List<DownloadItem>,
    actions: DownloadActions,
    modifier: Modifier
) {
    val scope = rememberCoroutineScope()
    var cleared by remember { mutableIntStateOf(0) }
    val entries by produceState<List<HistoryEntry>?>(null, kind, changes, cleared) {
        value = withContext(Dispatchers.IO) { history.list(kind) }
    }
    val waiting = downloads.filter { it.state !is DownloadState.Done }
    val list = entries ?: return

    if (waiting.isEmpty() && list.isEmpty()) {
        if (kind == HistoryKind.IMPORT) {
            StateView("Nothing imported yet", "Each file you import is noted here with how it went.",
                modifier.pageScroll(), icon = AstravaIcons.History)
        } else {
            StateView("No downloads yet", "Downloads from the Resource Center show their progress here.",
                modifier.pageScroll(), icon = AstravaIcons.Download)
        }
        return
    }
    LazyColumn(modifier) {
        items(waiting, key = { "live:" + it.spec.id }) { item ->
            Row(
                Modifier.fillMaxWidth().hairlineBelow().padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    Modifier.weight(1f).padding(vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(item.spec.title, color = Astrava.White, style = MaterialTheme.typography.titleSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    DownloadProgress(item)
                }
                DownloadControls(item, actions.resume, actions.pause, actions.cancel)
            }
        }
        if (list.isNotEmpty()) {
            item(key = "heading") {
                SectionTitle("History", Modifier.padding(start = 14.dp, end = 8.dp, top = 6.dp)) {
                    SecondaryButton("Clear history", {
                        scope.launch {
                            withContext(Dispatchers.IO) { history.clear(kind) }
                            cleared++
                        }
                    }, icon = AstravaIcons.Trash)
                }
            }
        }
        items(list, key = { it.id }) { HistoryRow(it) }
    }
}

@Composable
private fun HistoryRow(entry: HistoryEntry) {
    val tone = when (entry.outcome) {
        HistoryOutcome.COMPLETED -> Tone.SUCCESS
        HistoryOutcome.FAILED -> Tone.ERROR
        HistoryOutcome.SKIPPED, HistoryOutcome.CANCELLED -> Tone.NEUTRAL
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).hairlineBelow()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToneIcon(tone, 18.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(entry.title, color = Astrava.White, style = MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(entry.detail, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall,
                maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (entry.source.startsWith("github:")) {
                Text("From ${entry.source.removePrefix("github:")}", color = Astrava.TextSecondary,
                    style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(entry.outcome.label, color = tone.color(), style = MaterialTheme.typography.labelMedium)
            Text(formatDate(entry.at), color = Astrava.TextSecondary, style = MaterialTheme.typography.labelSmall)
        }
    }
}

// ---------------------------------------------------------------- empty views

@Composable
private fun EmptyLibrary(
    loadState: LoadState,
    importing: Boolean,
    onImport: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier
) {
    when (loadState) {
        LoadState.Loading -> StateView(
            "Loading your library", "Reading packs and worlds.", modifier, tone = Tone.PROGRESS
        )
        is LoadState.Failed -> StateView(
            "Library unavailable", loadState.message, modifier, icon = AstravaIcons.Alert, tone = Tone.ERROR
        ) { SecondaryButton("Try again", onRefresh, icon = AstravaIcons.Refresh) }
        LoadState.Ready -> StateView(
            "Your library is empty",
            "Import a .mcpack, .mcaddon, .mcworld or .mctemplate file, or download a project from the " +
                "Resource Center. ASTRA checks each one and keeps a private copy.",
            modifier, icon = AstravaIcons.Import
        ) { PrimaryButton("Choose a file", onImport, icon = AstravaIcons.Import, busy = importing) }
    }
}

/** A view or search with no match, while the library itself has content. */
@Composable
private fun NothingHere(
    view: String,
    query: String,
    importing: Boolean,
    onImport: () -> Unit,
    onClearSearch: () -> Unit,
    modifier: Modifier
) {
    if (query.isNotBlank()) {
        StateView("No match", "Nothing here is called “${query.trim()}”.", modifier, icon = AstravaIcons.Search) {
            SecondaryButton("Clear search", onClearSearch, icon = AstravaIcons.Close)
        }
        return
    }
    val (title, message) = when (view) {
        PackKind.BEHAVIOR.key -> "No add-ons yet" to "Import a .mcaddon file, or a behaviour pack as .mcpack."
        PackKind.RESOURCE.key -> "No resource packs yet" to "Import a resource pack as .mcpack."
        PackKind.SKIN.key -> "No skin packs yet" to "Import a skin pack as .mcpack."
        ContentTab.WORLDS -> "No worlds yet" to
            "In Minecraft, edit a world and choose Export World. Then import that .mcworld here."
        else -> "Nothing here yet" to "Import a file to see it in this view."
    }
    StateView(title, message, modifier, icon = AstravaIcons.Import) {
        SecondaryButton("Import", onImport, icon = AstravaIcons.Import, enabled = !importing)
    }
}

@Composable
private fun ImportRules(modifier: Modifier) {
    Inspector(modifier) {
        SectionTitle("What you can import")
        Column {
            DataRow("Packs and add-ons", ".mcpack, .mcaddon")
            DataRow("Worlds", ".mcworld")
            DataRow("Templates", ".mctemplate")
            DataRow("Archives", ".zip with a manifest")
            DataRow("Size limit", "1 GiB", divider = false)
        }
        Text(
            "ASTRA reads each file before keeping it and never installs anything into Minecraft by itself.",
            color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall
        )
    }
}
