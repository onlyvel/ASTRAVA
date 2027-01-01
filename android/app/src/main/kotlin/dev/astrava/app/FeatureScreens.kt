package dev.astrava.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.astrava.diagnostics.AstraLog
import dev.astrava.platform.ContentLibrary
import dev.astrava.platform.MinecraftIntegration

/** System facts reported by System Core at start-up. */
internal data class CoreInfo(val version: String?, val apiMajor: Int?, val stage: String?)

/** [good]: true is a working capability, false a missing one, null plain information. */
private data class Fact(val label: String, val value: String, val good: Boolean? = null)

private data class FactGroup(val title: String, val facts: List<Fact>)

/**
 * A page that states where something stands: the statement and its actions on
 * the open canvas, the facts in an inspector beside it. Narrow screens and large
 * text put the two in one scrolling column.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusPage(
    icon: ImageVector,
    title: String,
    subtitle: String,
    headline: String,
    explanation: String,
    groups: List<FactGroup>,
    badge: String? = "Not available",
    actions: @Composable () -> Unit
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader(title, subtitle) { if (badge != null) StatusChip(badge, Tone.NEUTRAL) }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val stacked = maxWidth / LocalDensity.current.fontScale < 540.dp
            val statement: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier.padding(top = 4.dp, end = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Icon(icon, contentDescription = null, tint = Astrava.Silver, modifier = Modifier.size(40.dp))
                    Text(headline, modifier = Modifier.semantics { heading() }, color = Astrava.White,
                        style = MaterialTheme.typography.headlineMedium)
                    Text(explanation, modifier = Modifier.widthIn(max = 440.dp), color = Astrava.TextSecondary,
                        style = MaterialTheme.typography.bodyLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) { actions() }
                }
            }
            val ledger: @Composable ColumnScope.() -> Unit = {
                groups.forEach { group ->
                    SectionTitle(group.title)
                    Column {
                        group.facts.forEachIndexed { index, fact ->
                            FactRow(fact, divider = index < group.facts.lastIndex)
                        }
                    }
                }
            }
            if (stacked) {
                Column(
                    Modifier.fillMaxSize().pageScroll(),
                    verticalArrangement = Arrangement.spacedBy(Astrava.Gap)
                ) {
                    statement(Modifier.fillMaxWidth())
                    Column(
                        Modifier.fillMaxWidth().paneSurface().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        content = ledger
                    )
                }
            } else {
                val side = if (maxWidth >= 840.dp) 344.dp else 292.dp
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
                    Column(Modifier.weight(1f).fillMaxHeight().pageScroll()) {
                        statement(Modifier.fillMaxWidth())
                    }
                    Inspector(Modifier.width(side).fillMaxHeight(), content = ledger)
                }
            }
        }
    }
}

/** A fact with a mark for whether it works, so state is not told by color alone. */
@Composable
private fun FactRow(fact: Fact, divider: Boolean) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
            .hairlineBelow(divider).padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(14.dp)) {
            fact.good?.let { good ->
                Icon(
                    if (good) AstravaIcons.Check else AstravaIcons.Unavailable,
                    contentDescription = null,
                    tint = if (good) Astrava.Success else Astrava.TextSecondary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(fact.label, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.width(12.dp))
        Text(
            fact.value,
            modifier = Modifier.weight(1f),
            color = Astrava.White,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.End
        )
    }
}

@Composable
internal fun ModsScreen(behaviorPacks: Int?, onOpenResources: () -> Unit) {
    StatusPage(
        icon = AstravaIcons.Mods,
        title = "Mod Manager",
        subtitle = "Gameplay modifications",
        headline = "No mod support yet",
        explanation = "ASTRA can't load or manage mods. Behaviour packs in .mcpack form can be " +
            "kept in the Content Manager.",
        groups = listOf(
            FactGroup(
                "Current status",
                listOf(
                    Fact("Mod loading", "Not implemented", false),
                    Fact("Installed mods", "None"),
                    Fact("Behaviour packs in library", behaviorPacks?.toString() ?: "Unavailable"),
                    Fact("Game files", "Not modified", true)
                )
            )
        )
    ) {
        SecondaryButton("Open Content Manager", onOpenResources, icon = AstravaIcons.Resources)
    }
}

@Composable
internal fun OverlayScreen(onHome: () -> Unit) {
    StatusPage(
        icon = AstravaIcons.Overlay,
        title = "In-game Overlay",
        subtitle = "Controls shown on top of the game",
        headline = "Nothing is drawn over the game",
        explanation = "The overlay isn't built yet. Minecraft runs exactly as it does without ASTRA.",
        groups = listOf(
            FactGroup(
                "Current status",
                listOf(
                    Fact("Overlay", "Not implemented", false),
                    Fact("Overlay permission", "Not requested"),
                    Fact("In-game controls", "None", false)
                )
            )
        )
    ) {
        SecondaryButton("Go to Home", onHome, icon = AstravaIcons.Home)
    }
}

@Composable
internal fun ConnectorsScreen(onAbout: () -> Unit) {
    StatusPage(
        icon = AstravaIcons.Connectors,
        title = "MCP Connectors",
        subtitle = "Connections between ASTRA and external tools",
        headline = "No connectors",
        explanation = "Connector support isn't implemented, so there is nothing to add or sign in to.",
        groups = listOf(
            FactGroup(
                "Current status",
                listOf(
                    Fact("Connector support", "Not implemented", false),
                    Fact("Configured connectors", "0"),
                    Fact("Unencrypted traffic", "Blocked", true)
                )
            )
        )
    ) {
        SecondaryButton("About this build", onAbout, icon = AstravaIcons.About)
    }
}

/**
 * The game cannot run inside ASTRA. This page says so, shows what Android reports
 * about the installed game, and offers the two things that do work.
 */
@Composable
internal fun GameHostScreen(
    minecraft: MinecraftIntegration.Status,
    onLaunchExternal: () -> Unit
) {
    var showRuntimeReport by rememberSaveable { mutableStateOf(false) }
    val installed = minecraft.state == MinecraftIntegration.State.INSTALLED
    StatusPage(
        icon = AstravaIcons.Cube,
        title = "Game Host",
        subtitle = "Runtime diagnostics",
        headline = "Minecraft runs in its own app",
        explanation = "The installed game offers no verified way to run inside ASTRA's window, " +
            "and loading its libraries into an ordinary app is not a substitute.",
        badge = null,
        groups = listOf(
            FactGroup(
                "Installed game",
                listOf(
                    Fact("Status", minecraft.state.label(), installed),
                    Fact("Version", minecraft.versionName ?: "Not detected"),
                    Fact("Architecture", minecraft.architecture ?: "Not reported"),
                    Fact("Package", "com.mojang.minecraftpe")
                )
            ),
            FactGroup(
                "Integration",
                listOf(
                    Fact("Send packs", if (minecraft.acceptsPacks) "Available" else "Not available", minecraft.acceptsPacks),
                    Fact("Rendering surface", "Not connected", false),
                    Fact("Native compatibility", "Unverified", false),
                    Fact("In-game client", "Not available", false)
                )
            ),
            FactGroup(
                "Safety",
                listOf(
                    Fact("Game data", "Kept separate", true),
                    Fact("Game files", "Never modified", true)
                )
            )
        )
    ) {
        PrimaryButton(
            "Open official Minecraft app",
            onLaunchExternal,
            icon = AstravaIcons.External,
            enabled = installed
        )
        SecondaryButton("Run static runtime check", { showRuntimeReport = true }, icon = AstravaIcons.Code)
        Text(
            "Opening leaves ASTRA for the separate Minecraft app.",
            color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall
        )
        if (showRuntimeReport) RuntimeTestDialog(onDismiss = { showRuntimeReport = false })
    }
}

// ---------------------------------------------------------------- settings

private enum class Preference(val label: String, val icon: ImageVector) {
    TOOLS("Tools", AstravaIcons.Cpu),
    INTERFACE("Interface", AstravaIcons.Motion),
    STORAGE("Storage", AstravaIcons.Storage),
    DIAGNOSTICS("Diagnostics", AstravaIcons.Code),
    PRIVACY("Privacy", AstravaIcons.Shield)
}

/** Preferences as a desktop app lays them out: categories beside their settings. */
@Composable
internal fun SettingsScreen(
    usage: ContentLibrary.Usage?,
    onRefreshUsage: () -> Unit,
    onCleanUp: () -> Unit,
    onOpenTool: (AstravaSection) -> Unit
) {
    val context = LocalContext.current
    val prefs = LocalUiPrefs.current
    var log by remember { mutableStateOf<String?>(null) }
    var category by rememberSaveable { mutableStateOf(Preference.TOOLS) }
    LaunchedEffect(Unit) { onRefreshUsage() }
    log?.let { text -> LogDialog(text, onCleared = { log = "" }, onDismiss = { log = null }) }

    val content: @Composable (Preference) -> Unit = { preference ->
        when (preference) {
            Preference.TOOLS -> Column {
                AstravaSection.values().filter { it.isTool }.forEach { tool ->
                    ToolRow(tool) { onOpenTool(tool) }
                }
            }
            Preference.INTERFACE -> {
                if (prefs != null) {
                    Column {
                        ToggleRow(
                            "Animations", "Floating island and page motion.", prefs.animations
                        ) { prefs.updateAnimations(it) }
                        ToggleRow(
                            "Haptic feedback", "A short tick when you tap, if Android allows it.", prefs.haptics
                        ) { prefs.updateHaptics(it) }
                        SettingRow("Orientation", "The launcher always runs in landscape.", "Landscape", last = true)
                    }
                }
            }
            Preference.STORAGE -> {
                Column {
                    if (usage == null) {
                        DataRow("Status", "Measuring…", divider = false)
                    } else {
                        DataRow("Packs", formatBytes(usage.packs))
                        DataRow("Worlds", formatBytes(usage.worlds))
                        DataRow("Temporary files", formatBytes(usage.temporary))
                        DataRow("Free on device", formatBytes(usage.free), divider = false)
                    }
                }
                SecondaryButton("Clear temporary files", onCleanUp, icon = AstravaIcons.Trash)
            }
            Preference.DIAGNOSTICS -> {
                Text(
                    "Imports, errors and crashes are noted in a private log on this device. " +
                        "Nothing is sent anywhere.",
                    color = Astrava.TextSecondary, style = MaterialTheme.typography.bodyMedium
                )
                SecondaryButton("View log", { log = AstraLog.read() }, icon = AstravaIcons.Code)
            }
            Preference.PRIVACY -> {
                Column {
                    SettingRow("Projects and content", "Stay in storage only ASTRA can read.", "Private")
                    SettingRow(
                        "Network",
                        "Only the project catalog and GitHub, when you browse, download or publish.",
                        "On use"
                    )
                    SettingRow("Android backup", "Turned off for ASTRA data.", "Off")
                    SettingRow("Minecraft data", "ASTRA never reads or writes game folders.", "Untouched", last = true)
                }
            }
        }
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader("Settings", "Tools, interface, storage, diagnostics and privacy") {
            SecondaryButton("Android app info", {
                val intent = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)
                )
                try {
                    context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    // Some custom Android builds have no app info page.
                }
            }, icon = AstravaIcons.External)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            if (maxWidth / LocalDensity.current.fontScale < 500.dp) {
                Column(Modifier.fillMaxSize().pageScroll(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
                    Preference.values().forEach { preference ->
                        Column(
                            Modifier.fillMaxWidth().paneSurface().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SectionTitle(preference.label)
                            content(preference)
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
                    Column(Modifier.width(176.dp).fillMaxHeight().pageScroll()) {
                        Preference.values().forEach { preference ->
                            CategoryRow(preference, preference == category) { category = preference }
                        }
                    }
                    key(category) {
                        Inspector(Modifier.weight(1f).fillMaxHeight()) {
                            Column(
                                Modifier.widthIn(max = 560.dp).entrance(),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                SectionTitle(category.label)
                                content(category)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** A tool page that opens from Settings. */
@Composable
private fun ToolRow(tool: AstravaSection, onClick: () -> Unit) {
    val tick = rememberTapFeedback()
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).hairlineBelow()
            .clickable(role = Role.Button) {
                tick()
                onClick()
            }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(tool.icon, contentDescription = null, tint = Astrava.Silver, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(tool.title, color = Astrava.White, style = MaterialTheme.typography.titleSmall)
            Text(tool.summary, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Icon(AstravaIcons.Chevron, contentDescription = null, tint = Astrava.TextSecondary,
            modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun CategoryRow(preference: Preference, selected: Boolean, onClick: () -> Unit) {
    val tick = rememberTapFeedback()
    Row(
        Modifier.fillMaxWidth().heightIn(min = Astrava.TouchTarget)
            .facetPlate(selected)
            .selectable(selected = selected, role = Role.Tab) {
                tick()
                onClick()
            }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val color = if (selected) Astrava.White else Astrava.TextSecondary
        Icon(preference.icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(preference.label, color = color, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
private fun LogDialog(text: String, onCleared: () -> Unit, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    AstravaDialog(
        title = "Diagnostic log",
        icon = AstravaIcons.Code,
        confirmLabel = "Copy",
        confirmEnabled = text.isNotEmpty(),
        dismissLabel = "Close",
        onConfirm = {
            clipboard.setText(AnnotatedString(text))
            onDismiss()
        },
        onDismiss = onDismiss,
        actions = if (text.isEmpty()) null else {
            {
                SecondaryButton("Clear log", {
                    AstraLog.clear()
                    onCleared()
                }, icon = AstravaIcons.Trash)
            }
        }
    ) {
        // Newest first, so what just happened is visible without scrolling.
        Text(
            if (text.isEmpty()) "The log is empty." else
                text.trimEnd().lines().takeLast(60).asReversed().joinToString("\n"),
            color = Astrava.TextSecondary,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
        )
    }
}

@Composable
private fun ToggleRow(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val tick = rememberTapFeedback()
    val knob by animateDpAsState(if (checked) 20.dp else 0.dp, spring(dampingRatio = 0.7f), label = "knob")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Switch) {
                onChange(it)
                tick()
            }
            .hairlineBelow().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Astrava.White, style = MaterialTheme.typography.titleSmall)
            Text(description, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(12.dp))
        val track = RoundedCornerShape(12.dp)
        Box(
            Modifier.size(width = 44.dp, height = 24.dp).clip(track)
                .background(if (checked) Astrava.Silver else Astrava.Deck)
                .border(1.dp, if (checked) Astrava.Silver else Astrava.LineBright, track)
                .padding(3.dp)
        ) {
            Box(
                Modifier.offset(x = knob).size(18.dp).clip(RoundedCornerShape(9.dp))
                    .background(if (checked) Astrava.Midnight else Astrava.TextSecondary)
            )
        }
    }
}

@Composable
private fun SettingRow(title: String, description: String, value: String, last: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
            .hairlineBelow(!last).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Astrava.White, style = MaterialTheme.typography.titleSmall)
            Text(description, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(12.dp))
        Text(value, color = Astrava.Silver, style = MaterialTheme.typography.labelLarge)
    }
}

// ---------------------------------------------------------------- about

@Composable
internal fun AboutScreen(core: CoreInfo) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader("About", "Build and component information")
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val stacked = maxWidth / LocalDensity.current.fontScale < 540.dp
            val identity: @Composable (Modifier) -> Unit = { modifier ->
                Column(
                    modifier,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AstravaEmblem(112.dp, Modifier.entrance(0))
                    Spacer(Modifier.height(4.dp))
                    Text("ASTRA LAUNCHER", color = Astrava.White, style = MaterialTheme.typography.headlineMedium,
                        textAlign = TextAlign.Center)
                    Text(
                        "Android-first Minecraft Bedrock launcher",
                        color = Astrava.TextSecondary, style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                    StatusChip(
                        core.stage?.replace('_', ' ')?.replaceFirstChar { it.uppercase() } ?: "Early development",
                        Tone.NEUTRAL
                    )
                    Text(
                        "Minecraft source code and assets are not included in ASTRA.",
                        modifier = Modifier.widthIn(max = 260.dp),
                        color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center
                    )
                }
            }
            val details: @Composable ColumnScope.() -> Unit = {
                SectionTitle("Build")
                Column {
                    DataRow("Launcher", "v${BuildConfig.VERSION_NAME}")
                    DataRow("System Core", core.version?.let { "v$it" } ?: "Unavailable")
                    DataRow("System API", core.apiMajor?.toString() ?: "Unavailable")
                    DataRow("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", divider = false)
                }
                SectionTitle("Built with")
                Column {
                    DataRow("Interface", "Kotlin, Jetpack Compose")
                    DataRow("Core", "Rust")
                    DataRow("Local database", "SQLite")
                    DataRow("Display type", "Chakra Petch (OFL 1.1)")
                    DataRow("Text type", "Barlow (OFL 1.1)")
                    DataRow("Icons", "Phosphor Icons (MIT)", divider = false)
                }
            }
            if (stacked) {
                Column(
                    Modifier.fillMaxSize().pageScroll(),
                    verticalArrangement = Arrangement.spacedBy(Astrava.Gap)
                ) {
                    identity(Modifier.fillMaxWidth())
                    Column(
                        Modifier.fillMaxWidth().paneSurface().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        content = details
                    )
                }
            } else {
                val side = if (maxWidth >= 840.dp) 400.dp else 320.dp
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
                    Column(
                        Modifier.weight(1f).fillMaxHeight().pageScroll(),
                        verticalArrangement = Arrangement.Center
                    ) {
                        identity(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    }
                    Inspector(Modifier.width(side).fillMaxHeight(), content = details)
                }
            }
        }
    }
}
