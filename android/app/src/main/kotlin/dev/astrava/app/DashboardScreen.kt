package dev.astrava.app

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.astrava.platform.MinecraftIntegration

internal data class DashboardState(
    val coreStatus: String,
    val coreTone: Tone,
    val coreVersion: String?,
    val minecraft: MinecraftIntegration.Status,
    val launchNotice: Notice,
    val projectCount: Int?,
    val activeProjectName: String?,
    val resourceCount: Int?,
    val enabledResourceCount: Int?
)

/**
 * The hero takes about half of the visible height and may grow with its
 * content; the panels follow in a scrolling column, so nothing is ever clipped.
 * Narrow screens and large text stack the panels instead of squeezing them.
 */
@Composable
internal fun HomeDashboard(state: DashboardState, onLaunch: () -> Unit, onNavigate: (AstravaSection) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val heroHeight = (maxHeight * 0.52f).coerceIn(188.dp, 330.dp)
        val maxWidthDp = maxWidth
        val fontScale = LocalDensity.current.fontScale
        val stacked = maxWidthDp / fontScale < 560.dp
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Astrava.Gap)
        ) {
            LaunchHero(
                state, onLaunch, heroHeight,
                stackAction = maxWidthDp / fontScale < 420.dp
            )
            if (stacked) {
                QuickActions(state, onNavigate, Modifier.fillMaxWidth())
                MinecraftPanel(state, Modifier.fillMaxWidth())
                LibraryOverview(state, onNavigate, Modifier.fillMaxWidth())
                SystemPanel(state, Modifier.fillMaxWidth())
            } else {
                PanelRow {
                    QuickActions(state, onNavigate, Modifier.weight(1.45f).fillMaxHeight())
                    MinecraftPanel(state, Modifier.weight(1f).fillMaxHeight())
                }
                PanelRow {
                    LibraryOverview(state, onNavigate, Modifier.weight(1.45f).fillMaxHeight())
                    SystemPanel(state, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

@Composable
private fun PanelRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(Astrava.Gap),
        content = content
    )
}

@Composable
private fun LaunchHero(state: DashboardState, onLaunch: () -> Unit, height: Dp, stackAction: Boolean) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = height)
            .clip(Astrava.PanelShape)
            .voxelScenery()
            .border(1.dp, Astrava.Edge, Astrava.PanelShape)
            .padding(18.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.border(1.dp, Astrava.Silver.copy(alpha = 0.3f), Astrava.PanelShape).padding(6.dp)
            ) {
                AstravaEmblem(if (height >= 240.dp) 84.dp else 62.dp)
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text("MINECRAFT BEDROCK LAUNCHER", color = Astrava.Silver, style = MaterialTheme.typography.labelSmall)
                Text(
                    "ASTRA CLIENT",
                    color = Astrava.White,
                    style = if (height >= 240.dp) {
                        MaterialTheme.typography.displaySmall
                    } else {
                        MaterialTheme.typography.headlineMedium
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                StatusChip(
                    listOfNotNull(state.minecraft.state.label(), state.minecraft.versionName).joinToString(" · "),
                    state.minecraft.state.tone()
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        // While nothing has happened yet, say what is blocking the launch.
        val idleBlocked = state.minecraft.state != MinecraftIntegration.State.INSTALLED &&
            state.launchNotice.tone == Tone.NEUTRAL
        val message: @Composable (Modifier) -> Unit = { modifier ->
            Text(
                if (idleBlocked) state.minecraft.detail else state.launchNotice.text,
                modifier = modifier,
                color = if (state.launchNotice.tone == Tone.ERROR) Astrava.Danger else Astrava.White,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
        val action: @Composable () -> Unit = {
            LaunchButton(
                busy = state.launchNotice.tone == Tone.PROGRESS,
                minecraft = state.minecraft,
                onClick = onLaunch
            )
        }
        if (stackAction) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                message(Modifier.fillMaxWidth())
                action()
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                message(Modifier.weight(1f).padding(bottom = 4.dp))
                Spacer(Modifier.width(14.dp))
                action()
            }
        }
    }
}

/** The one primary action of the app: larger than any other control. */
@Composable
private fun LaunchButton(busy: Boolean, minecraft: MinecraftIntegration.Status, onClick: () -> Unit) {
    val installed = minecraft.state == MinecraftIntegration.State.INSTALLED
    val (title, caption) = when {
        installed -> "LAUNCH MINECRAFT" to ""
        minecraft.state == MinecraftIntegration.State.NOT_INSTALLED -> "GET MINECRAFT" to "Opens Google Play"
        minecraft.disabled -> "ENABLE MINECRAFT" to "Opens Android app info"
        else -> "CHECK AGAIN" to "Re-reads the installed game"
    }
    Box(
        Modifier.border(1.dp, Astrava.Silver.copy(alpha = 0.35f), Astrava.ButtonShape).padding(4.dp)
    ) {
        Tappable(
            onClick = onClick,
            modifier = Modifier.heightIn(min = 56.dp).widthIn(min = 252.dp),
            enabled = !busy,
            shape = Astrava.ButtonShape,
            fill = Astrava.SilverFill,
            pressedFill = Astrava.SilverPressed,
            borderColor = Astrava.White,
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(40.dp).clip(Astrava.TileShape).background(Astrava.Midnight),
                    contentAlignment = Alignment.Center
                ) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = Astrava.White, strokeWidth = 2.dp)
                    } else {
                        Icon(
                            when {
                                installed -> AstravaIcons.Play
                                minecraft.state == MinecraftIntegration.State.NOT_INSTALLED -> AstravaIcons.External
                                minecraft.disabled -> AstravaIcons.External
                                else -> AstravaIcons.Refresh
                            },
                            contentDescription = null, tint = Astrava.White,
                            modifier = Modifier.size(20.dp))
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.padding(end = 8.dp)) {
                    Text(title, color = Astrava.Midnight, style = MaterialTheme.typography.titleMedium)
                    if (busy || caption.isNotBlank()) {
                        Text(
                            if (busy) "Starting…" else caption,
                            color = Astrava.Elevated,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActions(state: DashboardState, onNavigate: (AstravaSection) -> Unit, modifier: Modifier) {
    SectionCard("Quick actions", modifier, AstravaIcons.Power) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionTile(
                AstravaIcons.Projects, "Projects",
                state.projectCount?.let { plural(it, "project") } ?: "Unavailable",
                Modifier.weight(1f)
            ) { onNavigate(AstravaSection.LAUNCHER) }
            ActionTile(
                AstravaIcons.Resources, "Resources",
                state.resourceCount?.let { plural(it, "pack") } ?: "Unavailable",
                Modifier.weight(1f)
            ) { onNavigate(AstravaSection.RESOURCES) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionTile(
                AstravaIcons.Performance, "Performance", "Device readout", Modifier.weight(1f)
            ) { onNavigate(AstravaSection.PERFORMANCE) }
            ActionTile(
                AstravaIcons.Settings, "Settings", "Configuration", Modifier.weight(1f)
            ) { onNavigate(AstravaSection.SETTINGS) }
        }
    }
}

private fun plural(count: Int, noun: String): String = "$count $noun${if (count == 1) "" else "s"}"

@Composable
private fun ActionTile(
    icon: ImageVector,
    title: String,
    detail: String,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Tappable(onClick = onClick, modifier = modifier.heightIn(min = 58.dp)) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon, 38.dp)
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = Astrava.White, style = MaterialTheme.typography.titleSmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
                Text(detail, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
            Icon(AstravaIcons.Chevron, contentDescription = null, tint = Astrava.LineBright,
                modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun MinecraftPanel(state: DashboardState, modifier: Modifier) {
    val minecraft = state.minecraft
    val installed = minecraft.state == MinecraftIntegration.State.INSTALLED
    SectionCard("Minecraft integration", modifier, AstravaIcons.Cube) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(
                if (installed) AstravaIcons.Check else AstravaIcons.Alert,
                38.dp,
                minecraft.state.tone().color()
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(minecraft.state.label(), color = Astrava.White, style = MaterialTheme.typography.titleSmall)
                Text(minecraft.detail, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
        DataRow("Version", minecraft.versionName ?: "Not detected")
        DataRow("Architecture", minecraft.architecture ?: "Not reported")
        DataRow("Send packs", if (minecraft.acceptsPacks) "Available" else "Not available")
        DataRow("In-game client", "Not available")
        DataRow("Game files", "Never modified")
        if (installed) {
            var testing by rememberSaveable { mutableStateOf(false) }
            SecondaryButton(
                "TEST IN-APP RUNTIME", { testing = true },
                modifier = Modifier.fillMaxWidth(), icon = AstravaIcons.Code
            )
            if (testing) RuntimeTestDialog(onDismiss = { testing = false })
        }
    }
}

private fun MinecraftIntegration.State.label(): String = when (this) {
    MinecraftIntegration.State.INSTALLED -> "Installed"
    MinecraftIntegration.State.NOT_INSTALLED -> "Not installed"
    MinecraftIntegration.State.UNSUPPORTED -> "Unsupported"
    MinecraftIntegration.State.ERROR -> "Error"
}

private fun MinecraftIntegration.State.tone(): Tone =
    if (this == MinecraftIntegration.State.INSTALLED) Tone.SUCCESS else Tone.ERROR

@Composable
private fun LibraryOverview(state: DashboardState, onNavigate: (AstravaSection) -> Unit, modifier: Modifier) {
    SectionCard("Your library", modifier, AstravaIcons.Resources) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatBlock(state.projectCount?.toString() ?: "–", "Projects", Modifier.weight(1f))
            StatBlock(state.resourceCount?.toString() ?: "–", "Resource packs", Modifier.weight(1f))
            StatBlock(state.enabledResourceCount?.toString() ?: "–", "Enabled", Modifier.weight(1f))
        }
        Tappable(
            onClick = { onNavigate(AstravaSection.LAUNCHER) },
            modifier = Modifier.fillMaxWidth().heightIn(min = Astrava.TouchTarget)
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("ACTIVE PROJECT", color = Astrava.TextSecondary, style = MaterialTheme.typography.labelSmall)
                    Text(state.activeProjectName ?: "No session open", color = Astrava.White,
                        style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(AstravaIcons.Chevron, contentDescription = null, tint = Astrava.Silver,
                    modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun SystemPanel(state: DashboardState, modifier: Modifier) {
    SectionCard("System information", modifier, AstravaIcons.Memory) {
        Text("DEVICE", color = Astrava.Silver, style = MaterialTheme.typography.labelSmall)
        DataRow("Model", Build.MODEL.ifBlank { "Android device" })
        DataRow("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        Spacer(Modifier.height(2.dp))
        Text("ASTRA", color = Astrava.Silver, style = MaterialTheme.typography.labelSmall)
        DataRow("Launcher", "v${BuildConfig.VERSION_NAME}")
        DataRow(
            "System Core",
            when (state.coreTone) {
                Tone.SUCCESS -> state.coreVersion?.let { "v$it" } ?: "Ready"
                Tone.PROGRESS -> "Connecting…"
                else -> "Unavailable"
            },
            if (state.coreTone == Tone.ERROR) Astrava.Danger else Astrava.White
        )
    }
}
