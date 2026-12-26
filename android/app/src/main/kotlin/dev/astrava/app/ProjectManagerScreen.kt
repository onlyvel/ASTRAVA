package dev.astrava.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONObject

private const val NAME_LIMIT = 80
private const val DESCRIPTION_LIMIT = 500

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
    val loading = loadState == LoadState.Loading
    val active = projects.firstOrNull { it.optString("id") == activeProjectId }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader(AstravaIcons.Projects, "Project Workspace", "Local ASTRAVA project records and sessions.") {
            IconAction(AstravaIcons.Refresh, "Refresh projects", onRefresh, enabled = !loading)
            PrimaryButton("NEW PROJECT", { showCreate = true }, icon = AstravaIcons.Add)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val twoPane = maxWidth >= 600.dp
            val paneHeight = maxOf(maxHeight, 220.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
                LazyColumn(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (notice != null) {
                        item(key = "notice") { NoticeBanner(notice, onDismissNotice) }
                    }
                    if (loadState is LoadState.Failed && projects.isNotEmpty()) {
                        item(key = "stale") { NoticeBanner(Notice(loadState.message, Tone.ERROR)) }
                    }
                    if (!twoPane && activeProjectId != null) {
                        item(key = "session") { SessionPanel(active, activeProjectId, projects.size, onClose, Modifier.fillMaxWidth()) }
                    }
                    if (projects.isEmpty()) {
                        item(key = "state") {
                            ProjectState(loadState, onRefresh, { showCreate = true },
                                Modifier.fillParentMaxWidth().heightIn(min = paneHeight))
                        }
                    } else {
                        items(projects, key = { it.optString("id") }) { project ->
                            val id = project.optString("id")
                            ProjectCard(
                                project = project,
                                active = id == activeProjectId,
                                canOpen = activeProjectId == null,
                                onOpen = { onOpen(id) },
                                onRename = { pendingRename = JSONObject(project.toString()) },
                                onDelete = { pendingDelete = JSONObject(project.toString()) }
                            )
                        }
                    }
                }
                if (twoPane) {
                    SessionPanel(
                        active, activeProjectId, projects.size, onClose,
                        Modifier.width(236.dp).fillMaxHeight(),
                        scrollable = true
                    )
                }
            }
        }
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        var description by remember { mutableStateOf("") }
        AstravaDialog(
            title = "Create project",
            icon = AstravaIcons.Add,
            confirmLabel = "CREATE",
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
            confirmLabel = "SAVE",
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
            confirmLabel = "DELETE",
            destructive = true,
            onConfirm = {
                onDelete(project.optString("id"))
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null }
        ) {
            Text(
                "“${project.optString("name")}” will be removed from the ASTRAVA project library. " +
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
        ) { SecondaryButton("TRY AGAIN", onRefresh, icon = AstravaIcons.Refresh) }
        LoadState.Ready -> StateView(
            "No projects yet",
            "A project is a local record with a name, description and session history.",
            modifier, icon = AstravaIcons.Projects
        ) { PrimaryButton("CREATE FIRST PROJECT", onCreate, icon = AstravaIcons.Add) }
    }
}

@Composable
private fun SessionPanel(
    project: JSONObject?,
    activeProjectId: String?,
    projectCount: Int,
    onClose: () -> Unit,
    modifier: Modifier,
    // Only the side pane scrolls by itself. Inside the list the panel must not:
    // a scroll container nested in a LazyColumn item crashes at measure time.
    scrollable: Boolean = false
) {
    val open = activeProjectId != null
    val scroll = rememberScrollState()
    Column(
        modifier.astravaPanel()
            .then(if (scrollable) Modifier.verticalScroll(scroll) else Modifier)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        StatusChip(if (open) "Session open" else "No session", if (open) Tone.SUCCESS else Tone.NEUTRAL)
        if (open) {
            Text(
                project?.optString("name") ?: "Active project",
                color = Astrava.White, style = MaterialTheme.typography.titleLarge,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            val description = project?.optString("description").orEmpty()
            if (description.isNotBlank()) {
                Text(description, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            SecondaryButton("CLOSE SESSION", onClose, Modifier.fillMaxWidth(), icon = AstravaIcons.Close)
            project?.let {
                DataRow("Created", dateOf(it, "created_at_unix"))
                DataRow("Updated", dateOf(it, "updated_at_unix"))
            }
        } else {
            Text(
                "Open a project to make it the active session. Only one session can be open at a time.",
                color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall
            )
            DataRow("Saved projects", projectCount.toString())
            DataRow("Stored", "On this device")
        }
    }
}

private fun dateOf(project: JSONObject, key: String): String {
    val seconds = project.optLong(key, 0L)
    return if (seconds > 0L) formatDate(seconds) else "Never"
}

@Composable
private fun ProjectCard(
    project: JSONObject,
    active: Boolean,
    canOpen: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val name = project.optString("name", "Unnamed project")
    val edge by animateColorAsState(if (active) Astrava.Silver.copy(alpha = 0.7f) else Astrava.Line, label = "edge")
    Row(
        Modifier.fillMaxWidth().clip(Astrava.ItemShape).background(Astrava.PanelFill)
            .border(1.dp, edge, Astrava.ItemShape)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(44.dp).clip(Astrava.TileShape)
                .background(if (active) Astrava.SilverFill else Astrava.RaisedFill),
            contentAlignment = Alignment.Center
        ) {
            Text(
                name.trim().take(1).uppercase(),
                color = if (active) Astrava.Midnight else Astrava.Silver,
                style = MaterialTheme.typography.headlineSmall
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = Astrava.White, style = MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                project.optString("description").ifBlank { "No description" },
                color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                if (active) {
                    "SESSION OPEN"
                } else if (project.optLong("last_opened_at_unix", 0L) > 0L) {
                    "OPENED ${dateOf(project, "last_opened_at_unix").uppercase()}"
                } else {
                    "CREATED ${dateOf(project, "created_at_unix").uppercase()}"
                },
                color = if (active) Astrava.Success else Astrava.Silver,
                style = MaterialTheme.typography.labelSmall, maxLines = 1
            )
        }
        Spacer(Modifier.width(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (canOpen) {
                SecondaryButton("OPEN", onOpen)
            }
            IconAction(AstravaIcons.Edit, "Rename", onRename)
            IconAction(AstravaIcons.Trash, "Delete", onDelete, enabled = !active, tint = Astrava.Danger)
        }
    }
}
