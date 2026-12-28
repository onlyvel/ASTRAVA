package dev.astrava.app

import androidx.compose.foundation.background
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
    var byName by rememberSaveable { mutableStateOf(false) }
    val shown = if (byName) projects.sortedBy { it.optString("name").lowercase() } else projects

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader(AstravaIcons.Projects, "Projects", "Local ASTRA project records and sessions") {
            IconAction(AstravaIcons.Refresh, "Refresh projects", onRefresh, enabled = !loading)
            PrimaryButton("NEW PROJECT", { showCreate = true }, icon = AstravaIcons.Add)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val twoPane = maxWidth >= 600.dp
            val paneHeight = maxOf(maxHeight, 220.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LazyColumn(Modifier.weight(1f).fillMaxHeight()) {
                    if (notice != null) {
                        item(key = "notice") {
                            Column(Modifier.padding(bottom = 8.dp)) { NoticeBanner(notice, onDismissNotice) }
                        }
                    }
                    if (loadState is LoadState.Failed && projects.isNotEmpty()) {
                        item(key = "stale") {
                            Column(Modifier.padding(bottom = 8.dp)) {
                                NoticeBanner(Notice(loadState.message, Tone.ERROR))
                            }
                        }
                    }
                    if (!twoPane && activeProjectId != null) {
                        item(key = "session") {
                            SessionBar(active, onClose)
                        }
                    }
                    if (projects.isEmpty()) {
                        item(key = "state") {
                            ProjectState(loadState, onRefresh, { showCreate = true },
                                Modifier.fillParentMaxWidth().heightIn(min = paneHeight))
                        }
                    } else {
                        if (projects.size > 1) {
                            item(key = "sort") {
                                Row(
                                    Modifier.padding(bottom = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ChoiceChip("Default order", !byName, { byName = false })
                                    ChoiceChip("Name A–Z", byName, { byName = true }, AstravaIcons.Sort)
                                }
                            }
                        }
                        itemsIndexed(shown, key = { _, item -> item.optString("id") }) { index, project ->
                            val id = project.optString("id")
                            ProjectCard(
                                project = project,
                                modifier = Modifier.entrance(index.coerceAtMost(6)).sheetRow(
                                    first = index == 0, last = index == shown.lastIndex,
                                    marked = id == activeProjectId
                                ),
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
                    SidePane(Modifier.width(216.dp).fillMaxHeight()) {
                        Session(active, activeProjectId, projects.size, onClose)
                    }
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
        ) { SecondaryButton("TRY AGAIN", onRefresh, icon = AstravaIcons.Refresh) }
        LoadState.Ready -> StateView(
            "No projects yet",
            "A project is a local record with a name, description and session history.",
            modifier, icon = AstravaIcons.Projects
        ) { PrimaryButton("CREATE FIRST PROJECT", onCreate, icon = AstravaIcons.Add) }
    }
}

/** One line for the open session where there is no room for a side pane. */
@Composable
private fun SessionBar(project: JSONObject?, onClose: () -> Unit) {
    Row(
        Modifier.padding(bottom = 8.dp).fillMaxWidth().astravaPanel()
            .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text("SESSION OPEN", color = Astrava.Success, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            Text(project?.optString("name") ?: "Active project", color = Astrava.White,
                style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        SecondaryButton("CLOSE", onClose, icon = AstravaIcons.Close)
    }
}

/** The open session, or how to open one. */
@Composable
private fun Session(project: JSONObject?, activeProjectId: String?, projectCount: Int, onClose: () -> Unit) {
    val open = activeProjectId != null
    SectionHeading("Session")
    StatusChip(if (open) "Open" else "None open", if (open) Tone.SUCCESS else Tone.NEUTRAL)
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
            Column {
                DataRow("Created", dateOf(it, "created_at_unix"))
                DataRow("Updated", dateOf(it, "updated_at_unix"), divider = false)
            }
        }
    } else {
        Text(
            "One project can be open at a time.",
            color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall
        )
        Column {
            DataRow("Saved projects", projectCount.toString())
            DataRow("Stored", "On this device", divider = false)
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
    modifier: Modifier,
    active: Boolean,
    canOpen: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val name = project.optString("name", "Unnamed project")
    Row(
        modifier.fillMaxWidth().heightIn(min = 72.dp).padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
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
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = Astrava.White, style = MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            val description = project.optString("description")
            if (description.isNotBlank()) {
                Text(description, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(
                if (active) {
                    "Session open"
                } else if (project.optLong("last_opened_at_unix", 0L) > 0L) {
                    "Opened ${dateOf(project, "last_opened_at_unix")}"
                } else {
                    "Created ${dateOf(project, "created_at_unix")}"
                },
                color = if (active) Astrava.Success else Astrava.Silver,
                style = MaterialTheme.typography.bodySmall, maxLines = 1
            )
        }
        Spacer(Modifier.width(8.dp))
        if (canOpen) {
            SecondaryButton("OPEN", onOpen)
            Spacer(Modifier.width(4.dp))
        }
        IconAction(AstravaIcons.Edit, "Rename", onRename)
        IconAction(AstravaIcons.Trash, "Delete", onDelete, enabled = !active, tint = Astrava.Danger)
    }
}
