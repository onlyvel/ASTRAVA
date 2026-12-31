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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONObject

private const val NAME_LIMIT = 80
private const val DESCRIPTION_LIMIT = 500

private val Columns = listOf(
    TableColumn("opened", "Last opened", 96.dp, minTable = 420.dp),
    TableColumn("created", "Created", 96.dp, minTable = 300.dp)
)

@Composable
internal fun ProjectManagerScreen(
    projects: List<JSONObject>,
    activeProjectId: String?,
    loadState: LoadState,
    notice: Notice?,
    onDismissNotice: () -> Unit,
    onCreate: (String, String) -> Unit,
    onOpen: (String) -> Unit,
    onClose: () -> Unit,
    onDelete: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onRefresh: () -> Unit
) {
    var showCreate by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<JSONObject?>(null) }
    var pendingRename by remember { mutableStateOf<JSONObject?>(null) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    // An empty key keeps System Core's order.
    var sortKey by rememberSaveable { mutableStateOf("") }
    var ascending by rememberSaveable { mutableStateOf(true) }
    val loading = loadState == LoadState.Loading
    val active = projects.firstOrNull { it.optString("id") == activeProjectId }
    val sort = SortState(sortKey, ascending)
    val shown = when (sort.key) {
        NAME_COLUMN -> projects.sortedBy { it.optString("name").lowercase() }
        "opened" -> projects.sortedBy { it.optLong("last_opened_at_unix") }
        "created" -> projects.sortedBy { it.optLong("created_at_unix") }
        else -> projects
    }.let { if (sort.ascending) it else it.asReversed() }
    fun find(id: String?) = projects.firstOrNull { it.optString("id") == id }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader(
            "Projects",
            when {
                activeProjectId != null -> "Session open: ${active?.optString("name") ?: "a project"}"
                else -> "Local project records and sessions"
            }
        ) {
            IconAction(AstravaIcons.Refresh, "Refresh projects", onRefresh, enabled = !loading)
            PrimaryButton("New project", { showCreate = true }, icon = AstravaIcons.Add)
        }
        Workspace(
            Modifier.weight(1f).fillMaxWidth(),
            list = { modifier, twoPane ->
                if (!twoPane) {
                    find(selectedId)?.let { project ->
                        val id = project.optString("id")
                        val isActive = id == activeProjectId
                        AstravaDialog(
                            title = project.optString("name", "Unnamed project"),
                            icon = AstravaIcons.Projects,
                            confirmLabel = if (isActive) "Close session" else "Open session",
                            confirmEnabled = isActive || activeProjectId == null,
                            onConfirm = {
                                selectedId = null
                                if (isActive) onClose() else onOpen(id)
                            },
                            onDismiss = { selectedId = null },
                            actions = {
                                IconAction(AstravaIcons.Edit, "Rename", {
                                    selectedId = null
                                    pendingRename = JSONObject(project.toString())
                                })
                                IconAction(AstravaIcons.Trash, "Delete", {
                                    selectedId = null
                                    pendingDelete = JSONObject(project.toString())
                                }, enabled = !isActive, tint = Astrava.Danger)
                            }
                        ) { ProjectDetails(project, isActive, active) }
                    }
                }
                val current = if (twoPane) (find(selectedId) ?: active ?: shown.firstOrNull())
                    ?.optString("id") else null
                Column(modifier.paneSurface()) {
                    if (notice != null) {
                        Column(Modifier.padding(8.dp)) { NoticeBanner(notice, onDismissNotice) }
                    }
                    if (loadState is LoadState.Failed && projects.isNotEmpty()) {
                        Column(Modifier.padding(8.dp)) { NoticeBanner(Notice(loadState.message, Tone.ERROR)) }
                    }
                    if (!twoPane && activeProjectId != null) SessionBar(active, onClose)
                    if (projects.isEmpty()) {
                        ProjectState(loadState, onRefresh, { showCreate = true },
                            Modifier.weight(1f).fillMaxWidth().pageScroll())
                    } else {
                        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                            val columns = visibleColumns(Columns, maxWidth)
                            val listState = rememberLazyListState()
                            LaunchedEffect(sortKey, ascending) { listState.scrollToItem(0) }
                            Column {
                                TableHeader(columns, sort) { sortKey = it.key; ascending = it.ascending }
                                LazyColumn(state = listState) {
                                    items(shown, key = { it.optString("id") }) { project ->
                                        val id = project.optString("id")
                                        ProjectRow(
                                            project, columns,
                                            active = id == activeProjectId,
                                            selected = id == current
                                        ) { selectedId = id }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            inspector = { modifier, _ ->
                val project = find(selectedId) ?: active ?: shown.firstOrNull()
                if (project == null) {
                    Inspector(modifier) {
                        SectionTitle("Sessions")
                        Text(
                            "One project can be open at a time.",
                            color = Astrava.TextSecondary, style = MaterialTheme.typography.bodyMedium
                        )
                        Column {
                            DataRow("Saved projects", projects.size.toString())
                            DataRow("Stored", "On this device", divider = false)
                        }
                    }
                } else {
                    val id = project.optString("id")
                    val isActive = id == activeProjectId
                    key(id) {
                        Inspector(
                            modifier,
                            actions = {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (isActive) {
                                        SecondaryButton("Close session", onClose, Modifier.weight(1f),
                                            icon = AstravaIcons.Close)
                                    } else {
                                        PrimaryButton("Open session", { onOpen(id) }, Modifier.weight(1f),
                                            icon = AstravaIcons.Play, enabled = activeProjectId == null)
                                    }
                                    IconAction(AstravaIcons.Trash, "Delete",
                                        { pendingDelete = JSONObject(project.toString()) },
                                        enabled = !isActive, tint = Astrava.Danger)
                                }
                            }
                        ) {
                            InspectorTitle(
                                AstravaIcons.Projects, project.optString("name", "Unnamed project"),
                                if (isActive) "Session open" else "Project"
                            ) {
                                IconAction(AstravaIcons.Edit, "Rename",
                                    { pendingRename = JSONObject(project.toString()) })
                            }
                            ProjectDetails(project, isActive, active)
                        }
                    }
                }
            }
        )
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        var description by remember { mutableStateOf("") }
        AstravaDialog(
            title = "Create project",
            icon = AstravaIcons.Add,
            confirmLabel = "Create",
            confirmEnabled = name.trim().isNotEmpty(),
            onConfirm = {
                onCreate(name.trim(), description.trim())
                showCreate = false
            },
            onDismiss = { showCreate = false }
        ) {
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(NAME_LIMIT) },
                label = { Text("Project name") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                shape = Astrava.ItemShape,
                supportingText = { Text("${name.length} / $NAME_LIMIT") }
            )
            OutlinedTextField(
                value = description, onValueChange = { description = it.take(DESCRIPTION_LIMIT) },
                label = { Text("Description (optional)") }, minLines = 2, maxLines = 3,
                modifier = Modifier.fillMaxWidth(), shape = Astrava.ItemShape
            )
        }
    }

    pendingRename?.let { project ->
        var name by remember(project.optString("id")) { mutableStateOf(project.optString("name")) }
        AstravaDialog(
            title = "Rename project",
            icon = AstravaIcons.Edit,
            confirmLabel = "Save",
            confirmEnabled = name.trim().isNotEmpty(),
            onConfirm = {
                onRename(project.optString("id"), name.trim())
                pendingRename = null
            },
            onDismiss = { pendingRename = null }
        ) {
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(NAME_LIMIT) },
                label = { Text("Project name") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                shape = Astrava.ItemShape,
                supportingText = { Text("${name.length} / $NAME_LIMIT") }
            )
        }
    }

    pendingDelete?.let { project ->
        AstravaDialog(
            title = "Delete project?",
            icon = AstravaIcons.Trash,
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                onDelete(project.optString("id"))
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null }
        ) {
            Text(
                "“${project.optString("name")}” will be removed from the ASTRA project library. " +
                    "This cannot be undone.",
                color = Astrava.TextSecondary,
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
}

@Composable
private fun ProjectState(loadState: LoadState, onRefresh: () -> Unit, onCreate: () -> Unit, modifier: Modifier) {
    when (loadState) {
        LoadState.Loading -> StateView(
            "Loading projects", "Reading your project library.", modifier, tone = Tone.PROGRESS
        )
        is LoadState.Failed -> StateView(
            "Projects unavailable", loadState.message, modifier,
            icon = AstravaIcons.Alert, tone = Tone.ERROR
        ) { SecondaryButton("Try again", onRefresh, icon = AstravaIcons.Refresh) }
        LoadState.Ready -> StateView(
            "No projects yet",
            "A project is a local record with a name, description and session history.",
            modifier, icon = AstravaIcons.Projects
        ) { PrimaryButton("Create first project", onCreate, icon = AstravaIcons.Add) }
    }
}

/** One line for the open session where there is no room for the inspector. */
@Composable
private fun SessionBar(project: JSONObject?, onClose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Astrava.TouchTarget).hairlineBelow()
            .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Session open", color = Astrava.Success, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            Text(project?.optString("name") ?: "Active project", color = Astrava.White,
                style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        SecondaryButton("Close", onClose, icon = AstravaIcons.Close)
    }
}

@Composable
private fun ProjectDetails(project: JSONObject, isActive: Boolean, active: JSONObject?) {
    val description = project.optString("description")
    Text(
        description.ifBlank { "No description." },
        color = Astrava.TextSecondary, style = MaterialTheme.typography.bodyMedium,
        maxLines = 6, overflow = TextOverflow.Ellipsis
    )
    Column {
        DataRow("Session", if (isActive) "Open now" else "Closed",
            valueColor = if (isActive) Astrava.Success else Astrava.White)
        DataRow("Last opened", dateOf(project, "last_opened_at_unix"))
        DataRow("Created", dateOf(project, "created_at_unix"))
        DataRow("Updated", dateOf(project, "updated_at_unix"), divider = false)
    }
    if (!isActive && active != null) {
        Text(
            "Close “${active.optString("name")}” to open this one. One session runs at a time.",
            color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall
        )
    }
}

private fun dateOf(project: JSONObject, key: String): String {
    val seconds = project.optLong(key, 0L)
    return if (seconds > 0L) formatDate(seconds) else "Never"
}

@Composable
private fun ProjectRow(
    project: JSONObject,
    columns: List<TableColumn>,
    active: Boolean,
    selected: Boolean,
    onClick: () -> Unit
) {
    val cells = columns.map { column ->
        when (column.key) {
            "opened" -> dateOf(project, "last_opened_at_unix")
            "created" -> dateOf(project, "created_at_unix")
            else -> ""
        }
    }
    val description = project.optString("description")
    TableRow(
        icon = AstravaIcons.Projects,
        title = project.optString("name", "Unnamed project"),
        cells = cells,
        columns = columns,
        selected = selected,
        onClick = onClick,
        note = if (active) "Session open" else description.takeIf { it.isNotBlank() },
        noteTone = if (active) Tone.SUCCESS else Tone.NEUTRAL
    )
}
