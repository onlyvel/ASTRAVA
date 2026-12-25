package dev.astrava.app

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal data class DashboardState(
    val coreStatus: String,
    val coreTone: Tone,
    val minecraftInstalled: Boolean,
    val launchNotice: Notice,
    val projectCount: Int?,
    val activeProjectName: String?,
    val resourceCount: Int?,
    val enabledResourceCount: Int?
)

/**
 * Wide and tall screens show everything at once. Smaller landscape screens use
 * a two-column grid that scrolls, so nothing is clipped.
 */
@Composable
internal fun HomeDashboard(state: DashboardState, onLaunch: () -> Unit, onNavigate: (AstravaSection) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 880.dp && maxHeight >= 500.dp) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
                LaunchHero(state, onLaunch, Modifier.fillMaxWidth().weight(1f))
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)
                ) {
                    val cell = Modifier.weight(1f).fillMaxHeight()
                    MinecraftCard(state, cell)
                    QuickActionsCard(onNavigate, cell)
                    LibraryCard(state, cell)
                    SystemCard(state, cell)
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Astrava.Gap)
            ) {
                LaunchHero(state, onLaunch, Modifier.fillMaxWidth().heightIn(min = 184.dp))
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)
                ) {
                    QuickActionsCard(onNavigate, Modifier.weight(1f).fillMaxHeight())
                    MinecraftCard(state, Modifier.weight(1f).fillMaxHeight())
                }
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)
                ) {
                    LibraryCard(state, Modifier.weight(1f).fillMaxHeight())
                    SystemCard(state, Modifier.weight(1f).fillMaxHeight())
                }
            }
        }
    }
}

@Composable
private fun LaunchHero(state: DashboardState, onLaunch: () -> Unit, modifier: Modifier) {
    Column(
        modifier.shadow(6.dp, Astrava.CardShape)
            .clip(Astrava.CardShape)
            .background(Brush.linearGradient(listOf(Color(0xFF233249), Color(0xFF152035), Astrava.DeepNavy)))
            .drawWithCache {
                val glow = Brush.radialGradient(
                    listOf(Astrava.Silver.copy(alpha = 0.14f), Color.Transparent),
                    center = Offset(size.width * 0.82f, size.height * 0.1f),
                    radius = size.width * 0.5f
                )
                val ridge = Path().apply {
                    moveTo(0f, size.height * 0.82f)
                    lineTo(size.width * 0.2f, size.height * 0.62f)
                    lineTo(size.width * 0.34f, size.height * 0.74f)
                    lineTo(size.width * 0.58f, size.height * 0.46f)
                    lineTo(size.width * 0.74f, size.height * 0.68f)
                    lineTo(size.width * 0.88f, size.height * 0.56f)
                    lineTo(size.width, size.height * 0.7f)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                onDrawBehind {
                    drawRect(glow)
                    drawPath(ridge, Astrava.Midnight.copy(alpha = 0.35f))
                }
            }
            .border(1.dp, Astrava.Edge, Astrava.CardShape)
            .padding(18.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            AstravaEmblem(52.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("ASTRAVA CLIENT", color = Astrava.White, style = MaterialTheme.typography.headlineSmall)
                Text("Minecraft Bedrock · Android launcher", color = Astrava.Silver, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.width(Astrava.Gap))
            StatusChip(
                if (state.minecraftInstalled) "Minecraft installed" else "Minecraft not detected",
                if (state.minecraftInstalled) Tone.SUCCESS else Tone.ERROR
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                state.launchNotice.text,
                modifier = Modifier.weight(1f),
                color = if (state.launchNotice.tone == Tone.ERROR) Astrava.Danger else Astrava.Silver,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(14.dp))
            PrimaryButton(
                "LAUNCH MINECRAFT",
                onLaunch,
                modifier = Modifier.heightIn(min = 52.dp),
                icon = AstravaIcons.Play,
                busy = state.launchNotice.tone == Tone.PROGRESS
            )
        }
    }
}

@Composable
private fun MinecraftCard(state: DashboardState, modifier: Modifier) {
    SectionCard("Minecraft status", modifier) {
        DataRow(
            "Game package",
            if (state.minecraftInstalled) "Detected" else "Not found",
            if (state.minecraftInstalled) Astrava.Success else Astrava.Danger
        )
        DataRow("Edition", "Bedrock")
        DataRow("Game files", "Not modified")
    }
}

@Composable
private fun QuickActionsCard(onNavigate: (AstravaSection) -> Unit, modifier: Modifier) {
    SectionCard("Quick actions", modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionTile("Projects", AstravaIcons.Projects, Modifier.weight(1f)) { onNavigate(AstravaSection.LAUNCHER) }
            ActionTile("Resources", AstravaIcons.Resources, Modifier.weight(1f)) { onNavigate(AstravaSection.RESOURCES) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionTile("Performance", AstravaIcons.Performance, Modifier.weight(1f)) { onNavigate(AstravaSection.PERFORMANCE) }
            ActionTile("Settings", AstravaIcons.Settings, Modifier.weight(1f)) { onNavigate(AstravaSection.SETTINGS) }
        }
    }
}

@Composable
private fun ActionTile(title: String, icon: ImageVector, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.heightIn(min = 56.dp)
            .clip(Astrava.ItemShape)
            .background(Astrava.Raised)
            .border(1.dp, Astrava.Line, Astrava.ItemShape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
    ) {
        Icon(icon, contentDescription = null, tint = Astrava.Silver, modifier = Modifier.size(20.dp))
        Text(title, color = Astrava.White, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun LibraryCard(state: DashboardState, modifier: Modifier) {
    SectionCard("Your library", modifier) {
        DataRow("Projects", state.projectCount?.toString() ?: "Unavailable")
        DataRow("Active project", state.activeProjectName ?: "None")
        DataRow("Resource packs", state.resourceCount?.toString() ?: "Unavailable")
        DataRow("Enabled packs", state.enabledResourceCount?.toString() ?: "Unavailable")
    }
}

@Composable
private fun SystemCard(state: DashboardState, modifier: Modifier) {
    SectionCard("System information", modifier) {
        DataRow("Device", Build.MODEL.ifBlank { "Android device" })
        DataRow("Android", Build.VERSION.RELEASE ?: "Unknown")
        DataRow(
            "System Core",
            state.coreStatus,
            if (state.coreTone == Tone.ERROR) Astrava.Danger else Astrava.White
        )
    }
}
