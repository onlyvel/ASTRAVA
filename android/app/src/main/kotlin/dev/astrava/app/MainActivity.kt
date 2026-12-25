package dev.astrava.app

import android.os.Bundle
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import dev.astrava.platform.MinecraftLaunchManager
import kotlinx.coroutines.launch
import org.json.JSONObject

private val Midnight = Color(0xFF0B1221)
private val DeepNavy = Color(0xFF0F172A)
private val Panel = Color(0xFF141F31)
private val PanelRaised = Color(0xFF1A2940)
private val Silver = Color(0xFFC1D3DB)
private val Muted = Color(0xFF8796A8)
private val White = Color(0xFFF8F9FF)
private val Line = Color(0xFF29394E)
private val Success = Color(0xFF9BC7B1)

private val AstravaColors = darkColorScheme(
    primary = Silver,
    onPrimary = Midnight,
    background = Midnight,
    onBackground = White,
    surface = Panel,
    onSurface = White,
    secondary = Muted
)

private enum class AstravaSection(val title: String, val symbol: String) {
    HOME("Home", "⌂"),
    LAUNCHER("Launcher", "▣"),
    RESOURCES("Resource Manager", "▤"),
    MODS("Mod Manager", "◇"),
    PERFORMANCE("Performance Center", "⌁"),
    OVERLAY("Overlay", "▱"),
    MCP("MCP Connectors", "⌘"),
    SOCIAL("Social", "◎"),
    SETTINGS("Settings", "⚙"),
    ABOUT("About ASTRAVA", "ⓘ")
}

class MainActivity : ComponentActivity() {
    private var coreStatus by mutableStateOf("Connecting to System Core…")
    private var projectCount by mutableStateOf<Int?>(null)
    private var minecraftInstalled by mutableStateOf(false)
    private var launchStatus by mutableStateOf("Minecraft status is being checked.")
    private var resourceCount by mutableStateOf<Int?>(null)
    private var resourceItems by mutableStateOf<List<JSONObject>>(emptyList())
    private var resourceImportStatus by mutableStateOf("Select a .mcpack file to import.")
    private var projectItems by mutableStateOf<List<JSONObject>>(emptyList())
    private var activeProjectId by mutableStateOf<String?>(null)
    private var projectStatus by mutableStateOf("Loading project library…")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(11, 18, 33)
        window.navigationBarColor = android.graphics.Color.rgb(11, 18, 33)
        minecraftInstalled = (application as AstravaApplication).runtime.isMinecraftInstalled()

