package dev.astrava.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONObject

@Composable
internal fun ProjectManagerScreen(
    projects: List<JSONObject>,
    activeProjectId: String?,
    loadState: LoadState,
    notice: Notice?,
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

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "header") {
            ScreenHeader("Project Workspace", "Local ASTRAVA project records. Minecraft files are not modified.") {
                SecondaryButton("REFRESH", onRefresh, icon = AstravaIcons.Refresh, busy = loading)
                PrimaryButton("NEW PROJECT", { showCreate = true }, icon = AstravaIcons.Add)
            }
        }
        if (notice != null) {
            item(key = "notice") { NoticeBanner(notice) }
        }
        if (loadState is LoadState.Failed && projects.isNotEmpty()) {
            item(key = "stale") { NoticeBanner(Notice(loadState.message, Tone.ERROR)) }
        }
        if (activeProjectId != null) {
            item(key = "active") {
                val name = projects.firstOrNull { it.optString("id") == activeProjectId }?.optString("name")
                Row(
                    Modifier.fillMaxWidth().clip(Astrava.ItemShape).background(Astrava.Selected)
                        .border(1.dp, Astrava.LineBright, Astrava.ItemShape).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("ACTIVE PROJECT", color = Astrava.Success, style = MaterialTheme.typography.labelSmall)
                        Text(
                            name ?: "Active project",
                            color = Astrava.White,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    SecondaryButton("CLOSE SESSION", onClose)
                }
            }
        }

        if (projects.isEmpty()) {
            item(key = "state") {
                val area = Modifier.fillMaxWidth().heightIn(min = 200.dp)
                when (loadState) {
                    LoadState.Loading -> StateView(
                        "Loading projects", "Reading your project library.",
                        modifier = area, tone = Tone.PROGRESS
                    )
                    is LoadState.Failed -> StateView(
                        "Projects unavailable", loadState.message,
                        modifier = area, icon = AstravaIcons.Alert, tone = Tone.ERROR,
                        action = { SecondaryButton("TRY AGAIN", onRefresh, icon = AstravaIcons.Refresh) }
                    )
                    LoadState.Ready -> StateView(
                        "No projects yet", "Create a project to start organizing your ASTRAVA workspace.",
                        modifier = area, icon = AstravaIcons.Projects,
                        action = { PrimaryButton("NEW PROJECT", { showCreate = true }, icon = AstravaIcons.Add) }
                    )
                }
            }
        } else {
            items(projects, key = { it.optString("id") }) { project ->
                val id = project.optString("id")
                val active = id == activeProjectId
                ProjectRow(
                    project = project,
                    active = active,
                    canOpen = !active && activeProjectId == null,
                    onOpen = { onOpen(id) },
                    onRename = { pendingRename = JSONObject(project.toString()) },
                    onDelete = { pendingDelete = JSONObject(project.toString()) }
                )
            }
        }
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        var description by remember { mutableStateOf("") }
        AstravaDialog(
            title = "Create project",
            confirmLabel = "CREATE",
            confirmEnabled = name.trim().isNotEmpty(),
            onConfirm = {
                onCreate(name.trim(), description.trim())
                showCreate = false
            },
            onDismiss = { showCreate = false }
        ) {
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text("Project name") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = description, onValueChange = { description = it },
                label = { Text("Description") }, minLines = 2, modifier = Modifier.fillMaxWidth()
            )
        }
    }

    pendingRename?.let { project ->
        var name by remember(project.optString("id")) { mutableStateOf(project.optString("name")) }
        AstravaDialog(
            title = "Rename project",
            confirmLabel = "SAVE",
            confirmEnabled = name.trim().isNotEmpty(),
            onConfirm = {
                onRename(project.optString("id"), name.trim())
                pendingRename = null
            },
            onDismiss = { pendingRename = null }
        ) {
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text("Project name") }, singleLine = true, modifier = Modifier.fillMaxWidth()
            )
        }
    }

    pendingDelete?.let { project ->
        AstravaDialog(
            title = "Delete project?",
            confirmLabel = "DELETE",
            destructive = true,
            onConfirm = {
                onDelete(project.optString("id"))
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null }
        ) {
            Text("Delete “${project.optString("name")}” from the ASTRAVA project library? This cannot be undone.")
        }
    }
}

@Composable
private fun ProjectRow(
    project: JSONObject,
    active: Boolean,
    canOpen: Boolean,
    onOpen: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().clip(Astrava.ItemShape).background(Astrava.Panel)
            .border(1.dp, if (active) Astrava.LineBright else Astrava.Line, Astrava.ItemShape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                project.optString("name", "Unnamed project"),
                color = Astrava.White, style = MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                project.optString("description").ifBlank { "No description" },
                color = Astrava.Muted, style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                if (active) "SESSION OPEN" else "LOCAL PROJECT",
                color = if (active) Astrava.Success else Astrava.Silver,
                style = MaterialTheme.typography.labelSmall
            )
        }
        Spacer(Modifier.width(8.dp))
        if (canOpen) {
            SecondaryButton("OPEN", onOpen)
        }
        RowAction("RENAME", Astrava.Silver, true, onRename)
        RowAction("DELETE", Astrava.Danger, !active, onDelete)
    }
}

@Composable
private fun RowAction(label: String, color: Color, enabled: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.heightIn(min = Astrava.TouchTarget),
        shape = Astrava.ControlShape,
        colors = ButtonDefaults.textButtonColors(
            contentColor = color,
            disabledContentColor = Astrava.Muted.copy(alpha = 0.45f)
        )
    ) { Text(label, style = MaterialTheme.typography.labelLarge) }
}
