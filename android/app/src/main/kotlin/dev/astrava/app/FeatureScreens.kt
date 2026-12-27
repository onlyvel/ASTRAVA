package dev.astrava.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.astrava.platform.MinecraftIntegration

/** System facts reported by System Core at start-up. */
internal data class CoreInfo(val version: String?, val apiMajor: Int?, val stage: String?)

private data class Fact(val label: String, val value: String)

/**
 * A page that explains something and lists the facts behind it: the statement and
 * its actions on the open backdrop, the facts in one ruled sheet beside it.
 * Narrow screens and large text put the two in one scrolling column.
 */
@Composable
private fun BriefPage(
    icon: ImageVector,
    title: String,
    subtitle: String,
    headline: String,
    explanation: String,
    factsTitle: String,
    facts: List<Fact>,
    actions: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader(title, subtitle) { StatusChip("Not available", Tone.NEUTRAL) }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val stacked = maxWidth / LocalDensity.current.fontScale < 540.dp
            val statement: @Composable (Modifier) -> Unit = { modifier ->
                Box(modifier) {
                    // Oversized line art stands in for a picture of the missing feature.
                    Icon(
                        icon, contentDescription = null, tint = Astrava.Silver.copy(alpha = 0.07f),
                        modifier = Modifier.align(Alignment.BottomEnd).size(168.dp).offset(x = 8.dp, y = 8.dp)
                    )
                    Column(Modifier.padding(top = 8.dp, end = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(headline, modifier = Modifier.semantics { heading() }, color = Astrava.White,
                            style = MaterialTheme.typography.headlineMedium)
                        Text(explanation, modifier = Modifier.widthIn(max = 420.dp), color = Astrava.TextSecondary,
                            style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(2.dp))
                        actions()
                    }
                }
            }
            val ledger: @Composable (Modifier) -> Unit = { modifier ->
                SectionCard(factsTitle, modifier) {
                    facts.forEachIndexed { index, fact ->
                        DataRow(fact.label, fact.value, divider = index < facts.lastIndex)
                    }
                }
            }
            if (stacked) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Astrava.Gap)
                ) {
                    statement(Modifier.fillMaxWidth())
                    ledger(Modifier.fillMaxWidth())
                }
            } else {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
                    Column(Modifier.weight(1.2f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        statement(Modifier.fillMaxWidth())
                    }
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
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
            Fact("Mod loading", "Not implemented"),
            Fact("Installed mods", "None"),
            Fact("Behaviour packs in library", behaviorPacks?.toString() ?: "Unavailable"),
            Fact("Game files", "Not modified")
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
            Fact("Overlay", "Not implemented"),
            Fact("Draw-over-apps permission", "Not requested"),
            Fact("In-game controls", "None")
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
            Fact("Connector support", "Not implemented"),
            Fact("Configured connectors", "0"),
            Fact("Unencrypted traffic", "Blocked")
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
            Fact("Status", minecraft.state.label()),
            Fact("Version", minecraft.versionName ?: "Not detected"),
            Fact("Architecture", minecraft.architecture ?: "Not reported"),
            Fact("Game package", "com.mojang.minecraftpe"),
            Fact("Send packs", if (minecraft.acceptsPacks) "Available" else "Not available"),
            Fact("Rendering surface", "Not connected"),
            Fact("Native compatibility", "Unverified"),
            Fact("In-game client", "Not available"),
            Fact("Game data", "Kept separate"),
            Fact("Game files", "Never modified")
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
internal fun SettingsScreen() {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader("Settings", "Built in; ASTRA has no adjustable preferences yet") {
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
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().astravaPanel().padding(horizontal = 16.dp, vertical = 4.dp)) {
                SettingRow(AstravaIcons.Overlay, "Orientation", "The launcher always runs in landscape.", "Landscape")
                SettingRow(AstravaIcons.About, "Appearance", "Midnight navy with silver accents.", "Midnight")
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
private fun SettingRow(icon: ImageVector, title: String, description: String, value: String, last: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
            .hairlineBelow(!last).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = Astrava.Silver, modifier = Modifier.size(22.dp))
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
        PageHeader("About", "Build and component information")
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val stacked = maxWidth / LocalDensity.current.fontScale < 540.dp
            val identity: @Composable (Modifier) -> Unit = { modifier ->
                Column(
                    modifier,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AstravaEmblem(112.dp)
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
                        DataRow("Display type", "Chakra Petch (OFL 1.1)", divider = false)
                    }
                }
            }
            if (stacked) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Astrava.Gap)
                ) {
                    identity(Modifier.fillMaxWidth())
                    details(Modifier.fillMaxWidth())
                }
            } else {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
                    Column(
                        Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.Center
                    ) {
                        identity(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                    }
                    Column(Modifier.weight(1.2f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        details(Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}
