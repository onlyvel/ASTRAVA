package dev.astrava.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

private val ProjectWhite = Color(0xFFF8F9FF)
private val ProjectSilver = Color(0xFFC1D3DB)
private val ProjectMuted = Color(0xFF8796A8)
private val ProjectPanel = Color(0xFF141F31)
private val ProjectRaised = Color(0xFF1A2940)
private val ProjectLine = Color(0xFF29394E)
private val ProjectNavy = Color(0xFF0B1221)

@Composable
internal fun ProjectManagerScreen(
    projects: List<JSONObject>,
    activeProjectId: String?,
    status: String,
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

    Column(
        Modifier.fillMaxSize().background(ProjectPanel, RoundedCornerShape(15.dp))
            .border(1.dp, ProjectLine, RoundedCornerShape(15.dp)).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Project Workspace", color = ProjectWhite, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text("Create and manage local ASTRAVA project records.", color = ProjectMuted, fontSize = 10.sp)
            }
            OutlinedButton(onClick = onRefresh) { Text("REFRESH", fontSize = 9.sp) }
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { showCreate = true },
                colors = ButtonDefaults.buttonColors(containerColor = ProjectSilver, contentColor = ProjectNavy)
            ) { Text("+ NEW PROJECT", fontSize = 9.sp, fontWeight = FontWeight.Bold) }
        }

        Text(status, color = ProjectMuted, fontSize = 9.sp)

        if (activeProjectId != null) {
            Row(
                Modifier.fillMaxWidth().background(ProjectRaised, RoundedCornerShape(10.dp)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("ACTIVE PROJECT", color = ProjectSilver, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                    Text(projects.firstOrNull { it.optString("id") == activeProjectId }?.optString("name") ?: "Active project",
                        color = ProjectWhite, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(onClick = onClose) { Text("CLOSE SESSION", fontSize = 8.sp) }
            }
        }

        if (projects.isEmpty()) {
            Box(
                Modifier.fillMaxWidth().weight(1f).background(ProjectRaised, RoundedCornerShape(12.dp)).padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("No projects yet", color = ProjectWhite, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("Create a project to start organizing your ASTRAVA workspace.", color = ProjectMuted, fontSize = 10.sp)
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(projects, key = { it.optString("id") }) { project ->
                    val id = project.optString("id")
                    val active = id == activeProjectId
                    Row(
                        Modifier.fillMaxWidth().background(ProjectRaised, RoundedCornerShape(10.dp))
                            .border(if (active) 1.dp else 0.dp, if (active) ProjectSilver else Color.Transparent, RoundedCornerShape(10.dp))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(project.optString("name", "Unnamed project"), color = ProjectWhite, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(project.optString("description").ifBlank { "No description" }, color = ProjectMuted, fontSize = 9.sp, maxLines = 1)
                            Text(if (active) "SESSION OPEN" else "LOCAL PROJECT", color = ProjectSilver, fontSize = 7.sp, fontWeight = FontWeight.Bold)
                        }
                        if (!active && activeProjectId == null) {
                            OutlinedButton(onClick = { onOpen(id) }) { Text("OPEN", fontSize = 8.sp) }
                        }
                        Spacer(Modifier.width(5.dp))
                        TextButton(onClick = { pendingRename = JSONObject(project.toString()) }) {
                            Text("RENAME", color = ProjectSilver, fontSize = 8.sp)
                        }
                        TextButton(enabled = !active, onClick = { pendingDelete = JSONObject(project.toString()) }) {
                            Text("DELETE", color = if (active) ProjectMuted.copy(alpha = 0.45f) else ProjectMuted, fontSize = 8.sp)
                        }
                    }
                }
            }
        }
        Text("Project metadata is stored by ASTRAVA. Minecraft-owned files are not modified.", color = ProjectMuted, fontSize = 8.sp)
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        var description by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text("Create project") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Project name") }, singleLine = true)
                    OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description") }, minLines = 2)
                }
            },
            confirmButton = {
                TextButton(enabled = name.trim().isNotEmpty(), onClick = {
                    onCreate(name.trim(), description.trim())
                    showCreate = false
                }) { Text("CREATE") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("CANCEL") } }
        )
    }

    pendingRename?.let { project ->
        var name by remember(project.optString("id")) { mutableStateOf(project.optString("name")) }
        AlertDialog(
            onDismissRequest = { pendingRename = null },
            title = { Text("Rename project") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Project name") }, singleLine = true)
            },
            confirmButton = {
                TextButton(enabled = name.trim().isNotEmpty(), onClick = {
                    onRename(project.optString("id"), name.trim())
                    pendingRename = null
                }) { Text("SAVE") }
            },
            dismissButton = { TextButton(onClick = { pendingRename = null }) { Text("CANCEL") } }
        )
    }

    pendingDelete?.let { project ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete project?") },
            text = { Text("Delete “${project.optString("name")}” from the ASTRAVA project library? This cannot be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(project.optString("id"))
                    pendingDelete = null
                }) { Text("DELETE") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("CANCEL") } }
        )
    }
}
