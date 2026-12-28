package dev.astrava.app

import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import dev.astrava.diagnostics.AstraLog
import dev.astrava.platform.ContentLibrary
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.astrava.platform.MinecraftIntegration

/** System facts reported by System Core at start-up. */
internal data class CoreInfo(val version: String?, val apiMajor: Int?, val stage: String?)

/** [good]: true is a working capability, false a missing one, null plain information. */
private data class Fact(val label: String, val value: String, val icon: ImageVector, val good: Boolean? = null)

/**
 * A page that explains something and lists the facts behind it: a picture, the
 * statement and its actions on the open backdrop, the facts in one ruled sheet
 * beside it. Narrow screens and large text put the two in one scrolling column.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BriefPage(
    icon: ImageVector,
    title: String,
    subtitle: String,
    headline: String,
    explanation: String,
    factsTitle: String,
    facts: List<Fact>,
    actions: @Composable () -> Unit
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader(icon, title, subtitle) { StatusChip("Not available", Tone.NEUTRAL) }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val stacked = maxWidth / LocalDensity.current.fontScale < 540.dp
            val roomy = maxHeight >= 380.dp
            val statement: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier.entrance(0).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (roomy) VoxelMedallion(icon, 128.dp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!roomy) {
                            VoxelMedallion(icon, 72.dp)
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(headline, modifier = Modifier.semantics { heading() }, color = Astrava.White,
                            style = MaterialTheme.typography.headlineSmall)
                    }
                    Text(explanation, modifier = Modifier.widthIn(max = 420.dp), color = Astrava.TextSecondary,
                        style = MaterialTheme.typography.bodyMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) { actions() }
                }
            }
            val ledger: @Composable (Modifier) -> Unit = { modifier ->
                SectionCard(factsTitle, modifier.entrance(1)) {
                    facts.forEachIndexed { index, fact ->
                        DataRow(
                            fact.label, fact.value,
                            valueColor = when (fact.good) {
                                true -> Astrava.Success
                                false -> Astrava.TextSecondary
                                null -> Astrava.White
                            },
                            divider = index < facts.lastIndex,
                            icon = fact.icon
                        )
                    }
                }
            }
            if (stacked) {
                Column(
                    Modifier.fillMaxSize().pageScroll(),
                    verticalArrangement = Arrangement.spacedBy(Astrava.Gap)
                ) {
                    statement(Modifier.fillMaxWidth())
                    ledger(Modifier.fillMaxWidth())
                }
            } else {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
                    Column(Modifier.weight(1.15f).fillMaxHeight().pageScroll()) {
                        statement(Modifier.fillMaxWidth())
                    }
                    Column(Modifier.weight(1f).fillMaxHeight().pageScroll()) {
                        ledger(Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
internal fun ModsScreen(behaviorPacks: Int?, onOpenResources: () -> Unit) {
    BriefPage(
        icon = AstravaIcons.Mods,
        title = "Mod Manager",
        subtitle = "Gameplay modifications",
        headline = "No mod support yet",
        explanation = "ASTRA can't load or manage mods. Behaviour packs in .mcpack form can be " +
            "kept in the Resource Library.",
        factsTitle = "Current status",
        facts = listOf(
            Fact("Mod loading", "Not implemented", AstravaIcons.Mods, false),
            Fact("Installed mods", "None", AstravaIcons.Package),
            Fact("Behaviour packs in library", behaviorPacks?.toString() ?: "Unavailable", AstravaIcons.Resources),
            Fact("Game files", "Not modified", AstravaIcons.Shield, true)
        )
    ) {
        SecondaryButton("OPEN RESOURCE LIBRARY", onOpenResources, icon = AstravaIcons.Resources)
    }
}

@Composable
internal fun OverlayScreen(onHome: () -> Unit) {
    BriefPage(
        icon = AstravaIcons.Overlay,
        title = "In-game Overlay",
        subtitle = "Controls shown on top of the game",
        headline = "Nothing is drawn over the game",
        explanation = "The overlay isn't built yet. Minecraft runs exactly as it does without ASTRA.",
        factsTitle = "Current status",
        facts = listOf(
            Fact("Overlay", "Not implemented", AstravaIcons.Overlay, false),
            Fact("Draw-over-apps permission", "Not requested", AstravaIcons.Shield),
            Fact("In-game controls", "None", AstravaIcons.Phone)
        )
    ) {
        SecondaryButton("GO TO HOME", onHome, icon = AstravaIcons.Home)
    }
}

@Composable
internal fun ConnectorsScreen(onAbout: () -> Unit) {
    BriefPage(
        icon = AstravaIcons.Connectors,
        title = "MCP Connectors",
        subtitle = "Connections between ASTRA and external tools",
        headline = "No connectors",
        explanation = "Connector support isn't implemented, so there is nothing to add or sign in to.",
        factsTitle = "Current status",
        facts = listOf(
            Fact("Connector support", "Not implemented", AstravaIcons.Connectors, false),
            Fact("Configured connectors", "0", AstravaIcons.Package),
            Fact("Unencrypted traffic", "Blocked", AstravaIcons.Shield, true)
        )
    ) {
        SecondaryButton("ABOUT THIS BUILD", onAbout, icon = AstravaIcons.About)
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
    BriefPage(
        icon = AstravaIcons.Cube,
        title = "Game Host",
        subtitle = "Playing inside ASTRA",
        headline = "Minecraft runs in its own app",
        explanation = "The installed game offers no verified way to run inside ASTRA's window, " +
            "and loading its libraries into an ordinary app is not a substitute.",
        factsTitle = "Minecraft integration",
        facts = listOf(
            Fact("Status", minecraft.state.label(), AstravaIcons.About, installed),
            Fact("Version", minecraft.versionName ?: "Not detected", AstravaIcons.Package),
            Fact("Architecture", minecraft.architecture ?: "Not reported", AstravaIcons.Cpu),
            Fact("Game package", "com.mojang.minecraftpe", AstravaIcons.Android),
            Fact("Send packs", if (minecraft.acceptsPacks) "Available" else "Not available", AstravaIcons.External, minecraft.acceptsPacks),
            Fact("Rendering surface", "Not connected", AstravaIcons.Display, false),
            Fact("Native compatibility", "Unverified", AstravaIcons.Code, false),
            Fact("In-game client", "Not available", AstravaIcons.Cube, false),
            Fact("Game data", "Kept separate", AstravaIcons.Storage, true),
            Fact("Game files", "Never modified", AstravaIcons.Shield, true)
        )
    ) {
        PrimaryButton(
            "OPEN OFFICIAL MINECRAFT APP",
            onLaunchExternal,
            icon = AstravaIcons.External,
            enabled = installed
        )
        SecondaryButton("RUN STATIC RUNTIME CHECK", { showRuntimeReport = true }, icon = AstravaIcons.Code)
        Text(
            "Opening leaves ASTRA for the separate Minecraft app.",
            color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall
        )
        if (showRuntimeReport) RuntimeTestDialog(onDismiss = { showRuntimeReport = false })
    }
}

@Composable
internal fun SettingsScreen(
    usage: ContentLibrary.Usage?,
    onRefreshUsage: () -> Unit,
    onCleanUp: () -> Unit
) {
    val context = LocalContext.current
    val prefs = LocalUiPrefs.current
    var log by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { onRefreshUsage() }
    log?.let { text -> LogDialog(text, onCleared = { log = "" }, onDismiss = { log = null }) }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader(AstravaIcons.Settings, "Settings", "Interface, storage and diagnostics") {
            SecondaryButton("ANDROID APP INFO", {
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
        Column(
            Modifier.weight(1f).pageScroll(),
            verticalArrangement = Arrangement.spacedBy(Astrava.Gap)
        ) {
            if (prefs != null) {
                SectionCard("Interface", Modifier.entrance(0).fillMaxWidth()) {
                    ToggleRow(
                        AstravaIcons.Motion, "Animations",
                        "Floating island, light sweep and page motion.", prefs.animations
                    ) { prefs.updateAnimations(it) }
                    ToggleRow(
                        AstravaIcons.Haptics, "Haptic feedback",
                        "A short tick when you tap, if Android allows it.", prefs.haptics, last = true
                    ) { prefs.updateHaptics(it) }
                }
            }
            SectionCard("Storage", Modifier.entrance(1).fillMaxWidth()) {
                if (usage == null) {
                    DataRow("Status", "Measuring…", divider = false)
                } else {
                    DataRow("Packs", formatBytes(usage.packs))
                    DataRow("Worlds", formatBytes(usage.worlds))
                    DataRow("Temporary files", formatBytes(usage.temporary))
                    DataRow("Free on device", formatBytes(usage.free), divider = false)
                }
                SecondaryButton(
                    "CLEAR TEMPORARY FILES", onCleanUp,
                    Modifier.padding(top = 8.dp), icon = AstravaIcons.Trash
                )
            }
            SectionCard("Diagnostics", Modifier.entrance(2).fillMaxWidth()) {
                Text(
                    "Imports, errors and crashes are noted in a private log on this device. " +
                        "Nothing is sent anywhere.",
                    color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall
                )
                SecondaryButton(
                    "VIEW LOG", { log = AstraLog.read() },
                    Modifier.padding(top = 8.dp), icon = AstravaIcons.Code
                )
            }
            SectionCard("Built in", Modifier.entrance(3).fillMaxWidth()) {
                SettingRow(AstravaIcons.Phone, "Orientation", "The launcher always runs in landscape.", "Landscape")
                SettingRow(AstravaIcons.Storage, "Storage", "Projects and packs stay in app-private storage.", "Private")
                SettingRow(AstravaIcons.Shield, "Backup", "Android backup is turned off for ASTRA data.", "Off")
                SettingRow(
                    AstravaIcons.Cube, "Minecraft data", "ASTRA never reads or writes game folders.", "Untouched",
                    last = true
                )
            }
        }
    }
}

@Composable
private fun LogDialog(text: String, onCleared: () -> Unit, onDismiss: () -> Unit) {
    val clipboard = LocalClipboardManager.current
    AstravaDialog(
        title = "Diagnostic log",
        icon = AstravaIcons.Code,
        confirmLabel = "COPY",
        confirmEnabled = text.isNotEmpty(),
        dismissLabel = "CLOSE",
        onConfirm = {
            clipboard.setText(AnnotatedString(text))
            onDismiss()
        },
        onDismiss = onDismiss
    ) {
        // Newest first, so what just happened is visible without scrolling.
        Text(
            if (text.isEmpty()) "The log is empty." else
                text.trimEnd().lines().takeLast(60).asReversed().joinToString("\n"),
            color = Astrava.TextSecondary,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
        )
        if (text.isNotEmpty()) {
            SecondaryButton("CLEAR LOG", {
                AstraLog.clear()
                onCleared()
            }, icon = AstravaIcons.Trash)
        }
    }
}

@Composable
private fun ToggleRow(
    icon: ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    last: Boolean = false,
    onChange: (Boolean) -> Unit
) {
    val tick = rememberTapFeedback()
    val knob by animateDpAsState(if (checked) 24.dp else 0.dp, spring(dampingRatio = 0.6f), label = "knob")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Switch) {
                onChange(it)
                tick()
            }
            .hairlineBelow(!last).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Astrava.Silver, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Astrava.White, style = MaterialTheme.typography.titleSmall)
            Text(description, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier.size(width = 52.dp, height = 28.dp).clip(Astrava.ButtonShape)
                .background(if (checked) Astrava.SilverFill else Astrava.RaisedFill)
                .border(1.dp, if (checked) Astrava.White else Astrava.LineBright, Astrava.ButtonShape)
                .padding(4.dp)
        ) {
            Box(
                Modifier.offset(x = knob).size(20.dp).clip(Astrava.TileShape)
                    .background(if (checked) Astrava.Midnight else Astrava.Silver)
            )
        }
    }
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, description: String, value: String, last: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
            .hairlineBelow(!last).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Astrava.Silver, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Astrava.White, style = MaterialTheme.typography.titleSmall)
            Text(description, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(12.dp))
        Text(value, color = Astrava.Silver, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
internal fun AboutScreen(core: CoreInfo) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader(AstravaIcons.About, "About", "Build and component information")
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val stacked = maxWidth / LocalDensity.current.fontScale < 540.dp
            val identity: @Composable (Modifier) -> Unit = { modifier ->
                Column(
                    modifier,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AstravaEmblem(112.dp, Modifier.entrance(0))
                    Text("ASTRA LAUNCHER", color = Astrava.White, style = MaterialTheme.typography.headlineMedium)
                    Text(
                        "Android-first Minecraft Bedrock launcher",
                        color = Astrava.TextSecondary, style = MaterialTheme.typography.bodyMedium
                    )
                    StatusChip(
                        core.stage?.replace('_', ' ')?.replaceFirstChar { it.uppercase() } ?: "Early development",
                        Tone.NEUTRAL
                    )
                    Text(
                        "Minecraft source code and assets are not included in ASTRA.",
                        modifier = Modifier.widthIn(max = 260.dp),
                        color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
            val details: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier, verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
                    SectionCard("Build", Modifier.fillMaxWidth()) {
                        DataRow("Launcher", "v${BuildConfig.VERSION_NAME}")
                        DataRow("System Core", core.version?.let { "v$it" } ?: "Unavailable")
                        DataRow("System API", core.apiMajor?.toString() ?: "Unavailable")
                        DataRow("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", divider = false)
                    }
                    SectionCard("Built with", Modifier.fillMaxWidth()) {
                        DataRow("Interface", "Kotlin · Jetpack Compose")
                        DataRow("Core", "Rust")
                        DataRow("Local database", "SQLite")
                        DataRow("Display type", "Chakra Petch (OFL 1.1)")
                        DataRow("Icons", "Phosphor Icons (MIT)", divider = false)
                    }
                }
            }
            if (stacked) {
                Column(
                    Modifier.fillMaxSize().pageScroll(),
                    verticalArrangement = Arrangement.spacedBy(Astrava.Gap)
                ) {
                    identity(Modifier.fillMaxWidth())
                    details(Modifier.fillMaxWidth())
                }
            } else {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
                    Column(
                        Modifier.weight(1f).fillMaxHeight().pageScroll(),
                        verticalArrangement = Arrangement.Center
                    ) {
                        identity(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    }
                    Column(Modifier.weight(1.2f).fillMaxHeight().pageScroll()) {
                        details(Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}
