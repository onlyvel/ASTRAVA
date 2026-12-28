package dev.astrava.app

import android.os.Build
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.astrava.platform.MinecraftIntegration

internal data class DashboardState(
    val coreStatus: String,
    val coreTone: Tone,
    val minecraft: MinecraftIntegration.Status,
    val launchNotice: Notice,
    val projectCount: Int?,
    val activeProjectName: String?,
    val resourceCount: Int?,
    val enabledResourceCount: Int?
)

/**
 * One stage and one status strip. The stage takes whatever height the strip
 * leaves, and grows past it (scrolling the page) when its content needs more,
 * so nothing is ever clipped. Narrow screens and large text fold the strip.
 */
@Composable
internal fun HomeDashboard(state: DashboardState, onLaunch: () -> Unit, onNavigate: (AstravaSection) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val scale = LocalDensity.current.fontScale
        val folded = maxWidth / scale < 440.dp
        val stripHeight = 66.dp * scale.coerceAtLeast(1f)
        val stageHeight = if (folded) {
            (maxHeight * 0.72f).coerceAtLeast(236.dp)
        } else {
            (maxHeight - stripHeight - Astrava.Gap).coerceAtLeast(236.dp)
        }
        val width = maxWidth
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Astrava.Gap)
        ) {
            Stage(state, onLaunch, stageHeight, width / scale)
            StatusStrip(state, onNavigate, folded)
        }
    }
}

@Composable
private fun Stage(state: DashboardState, onLaunch: () -> Unit, height: Dp, textWidth: Dp) {
    val roomy = height >= 320.dp && textWidth >= 620.dp
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)

    Box(
        Modifier.fillMaxWidth().heightIn(min = height)
            .clip(Astrava.PanelShape)
            .border(1.dp, Astrava.Edge, Astrava.PanelShape)
    ) {
        HeroScene(
            reservedStart = (if (roomy) 370.dp else 318.dp) * scale,
            modifier = Modifier.matchParentSize()
        )

        Column(
            Modifier.fillMaxWidth().heightIn(min = height)
                .padding(horizontal = if (roomy) 32.dp else 18.dp, vertical = if (roomy) 24.dp else 14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Slash()
                    Spacer(Modifier.width(8.dp))
                    Text("MINECRAFT BEDROCK", color = Astrava.Silver, style = MaterialTheme.typography.labelSmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(12.dp))
                StatusChip(state.coreStatus, state.coreTone, Modifier.widthIn(max = 280.dp))
            }

            Column(Modifier.padding(top = 8.dp)) {
                Column(Modifier.entrance(0).semantics(mergeDescendants = true) { heading() }) {
                    Text(
                        "ASTRA",
                        color = Astrava.White,
                        style = if (roomy) MaterialTheme.typography.displayLarge
                        else MaterialTheme.typography.displaySmall,
                        maxLines = 1
                    )
                    Text(
                        "LAUNCHER",
                        color = Astrava.Silver,
                        style = MaterialTheme.typography.labelLarge.copy(
                            letterSpacing = MaterialTheme.typography.labelLarge.letterSpacing * 6
                        ),
                        maxLines = 1
                    )
                }
                Spacer(Modifier.height(if (roomy) 14.dp else 6.dp))
                Column(Modifier.entrance(1)) {
                    StatusChip(
                        listOfNotNull(
                            state.minecraft.state.label(),
                            state.minecraft.versionName,
                            state.minecraft.architecture
                        ).joinToString("  ·  "),
                        state.minecraft.state.tone()
                    )
                    LaunchMessage(state)
                }
                Spacer(Modifier.height(if (roomy) 14.dp else 8.dp))
                Box(Modifier.entrance(2)) {
                    LaunchButton(
                        busy = state.launchNotice.tone == Tone.PROGRESS,
                        minecraft = state.minecraft,
                        onClick = onLaunch
                    )
                }
            }
        }
    }
}

/** Says something only when there is something to say: a problem or a result. */
@Composable
private fun LaunchMessage(state: DashboardState) {
    val notice = state.launchNotice
    // While nothing has happened yet, say what is blocking the launch.
    val blocked = state.minecraft.state != MinecraftIntegration.State.INSTALLED && notice.tone == Tone.NEUTRAL
    val message = when {
        blocked -> state.minecraft.detail
        notice.tone != Tone.NEUTRAL -> notice.text
        else -> return
    }
    Text(
        message,
        modifier = Modifier.widthIn(max = 360.dp).padding(top = 2.dp),
        color = if (notice.tone == Tone.ERROR) Astrava.Danger else Astrava.White,
        style = MaterialTheme.typography.bodySmall,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis
    )
}

