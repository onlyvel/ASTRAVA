package dev.astrava.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.dp

/** System facts reported by System Core at start-up. */
internal data class CoreInfo(val version: String?, val apiMajor: Int?, val stage: String?)

private data class Fact(val label: String, val value: String)

/**
 * Shared layout for sections without functionality yet. It says so plainly,
 * shows what is true today and links to the closest thing that does work.
 */
@Composable
private fun UnavailableScreen(
    icon: ImageVector,
    title: String,
    subtitle: String,
    headline: String,
    explanation: String,
    facts: List<Fact>,
    actionLabel: String,
    actionIcon: ImageVector,
    onAction: () -> Unit
) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader(icon, title, subtitle) { StatusChip("Not available yet", Tone.NEUTRAL) }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // No intrinsic sizing: each pane fills the height and scrolls by itself,
            // and narrow screens or large text stack the two instead.
            val paneHeight = maxHeight
            val stacked = maxWidth / LocalDensity.current.fontScale < 560.dp
            val explain: @Composable (Modifier) -> Unit = { modifier ->
                StateView(headline, explanation, modifier, icon = icon) {
                    SecondaryButton(actionLabel, onAction, icon = actionIcon)
                }
            }
            val status: @Composable (Modifier) -> Unit = { modifier ->
                SectionCard("Current status", modifier, AstravaIcons.About) {
                    facts.forEach { DataRow(it.label, it.value) }
                }
            }
            if (stacked) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Astrava.Gap)
                ) {
                    explain(Modifier.fillMaxWidth())
                    status(Modifier.fillMaxWidth())
                }
            } else {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
                    Column(Modifier.weight(1.35f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        explain(Modifier.fillMaxWidth().heightIn(min = paneHeight))
                    }
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        status(Modifier.fillMaxWidth().heightIn(min = paneHeight))
                    }
                }
            }
        }
    }
}

@Composable
internal fun ModsScreen(behaviorPacks: Int?, onOpenResources: () -> Unit) {
    UnavailableScreen(
        icon = AstravaIcons.Mods,
        title = "Mod Manager",
        subtitle = "Manage gameplay modifications.",
        headline = "Mod management isn't available yet",
        explanation = "ASTRA can't load or manage mods. Behaviour packs in .mcpack form can be " +
            "kept in the Resource Library.",
        facts = listOf(
            Fact("Mod loading", "Not implemented"),
            Fact("Installed mods", "None"),
            Fact("Behaviour packs in library", behaviorPacks?.toString() ?: "Unavailable"),
            Fact("Game files", "Not modified")
        ),
        actionLabel = "OPEN RESOURCE LIBRARY",
        actionIcon = AstravaIcons.Resources,
        onAction = onOpenResources
    )
}

@Composable
internal fun OverlayScreen(onHome: () -> Unit) {
    UnavailableScreen(
        icon = AstravaIcons.Overlay,
        title = "In-game Overlay",
        subtitle = "Controls shown on top of the game.",
        headline = "The overlay isn't available yet",
        explanation = "Nothing is drawn over Minecraft. The game runs exactly as it does without ASTRA.",
        facts = listOf(
            Fact("Overlay", "Not implemented"),
            Fact("Draw-over-apps permission", "Not requested"),
            Fact("In-game controls", "None")
        ),
        actionLabel = "GO TO LAUNCH",
        actionIcon = AstravaIcons.Play,
        onAction = onHome
    )
}

@Composable
internal fun ConnectorsScreen(onAbout: () -> Unit) {
    UnavailableScreen(
        icon = AstravaIcons.Connectors,
        title = "MCP Connectors",
        subtitle = "Connections between ASTRA and external tools.",
        headline = "No connectors configured",
        explanation = "Connector support isn't implemented, so there is nothing to add or sign in to.",
        facts = listOf(
            Fact("Connector support", "Not implemented"),
            Fact("Configured connectors", "0"),
            Fact("Unencrypted traffic", "Blocked")
        ),
        actionLabel = "ABOUT THIS BUILD",
        actionIcon = AstravaIcons.About,
        onAction = onAbout
    )
}

@Composable
internal fun SettingsScreen() {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader(AstravaIcons.Settings, "Settings", "How ASTRA is configured on this device.") {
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
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "These are built in. ASTRA has no adjustable preferences yet.",
                color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall
            )
            SettingRow(AstravaIcons.Overlay, "Orientation", "The launcher always runs in landscape.", "Landscape")
            SettingRow(AstravaIcons.About, "Appearance", "Midnight navy with silver accents.", "Midnight")
            SettingRow(AstravaIcons.Storage, "Storage", "Projects and packs stay in app-private storage.", "Private")
            SettingRow(AstravaIcons.Shield, "Backup", "Android backup is turned off for ASTRA data.", "Off")
            SettingRow(AstravaIcons.Cube, "Minecraft data", "ASTRA never reads or writes game folders.", "Untouched")
        }
    }
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, description: String, value: String) {
    Row(
        Modifier.fillMaxWidth().astravaPanel().padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconTile(icon, 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Astrava.White, style = MaterialTheme.typography.titleSmall)
            Text(description, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(10.dp))
        StatusChip(value, Tone.NEUTRAL)
    }
}