        setContent {
            val runtime = (application as AstravaApplication).runtime
            val resourcePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) lifecycleScope.launch {
                    resourceImportStatus = "Importing selected pack…"
                    try {
                        runtime.importResource(uri)
                        refreshResourceLibrary()
                        resourceImportStatus = "Resource imported successfully."
                    } catch (error: Exception) {
                        resourceImportStatus = error.message ?: "Resource import failed."
                    }
                }
            }
            MaterialTheme(colorScheme = AstravaColors) {
                Surface(Modifier.fillMaxSize(), color = Midnight) {
                    AstravaShell(
                        coreStatus = coreStatus,
                        projectCount = projectCount,
                        minecraftInstalled = minecraftInstalled,
                        launchStatus = launchStatus,
                        resourceCount = resourceCount,
                        resourceItems = resourceItems,
                        projectItems = projectItems,
                        activeProjectId = activeProjectId,
                        projectStatus = projectStatus,
                        onCreateProject = { name, description -> lifecycleScope.launch { createProject(name, description) } },
                        onOpenProject = { id -> lifecycleScope.launch { openProject(id) } },
                        onCloseProject = { lifecycleScope.launch { closeProject() } },
                        onDeleteProject = { id -> lifecycleScope.launch { deleteProject(id) } },
                        onRenameProject = { id, name -> lifecycleScope.launch { renameProject(id, name) } },
                        onRefreshProjects = { lifecycleScope.launch { refreshProjectLibrary() } },
                        resourceImportStatus = resourceImportStatus,
                        onImportResource = { resourcePicker.launch(arrayOf("*/*")) },
                        onRefreshResources = { lifecycleScope.launch { refreshResourceLibrary() } },
                        onLaunch = { launchMinecraft() }
                    )
                }
            }
        }

        lifecycleScope.launch {
            val runtime = (application as AstravaApplication).runtime
            try {
                val response = runtime.initialize()
                val data = response.optJSONObject("data")
                val version = data?.optString("core_version")?.takeIf { !it.isNullOrBlank() }
                coreStatus = if (version != null) "Ready · Core v$version" else "System Core ready"

                refreshProjectLibrary()
                refreshResourceLibrary()
            } catch (error: Exception) {
                coreStatus = "System Core unavailable · ${error.message ?: "initialization failed"}"
            } catch (_: LinkageError) {
                coreStatus = "Native Core unavailable"
            }
        }
    }

    private fun responseData(response: JSONObject): JSONObject {
        check(response.optString("status") == "ok") {
            response.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: "System Core request failed"
        }
        return response.optJSONObject("data") ?: JSONObject()
    }

    private suspend fun refreshProjectLibrary() {
        try {
            val runtime = (application as AstravaApplication).runtime
            val data = responseData(runtime.dispatch("project.list", JSONObject()))
            val array = data.optJSONArray("projects")
            val items = ArrayList<JSONObject>()
            if (array != null) for (index in 0 until array.length()) {
                array.optJSONObject(index)?.let { items.add(JSONObject(it.toString())) }
            }
            val activeData = responseData(runtime.dispatch("project.active", JSONObject()))
            val session = activeData.optJSONObject("session")
            activeProjectId = session?.optJSONObject("project")?.optString("id")?.takeIf { it.isNotBlank() }
            projectItems = items
            projectCount = items.size
            projectStatus = if (items.isEmpty()) "Your project library is empty." else "${items.size} project(s) in your library."
        } catch (error: Exception) {
            projectStatus = error.message ?: "Unable to load project library."
            projectCount = null
        }
    }

    private suspend fun createProject(name: String, description: String) {
        try {
            val payload = JSONObject().put("name", name).put("description", description)
            responseData((application as AstravaApplication).runtime.dispatch("project.create", payload))
            projectStatus = "Project created."
            refreshProjectLibrary()
        } catch (error: Exception) {
            projectStatus = error.message ?: "Project creation failed."
        }
    }

    private suspend fun openProject(id: String) {
        try {
            responseData((application as AstravaApplication).runtime.dispatch("project.open", JSONObject().put("id", id)))
            projectStatus = "Project session opened."
            refreshProjectLibrary()
        } catch (error: Exception) {
            projectStatus = error.message ?: "Unable to open project."
        }
    }

    private suspend fun closeProject() {
        try {
            responseData((application as AstravaApplication).runtime.dispatch("project.close", JSONObject()))
            projectStatus = "Project session closed."
            refreshProjectLibrary()
        } catch (error: Exception) {
            projectStatus = error.message ?: "Unable to close project session."
        }
    }

    private suspend fun deleteProject(id: String) {
        try {
            responseData((application as AstravaApplication).runtime.dispatch("project.delete", JSONObject().put("id", id)))
            projectStatus = "Project deleted."
            refreshProjectLibrary()
        } catch (error: Exception) {
            projectStatus = error.message ?: "Unable to delete project."
        }
    }

    private suspend fun renameProject(id: String, name: String) {
        try {
            responseData((application as AstravaApplication).runtime.dispatch(
                "project.rename", JSONObject().put("id", id).put("name", name)
            ))
            projectStatus = "Project renamed."
            refreshProjectLibrary()
        } catch (error: Exception) {
            projectStatus = error.message ?: "Unable to rename project."
        }
    }

    private suspend fun refreshResourceLibrary() {
        try {
            val response = (application as AstravaApplication).runtime.dispatch("resource.list", JSONObject())
            val data = responseData(response)
            val array = data.optJSONArray("resources")
            val items = ArrayList<JSONObject>()
            if (array != null) for (index in 0 until array.length()) array.optJSONObject(index)?.let { items.add(JSONObject(it.toString())) }
            resourceItems = items
            resourceCount = items.size
        } catch (_: Exception) {
            resourceItems = emptyList()
            resourceCount = null
        }
    }

    private fun launchMinecraft() {
        lifecycleScope.launch {
            launchStatus = "Sending launch request…"
            try {
                when (val result = (application as AstravaApplication).runtime.launchMinecraft()) {
                    MinecraftLaunchManager.LaunchResult.Launched ->
                        launchStatus = "Android accepted the launch request."
                    MinecraftLaunchManager.LaunchResult.NotInstalled ->
                        launchStatus = "Minecraft Bedrock is not installed."
                    MinecraftLaunchManager.LaunchResult.NoLaunchActivity ->
                        launchStatus = "Minecraft has no launch activity."
                    is MinecraftLaunchManager.LaunchResult.Failed ->
                        launchStatus = "Launch failed: ${result.reason}"
                }
            } catch (error: Exception) {
                launchStatus = "Launch unavailable: ${error.message ?: "unknown error"}"
            }
        }
    }
}

