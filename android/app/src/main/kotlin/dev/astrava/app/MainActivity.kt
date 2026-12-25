package dev.astrava.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import dev.astrava.platform.MinecraftLaunchManager
import kotlinx.coroutines.launch
import org.json.JSONArray

private val Midnight = Color(0xFF0B1221)
private val Panel = Color(0xFF111C2E)
private val PanelRaised = Color(0xFF172438)
private val Silver = Color(0xFFC1D3DB)
private val Muted = Color(0xFF8796A8)
private val White = Color(0xFFF8F9FF)
private val Line = Color(0xFF26364B)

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(11, 18, 33)
        window.navigationBarColor = android.graphics.Color.rgb(11, 18, 33)
        minecraftInstalled = (application as AstravaApplication).runtime.isMinecraftInstalled()

        setContent {
            MaterialTheme(colorScheme = AstravaColors) {
                Surface(modifier = Modifier.fillMaxSize(), color = Midnight) {
                    AstravaShell(
                        coreStatus = coreStatus,
                        projectCount = projectCount,
                        minecraftInstalled = minecraftInstalled,
                        launchStatus = launchStatus,
                        resourceCount = resourceCount,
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
                coreStatus = if (version != null) "System Core ready · v$version" else "System Core ready"
                try {
                    val projects = runtime.dispatch("project.list")
                        .optJSONObject("data")?.optJSONArray("projects")
                    projectCount = projects?.length() ?: 0
                } catch (_: Exception) {
                    projectCount = null
                }
                try {
                    val resources = runtime.dispatch("resource.list")
                        .optJSONObject("data")?.optJSONArray("resources")
                    resourceCount = resources?.length() ?: 0
                } catch (_: Exception) {
                    resourceCount = null
                }
            } catch (error: Exception) {
                coreStatus = "System Core unavailable · ${error.message ?: "initialization failed"}"
            } catch (error: LinkageError) {
                coreStatus = "Native Core unavailable"
            }
        }
    }

    private fun launchMinecraft() {
        lifecycleScope.launch {
            launchStatus = "Sending launch request…"
            try {
                when (val result = (application as AstravaApplication).runtime.launchMinecraft()) {
                    MinecraftLaunchManager.LaunchResult.Launched ->
                        launchStatus = "Android accepted the Minecraft launch request."
                    MinecraftLaunchManager.LaunchResult.NotInstalled ->
                        launchStatus = "Minecraft Bedrock is not installed."
                    MinecraftLaunchManager.LaunchResult.NoLaunchActivity ->
                        launchStatus = "Minecraft is installed but has no launch activity."
                    is MinecraftLaunchManager.LaunchResult.Failed ->
                        launchStatus = "Launch failed: ${result.reason}"
                }
            } catch (error: Exception) {
                launchStatus = "Launch unavailable: ${error.message ?: "unknown error"}"
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun AstravaShell(
    coreStatus: String,
    projectCount: Int?,
    minecraftInstalled: Boolean,
    launchStatus: String,
    resourceCount: Int?,
    onLaunch: () -> Unit
) {
    var selected by remember { mutableStateOf(AstravaSection.HOME) }
    Row(
        modifier = Modifier.fillMaxSize().background(Midnight).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(
            modifier = Modifier.width(188.dp).fillMaxHeight()
                .background(Panel, RoundedCornerShape(18.dp))
                .border(1.dp, Line, RoundedCornerShape(18.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.width(34.dp).height(34.dp)
                        .background(PanelRaised, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("A", color = Silver, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(9.dp))
                Column {
                    Text("ASTRAVA", color = White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("LAUNCHER", color = Muted, fontSize = 9.sp, letterSpacing = 2.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("WORKSPACE", color = Muted, fontSize = 9.sp, letterSpacing = 1.5.sp,
                modifier = Modifier.padding(start = 8.dp, bottom = 4.dp))
            AstravaSection.values().forEach { section ->
                val enabled = section != AstravaSection.SOCIAL
                val active = selected == section
                Row(
                    modifier = Modifier.fillMaxWidth().height(34.dp)
                        .background(if (active) PanelRaised else Color.Transparent, RoundedCornerShape(9.dp))
                        .clickable(enabled = enabled) { selected = section }
                        .padding(horizontal = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(section.symbol, color = if (active) Silver else Muted, fontSize = 15.sp)
                    Spacer(Modifier.width(9.dp))
                    Text(section.title, color = if (active) White else if (enabled) Silver else Muted,
                        fontSize = 11.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
                    if (!enabled) {
                        Spacer(Modifier.weight(1f))
                        Text("SOON", color = Muted, fontSize = 7.sp)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
            Text("ASTRAVA · v0.1.0", color = Muted, fontSize = 9.sp,
                modifier = Modifier.padding(top = 8.dp, start = 4.dp))
        }

        Column(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().height(48.dp)
                    .background(Panel, RoundedCornerShape(14.dp))
                    .border(1.dp, Line, RoundedCornerShape(14.dp)).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(selected.title, color = White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text("ANDROID LAUNCHER", color = Muted, fontSize = 9.sp, letterSpacing = 1.2.sp)
            }
            when (selected) {
                AstravaSection.HOME -> HomeDashboard(
                    coreStatus, projectCount, minecraftInstalled, launchStatus, resourceCount, onLaunch
                )
                AstravaSection.LAUNCHER -> PlaceholderScreen(
                    "Project workspace",
                    "Create and manage ASTRAVA projects.",
                    projectCount?.let { "$it projects in your library" } ?: "Project data unavailable"
                )
                AstravaSection.RESOURCES -> PlaceholderScreen(
                    "Resource library",
                    "Manage resource packs imported into ASTRAVA.",
                    resourceCount?.let { "$it resources registered" } ?: "Resource data unavailable"
                )
                AstravaSection.MODS -> PlaceholderScreen("Mod Manager", "Mod management is not implemented yet.", "Planned")
                AstravaSection.PERFORMANCE -> PlaceholderScreen("Performance Center", "Device tuning and performance monitoring are not available yet.", "Planned")
                AstravaSection.OVERLAY -> PlaceholderScreen("In-game Overlay", "Overlay controls are not implemented yet.", "Planned")
                AstravaSection.MCP -> PlaceholderScreen("MCP Connectors", "Connect external MCP services when connector support is available.", "No connectors configured")
                AstravaSection.SETTINGS -> PlaceholderScreen("Settings", "Application preferences will appear here.", "Settings panel foundation")
                AstravaSection.ABOUT -> PlaceholderScreen("About ASTRAVA", "An Android-first Minecraft Bedrock launcher.", "Version 0.1.0")
                AstravaSection.SOCIAL -> Unit
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun HomeDashboard(
    coreStatus: String,
    projectCount: Int?,
    minecraftInstalled: Boolean,
    launchStatus: String,
    resourceCount: Int?,
    onLaunch: () -> Unit
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.weight(1.1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                modifier = Modifier.weight(1.8f).fillMaxHeight()
                    .background(Panel, RoundedCornerShape(18.dp))
                    .border(1.dp, Line, RoundedCornerShape(18.dp)).padding(20.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text("MINECRAFT BEDROCK", color = Muted, fontSize = 10.sp, letterSpacing = 1.5.sp)
                    Text("Your world.\nYour workspace.", color = White, fontSize = 27.sp,
                        lineHeight = 32.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (minecraftInstalled) "Minecraft Bedrock detected on this device."
                        else "Minecraft Bedrock was not detected.", color = Silver, fontSize = 12.sp)
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onLaunch,
                        colors = ButtonDefaults.buttonColors(containerColor = Silver, contentColor = Midnight),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Launch Minecraft", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    Text(launchStatus, color = Muted, fontSize = 10.sp)
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StatusCard("SYSTEM CORE", coreStatus, Modifier.weight(1f))
                StatusCard("MINECRAFT", if (minecraftInstalled) "Installed" else "Not installed", Modifier.weight(1f))
                StatusCard("RESOURCE LIBRARY", resourceCount?.let { "$it registered packs" } ?: "Unavailable", Modifier.weight(1f))
            }
        }
        Row(Modifier.weight(0.85f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                Modifier.weight(1f).fillMaxHeight().background(Panel, RoundedCornerShape(18.dp))
                    .border(1.dp, Line, RoundedCornerShape(18.dp)).padding(16.dp)
            ) {
                Text("QUICK ACCESS", color = Muted, fontSize = 10.sp, letterSpacing = 1.4.sp)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    QuickTile("Launcher", "Projects", Modifier.weight(1f))
                    QuickTile("Resources", "Pack library", Modifier.weight(1f))
                    QuickTile("Settings", "Preferences", Modifier.weight(1f))
                }
            }
            Column(
                Modifier.weight(1f).fillMaxHeight().background(Panel, RoundedCornerShape(18.dp))
                    .border(1.dp, Line, RoundedCornerShape(18.dp)).padding(16.dp)
            ) {
                Text("RECENT PROJECTS", color = Muted, fontSize = 10.sp, letterSpacing = 1.4.sp)
                Spacer(Modifier.height(12.dp))
                if (projectCount == null) {
                    Text("Project information is currently unavailable.", color = Silver, fontSize = 12.sp)
                } else if (projectCount == 0) {
                    Text("No projects yet", color = White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("Your ASTRAVA projects will appear here when created.", color = Muted, fontSize = 11.sp)
                } else {
                    Text("$projectCount projects in your library", color = White, fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold)
                    Text("Open Launcher to manage your projects.", color = Muted, fontSize = 11.sp)
                }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun StatusCard(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().background(Panel, RoundedCornerShape(16.dp))
            .border(1.dp, Line, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(label, color = Muted, fontSize = 9.sp, letterSpacing = 1.2.sp)
        Spacer(Modifier.height(6.dp))
        Text(value, color = White, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 2)
    }
}

@androidx.compose.runtime.Composable
private fun QuickTile(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(
        modifier.background(PanelRaised, RoundedCornerShape(11.dp)).padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(title, color = White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Text(subtitle, color = Muted, fontSize = 9.sp)
    }
}

@androidx.compose.runtime.Composable
private fun PlaceholderScreen(title: String, description: String, status: String) {
    Column(
        Modifier.fillMaxSize().background(Panel, RoundedCornerShape(18.dp))
            .border(1.dp, Line, RoundedCornerShape(18.dp)).padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(title, color = White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Text(description, color = Silver, fontSize = 13.sp)
        Spacer(Modifier.height(18.dp))
        Text(status.uppercase(), color = Muted, fontSize = 10.sp, letterSpacing = 1.3.sp)
    }
}