@Composable
internal fun AboutScreen(core: CoreInfo) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader(AstravaIcons.About, "About ASTRA", "Build and component information.")
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)
            ) {
                Column(
                    Modifier.weight(1f).fillMaxHeight().astravaPanel().padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
                ) {
                    AstravaEmblem(104.dp)
                    Text("ASTRA", color = Astrava.White, style = MaterialTheme.typography.displaySmall)
                    Text(
                        "Android-first Minecraft Bedrock launcher",
                        color = Astrava.TextSecondary, style = MaterialTheme.typography.bodyMedium
                    )
                    StatusChip(
                        core.stage?.replace('_', ' ')?.replaceFirstChar { it.uppercase() } ?: "Early development",
                        Tone.NEUTRAL
                    )
                }
                Column(
                    Modifier.weight(1.2f).fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(Astrava.Gap)
                ) {
                    SectionCard("Build", Modifier.fillMaxWidth(), AstravaIcons.Cube) {
                        DataRow("Launcher", "v${BuildConfig.VERSION_NAME}")
                        DataRow("System Core", core.version?.let { "v$it" } ?: "Unavailable")
                        DataRow("System API", core.apiMajor?.toString() ?: "Unavailable")
                        DataRow("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                    }
                    SectionCard("Built with", Modifier.fillMaxWidth(), AstravaIcons.Code) {
                        DataRow("Interface", "Kotlin · Jetpack Compose")
                        DataRow("Core", "Rust")
                        DataRow("Local database", "SQLite")
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Minecraft source code and assets are not included in ASTRA.",
                modifier = Modifier.width(520.dp),
                color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall
            )
        }
    }
}


/**
 * Honest in-app host landing page. The current Android build has no supported
 * Minecraft embedding API, so this screen must not pretend to render the game.
 */
@Composable
internal fun GameHostScreen(
    minecraft: dev.astrava.platform.MinecraftIntegration.Status,
    onLaunchExternal: () -> Unit
) {
    var showRuntimeReport by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(Astrava.Gap)
    ) {
        PageHeader(
            AstravaIcons.Play,
            "Game Host",
            "Run Minecraft inside the ASTRA workspace."
        ) {
            StatusChip("Host integration unavailable", Tone.NEUTRAL)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val stacked = maxWidth / LocalDensity.current.fontScale < 560.dp
            val details: @Composable (Modifier) -> Unit = { modifier ->
                SectionCard("In-app runtime", modifier, AstravaIcons.Cube) {
                    Text(
                        "Minecraft is not running inside ASTRA. The installed Bedrock app " +
                            "does not expose a verified embedding interface to this launcher.",
                        color = Astrava.White,
                        style = MaterialTheme.typography.bodyMedium
                    )
                    DataRow("Game package", "com.mojang.minecraftpe")
                    DataRow("Detected version", minecraft.versionName ?: "Not detected")
                    DataRow("Rendering surface", "Not connected")
                    DataRow("Native compatibility", "Unverified")
                    DataRow("Game data", "Kept separate")
                    SecondaryButton(
                        "RUN STATIC RUNTIME CHECK",
                        { showRuntimeReport = true },
                        modifier = Modifier.fillMaxWidth(),
                        icon = AstravaIcons.Code
                    )
                    if (showRuntimeReport) {
                        RuntimeTestDialog(onDismiss = { showRuntimeReport = false })
                    }
                }
            }
            val explanation: @Composable (Modifier) -> Unit = { modifier ->
                SectionCard("What is needed", modifier, AstravaIcons.About) {
                    Text(
                        "A real in-app host needs a supported game-host interface or an " +
                            "authorized runtime integration, plus a renderer that can attach " +
                            "to ASTRA's Android surface. Loading game libraries into an " +
                            "ordinary app process is not a substitute.",
                        color = Astrava.TextSecondary,
                        style = MaterialTheme.typography.bodySmall
                    )
                    PrimaryButton(
                        "OPEN OFFICIAL MINECRAFT APP",
                        onLaunchExternal,
                        modifier = Modifier.fillMaxWidth(),
                        icon = AstravaIcons.External,
                        enabled = minecraft.state == dev.astrava.platform.MinecraftIntegration.State.INSTALLED
                    )
                    Text(
                        "This action leaves ASTRA and opens the separate Minecraft app.",
                        color = Astrava.TextSecondary,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            if (stacked) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Astrava.Gap)
                ) {
                    details(Modifier.fillMaxWidth())
                    explanation(Modifier.fillMaxWidth())
                }
            } else {
                Row(
                    Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)
                ) {
                    details(Modifier.weight(1.1f).fillMaxHeight())
                    explanation(Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}