/** The one primary action of the app: larger than any other control. */
@Composable
private fun LaunchButton(busy: Boolean, minecraft: MinecraftIntegration.Status, onClick: () -> Unit) {
    val installed = minecraft.state == MinecraftIntegration.State.INSTALLED
    val (title, caption) = when {
        installed -> "LAUNCH MINECRAFT" to null
        minecraft.state == MinecraftIntegration.State.NOT_INSTALLED -> "GET MINECRAFT" to "Opens Google Play"
        minecraft.disabled -> "ENABLE MINECRAFT" to "Opens Android app info"
        else -> "CHECK AGAIN" to "Re-reads the installed game"
    }
    val sweep = sweepPosition(enabled = installed && !busy)
    Box(Modifier.border(1.dp, Astrava.Silver.copy(alpha = 0.4f), Astrava.ButtonShape).padding(4.dp)) {
        Tappable(
            onClick = onClick,
            modifier = Modifier.heightIn(min = 56.dp).widthIn(min = 272.dp),
            enabled = !busy,
            shape = Astrava.ButtonShape,
            fill = Astrava.SilverFill,
            pressedFill = Astrava.SilverPressed,
            borderColor = Astrava.White,
            contentAlignment = Alignment.Center
        ) {
            Row(
                Modifier.widthIn(min = 272.dp).width(IntrinsicSize.Max)
                    .heightIn(min = 56.dp).height(IntrinsicSize.Min)
                    .drawWithContent {
                        drawContent()
                        val x = sweep.value * size.width
                        val band = 46.dp.toPx()
                        drawRect(
                            Brush.linearGradient(
                                listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent),
                                start = Offset(x - band, 0f),
                                end = Offset(x + band, size.height)
                            )
                        )
                    },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.padding(start = 22.dp, end = 18.dp, top = 8.dp, bottom = 8.dp)) {
                    Text(title, color = Astrava.Midnight, style = MaterialTheme.typography.headlineSmall)
                    if (caption != null) {
                        Text(caption, color = Astrava.Elevated, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(Modifier.weight(1f))
                Box(
                    Modifier.fillMaxHeight().width(56.dp).background(Astrava.Midnight),
                    contentAlignment = Alignment.Center
                ) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(22.dp), color = Astrava.White, strokeWidth = 2.dp)
                    } else {
                        Icon(
                            when {
                                installed -> AstravaIcons.Play
                                minecraft.state == MinecraftIntegration.State.NOT_INSTALLED -> AstravaIcons.External
                                minecraft.disabled -> AstravaIcons.External
                                else -> AstravaIcons.Refresh
                            },
                            contentDescription = null, tint = Astrava.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}

/** Position of the highlight as a fraction of the button; off the button most of the time. */
@Composable
private fun sweepPosition(enabled: Boolean): State<Float> {
    if (!enabled || !motionEnabled()) return remember { mutableStateOf(-1f) }
    return rememberInfiniteTransition(label = "sweep").animateFloat(
        initialValue = -0.4f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = 4200
                -0.4f at 0
                -0.4f at 3100
                1.4f at 4200
            }
        ),
        label = "sweepPosition"
    )
}

private data class StripCell(
    val label: String,
    val value: String,
    val detail: String,
    val destination: AstravaSection,
    val icon: ImageVector
)

/** What the player has here, in one ruled strip; each cell opens its page. */
@Composable
private fun StatusStrip(state: DashboardState, onNavigate: (AstravaSection) -> Unit, folded: Boolean) {
    val cells = listOf(
        StripCell(
            "Project",
            state.activeProjectName ?: "No session open",
            state.projectCount?.let { plural(it, "project") } ?: "Unavailable",
            AstravaSection.LAUNCHER,
            AstravaIcons.Projects
        ),
        StripCell(
            "Resources",
            state.resourceCount?.let { plural(it, "pack") } ?: "Unavailable",
            state.enabledResourceCount?.let { "$it enabled" } ?: "Unavailable",
            AstravaSection.RESOURCES,
            AstravaIcons.Resources
        ),
        StripCell(
            "Device",
            Build.MODEL.ifBlank { "Android device" },
            "Android ${Build.VERSION.RELEASE}",
            AstravaSection.PERFORMANCE,
            AstravaIcons.Phone
        ),
        StripCell("Game host", "In-app play", "Not available", AstravaSection.GAME_HOST, AstravaIcons.Cube)
    )
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.entrance(3).fillMaxWidth()) {
    // Narrow cells keep the words and give up the two decorative icons.
    val tight = maxWidth / (if (folded) 2 else cells.size) / fontScale < 160.dp
    Column(Modifier.fillMaxWidth().astravaPanel()) {
        cells.chunked(if (folded) 2 else cells.size).forEachIndexed { rowIndex, row ->
            if (rowIndex > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Astrava.Hairline))
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                row.forEachIndexed { index, cell ->
                    if (index > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(Astrava.Hairline))
                    StripButton(cell, tight, Modifier.weight(1f).fillMaxHeight()) { onNavigate(cell.destination) }
                }
            }
        }
    }
    }
}

@Composable
private fun StripButton(cell: StripCell, tight: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Tappable(
        onClick = onClick,
        modifier = modifier.heightIn(min = 68.dp),
        shape = Astrava.ChipShape,
        fill = SolidColor(Color.Transparent),
        pressedFill = SolidColor(Astrava.Secondary),
        borderColor = Color.Transparent
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = if (tight) 9.dp else 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!tight) {
                    Icon(cell.icon, contentDescription = null, tint = Astrava.Silver, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                }
                Text(cell.label.uppercase(), modifier = Modifier.weight(1f), color = Astrava.Silver,
                    style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!tight) {
                    Icon(AstravaIcons.Chevron, contentDescription = null, tint = Astrava.TextSecondary,
                        modifier = Modifier.size(12.dp))
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(cell.value, color = Astrava.White, style = MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(cell.detail, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun plural(count: Int, noun: String): String = "$count $noun${if (count == 1) "" else "s"}"

internal fun MinecraftIntegration.State.label(): String = when (this) {
    MinecraftIntegration.State.INSTALLED -> "Installed"
    MinecraftIntegration.State.NOT_INSTALLED -> "Not installed"
    MinecraftIntegration.State.UNSUPPORTED -> "Unsupported"
    MinecraftIntegration.State.ERROR -> "Error"
}

internal fun MinecraftIntegration.State.tone(): Tone =
    if (this == MinecraftIntegration.State.INSTALLED) Tone.SUCCESS else Tone.ERROR