@Composable
private fun AstravaShell(
    coreStatus: String,
    projectCount: Int?,
    minecraftInstalled: Boolean,
    launchStatus: String,
    resourceCount: Int?,
    resourceItems: List<JSONObject>,
    projectItems: List<JSONObject>,
    activeProjectId: String?,
    projectStatus: String,
    onCreateProject: (String, String) -> Unit,
    onOpenProject: (String) -> Unit,
    onCloseProject: () -> Unit,
    onDeleteProject: (String) -> Unit,
    onRenameProject: (String, String) -> Unit,
    onRefreshProjects: () -> Unit,
    resourceImportStatus: String,
    onImportResource: () -> Unit,
    onRefreshResources: () -> Unit,
    onLaunch: () -> Unit
) {
    var selected by remember { mutableStateOf(AstravaSection.HOME) }
    Row(
        Modifier.fillMaxSize().background(
            Brush.linearGradient(listOf(Midnight, DeepNavy, Color(0xFF101B2C)))
        ).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Sidebar(selected = selected, onSelect = { selected = it })

        Column(
            Modifier.weight(1f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TopBar(selected.title, coreStatus)
            when (selected) {
                AstravaSection.HOME -> HomeDashboard(
                    coreStatus, projectCount, minecraftInstalled, launchStatus, resourceCount, onLaunch,
                    onNavigate = { selected = it }
                )
                AstravaSection.LAUNCHER -> ProjectManagerScreen(
                    projects = projectItems,
                    activeProjectId = activeProjectId,
                    status = projectStatus,
                    onCreate = onCreateProject,
                    onOpen = onOpenProject,
                    onClose = onCloseProject,
                    onDelete = onDeleteProject,
                    onRename = onRenameProject,
                    onRefresh = onRefreshProjects
                )
                AstravaSection.RESOURCES -> ResourceManagerScreen(
                    resources = resourceItems,
                    importStatus = resourceImportStatus,
                    onImport = onImportResource,
                    onRefresh = onRefreshResources
                )
                AstravaSection.MODS -> PlaceholderScreen("Mod Manager", "Mod management is not implemented yet.", "Planned")
                AstravaSection.PERFORMANCE -> PlaceholderScreen("Performance Center", "Device tuning and performance monitoring are not available yet.", "Planned")
                AstravaSection.OVERLAY -> PlaceholderScreen("In-game Overlay", "Overlay controls are not implemented yet.", "Planned")
                AstravaSection.MCP -> PlaceholderScreen("MCP Connectors", "Connector management will appear here when integration support is ready.", "No connectors configured")
                AstravaSection.SETTINGS -> PlaceholderScreen("Settings", "Application preferences will appear here.", "Settings foundation")
                AstravaSection.ABOUT -> PlaceholderScreen("About ASTRAVA", "An Android-first Minecraft Bedrock launcher.", "Version 0.1.0")
                AstravaSection.SOCIAL -> Unit
            }
        }
    }
}

@Composable
private fun Sidebar(selected: AstravaSection, onSelect: (AstravaSection) -> Unit) {
    Column(
        Modifier.width(188.dp).fillMaxHeight()
            .clip(RoundedCornerShape(17.dp))
            .background(Panel.copy(alpha = 0.98f))
            .border(1.dp, Line, RoundedCornerShape(17.dp))
            .padding(horizontal = 11.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 3.dp)) {
            Image(
                painter = painterResource(id = R.drawable.ic_astrava_launcher),
                contentDescription = "ASTRAVA",
                modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp))
            )
            Spacer(Modifier.width(9.dp))
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text("ASTRAVA", color = White, fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                Text("LAUNCHER", color = Muted, fontSize = 8.sp, letterSpacing = 2.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("WORKSPACE", color = Muted, fontSize = 8.sp, letterSpacing = 1.5.sp,
            modifier = Modifier.padding(start = 8.dp, bottom = 3.dp))
        AstravaSection.values().forEach { section ->
            val enabled = section != AstravaSection.SOCIAL
            val active = selected == section
            Row(
                Modifier.fillMaxWidth().height(34.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (active) PanelRaised else Color.Transparent)
                    .clickable(enabled = enabled) { onSelect(section) }
                    .padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(section.symbol, color = if (active) White else Muted, fontSize = 15.sp)
                Spacer(Modifier.width(9.dp))
                Text(section.title, color = if (active) White else if (enabled) Silver else Muted,
                    fontSize = 10.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                if (!enabled) {
                    Spacer(Modifier.weight(1f))
                    Text("SOON", color = Muted, fontSize = 7.sp)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
        Row(
            Modifier.fillMaxWidth().padding(top = 9.dp, start = 3.dp, end = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_astrava_launcher),
                contentDescription = "ASTRAVA profile",
                modifier = Modifier.size(30.dp).clip(CircleShape)
            )
            Spacer(Modifier.width(8.dp))
            Column {
                Text("Local profile", color = White, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                Text("ASTRAVA · v0.1.0", color = Muted, fontSize = 8.sp)
            }
        }
    }
}

@Composable
private fun TopBar(title: String, coreStatus: String) {
    Row(
        Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(13.dp))
            .background(Panel).border(1.dp, Line, RoundedCornerShape(13.dp))
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(title, color = White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text("ASTRAVA BEDROCK WORKSPACE", color = Muted, fontSize = 7.sp, letterSpacing = 1.25.sp)
        }
        Spacer(Modifier.weight(1f))
        Box(Modifier.size(7.dp).clip(CircleShape).background(if (coreStatus.startsWith("Ready") || coreStatus.startsWith("System Core ready")) Success else Muted))
        Spacer(Modifier.width(7.dp))
        Text(coreStatus, color = Silver, fontSize = 9.sp, maxLines = 1)
    }
}

@Composable
private fun HomeDashboard(
    coreStatus: String,
    projectCount: Int?,
    minecraftInstalled: Boolean,
    launchStatus: String,
    resourceCount: Int?,
    onLaunch: () -> Unit,
    onNavigate: (AstravaSection) -> Unit
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.weight(0.78f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(15.dp))
                    .background(Panel).border(1.dp, Line, RoundedCornerShape(15.dp)).padding(horizontal = 17.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_astrava_launcher),
                        contentDescription = "ASTRAVA emblem",
                        modifier = Modifier.size(43.dp).clip(RoundedCornerShape(9.dp))
                    )
                    Spacer(Modifier.width(11.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("ASTRAVA BEDROCK CLIENT", color = White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("Minecraft Bedrock · Android launcher", color = Muted, fontSize = 9.sp)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (minecraftInstalled) "Installed on this device" else "Minecraft not detected",
                        color = if (minecraftInstalled) Success else Muted, fontSize = 9.sp)
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = onLaunch,
                        colors = ButtonDefaults.buttonColors(containerColor = Silver, contentColor = Midnight),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 17.dp, vertical = 8.dp)
                    ) {
                        Text("▶  LAUNCH MINECRAFT", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        ScenicBanner(Modifier.weight(1.15f).fillMaxWidth())

        Row(
            Modifier.weight(1.02f).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            DashboardCard("MINECRAFT STATUS", Modifier.weight(1f)) {
                DataLine("Game package", if (minecraftInstalled) "Detected" else "Not found")
                DataLine("Launch state", launchStatus, compact = true)
                DataLine("Game version", "Not available")
                DataLine("Active packs", "Not reported")
            }
            DashboardCard("QUICK ACTIONS", Modifier.weight(1.08f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ActionTile("Launcher", "Projects", Modifier.weight(1f)) { onNavigate(AstravaSection.LAUNCHER) }
                    ActionTile("Resources", "Pack library", Modifier.weight(1f)) { onNavigate(AstravaSection.RESOURCES) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ActionTile("Performance", "Device tools", Modifier.weight(1f)) { onNavigate(AstravaSection.PERFORMANCE) }
                    ActionTile("Settings", "Preferences", Modifier.weight(1f)) { onNavigate(AstravaSection.SETTINGS) }
                }
            }
            DashboardCard("SYSTEM INFORMATION", Modifier.weight(1f)) {
                DataLine("Device", Build.MODEL.ifBlank { "Android device" })
                DataLine("Android", Build.VERSION.RELEASE ?: "Unknown")
                DataLine("System Core", coreStatus, compact = true)
                DataLine("Projects", projectCount?.toString() ?: "Unavailable")
                DataLine("Resources", resourceCount?.toString() ?: "Unavailable")
            }
            DashboardCard("WIDGET CUSTOMIZATION", Modifier.weight(0.92f)) {
                Text("Dashboard panels", color = White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                Text("Status, actions and device information are shown in this workspace.", color = Muted, fontSize = 9.sp, lineHeight = 13.sp)
                Spacer(Modifier.height(5.dp))
                Text("CUSTOM LAYOUTS · PLANNED", color = Silver, fontSize = 8.sp, letterSpacing = 0.8.sp)
            }
        }
    }
}

@Composable
private fun ScenicBanner(modifier: Modifier = Modifier) {
    Box(
        modifier.clip(RoundedCornerShape(15.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF263D50), Color(0xFF172D3B), Color(0xFF101C2B))))
            .border(1.dp, Line, RoundedCornerShape(15.dp))
    ) {
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f).fillMaxHeight().background(
                Brush.verticalGradient(listOf(Color.Transparent, Color(0x553C594D), Color(0xAA101D24)))
            ))
            Box(Modifier.weight(1f).fillMaxHeight().background(
                Brush.verticalGradient(listOf(Color.Transparent, Color(0x44465B50), Color(0xAA101D24)))
            ))
            Box(Modifier.weight(1f).fillMaxHeight().background(
                Brush.verticalGradient(listOf(Color.Transparent, Color(0x55465D51), Color(0xAA101D24)))
            ))
        }
        Column(
            Modifier.align(Alignment.Center).padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text("ASTRAVA CLIENT", color = White, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Text("ENHANCED  ·  PERFORMANCE-FOCUSED WORKSPACE", color = Silver, fontSize = 8.sp, letterSpacing = 1.2.sp)
        }
        Text("LANDSCAPE BEDROCK EXPERIENCE", color = Silver.copy(alpha = 0.75f), fontSize = 7.sp,
            modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp), letterSpacing = 1.sp)
    }
}

@Composable
private fun DashboardCard(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxHeight().clip(RoundedCornerShape(13.dp))
            .background(Panel).border(1.dp, Line, RoundedCornerShape(13.dp))
            .padding(horizontal = 11.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Text(title, color = Silver, fontSize = 8.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.9.sp)
        content()
    }
}

@Composable
private fun DataLine(label: String, value: String, compact: Boolean = false) {
    Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(label, color = Muted, fontSize = if (compact) 7.sp else 8.sp)
        Text(value, color = White, fontSize = if (compact) 8.sp else 9.sp,
            fontWeight = FontWeight.Medium, maxLines = 2, lineHeight = 11.sp)
    }
}

@Composable
private fun ActionTile(title: String, subtitle: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(8.dp)).background(PanelRaised)
            .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(title, color = White, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
        Text(subtitle, color = Muted, fontSize = 7.sp)
    }
}

@Composable
private fun PlaceholderScreen(title: String, description: String, status: String) {
    Column(
        Modifier.fillMaxSize().clip(RoundedCornerShape(15.dp))
            .background(Panel).border(1.dp, Line, RoundedCornerShape(15.dp)).padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, color = White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(description, color = Silver, fontSize = 13.sp)
        Spacer(Modifier.height(18.dp))
        Text(status.uppercase(), color = Muted, fontSize = 9.sp, letterSpacing = 1.3.sp)
    }
}
