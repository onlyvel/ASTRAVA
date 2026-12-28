package dev.astrava.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

internal enum class NavGroup(val label: String) { PLAY("PLAY"), TOOLS("TOOLS"), SYSTEM("SYSTEM") }

internal enum class AstravaSection(
    val title: String,
    val shortTitle: String,
    val icon: ImageVector,
    val activeIcon: ImageVector,
    val group: NavGroup,
    val summary: String,
    val enabled: Boolean = true
) {
    HOME("Home", "Home", AstravaIcons.Home, AstravaIcons.HomeFill, NavGroup.PLAY, "Launch the game"),
    GAME_HOST("Game Host", "Host", AstravaIcons.Cube, AstravaIcons.CubeFill, NavGroup.PLAY, "In-app play status"),
    LAUNCHER("Launcher", "Launcher", AstravaIcons.Projects, AstravaIcons.ProjectsFill, NavGroup.PLAY, "Projects and sessions"),
    RESOURCES("Resources", "Resources", AstravaIcons.Resources, AstravaIcons.ResourcesFill, NavGroup.PLAY, "Your pack library"),
    WORLDS("Worlds", "Worlds", AstravaIcons.Globe, AstravaIcons.GlobeFill, NavGroup.PLAY, "Exported worlds"),
    MODS("Mod Manager", "Mods", AstravaIcons.Mods, AstravaIcons.ModsFill, NavGroup.TOOLS, "Mod support status"),
    PERFORMANCE("Performance", "Device", AstravaIcons.Performance, AstravaIcons.PerformanceFill, NavGroup.TOOLS, "Memory, storage, hardware"),
    OVERLAY("Overlay", "Overlay", AstravaIcons.Overlay, AstravaIcons.OverlayFill, NavGroup.TOOLS, "In-game controls status"),
    MCP("MCP Connectors", "MCP", AstravaIcons.Connectors, AstravaIcons.ConnectorsFill, NavGroup.TOOLS, "External tool links"),
    SOCIAL("Social", "Social", AstravaIcons.Social, AstravaIcons.SocialFill, NavGroup.SYSTEM, "Not available yet", enabled = false),
    SETTINGS("Settings", "Settings", AstravaIcons.Settings, AstravaIcons.SettingsFill, NavGroup.SYSTEM, "Animation and haptics"),
    ABOUT("About", "About", AstravaIcons.About, AstravaIcons.AboutFill, NavGroup.SYSTEM, "Build and licences")
}

/** Destinations that stay on the narrow rail; the rest open from "More". */
private val PrimarySections = listOf(
    AstravaSection.HOME,
    AstravaSection.GAME_HOST,
    AstravaSection.LAUNCHER,
    AstravaSection.RESOURCES,
    AstravaSection.WORLDS
)

/** Midnight backdrop: one soft light above, a faint silver one below, darkened corners. */
internal fun Modifier.astravaBackdrop(): Modifier = drawWithCache {
    val upper = Brush.radialGradient(
        listOf(Color(0xFF1C2B43).copy(alpha = 0.8f), Color.Transparent),
        center = Offset(size.width * 0.68f, 0f),
        radius = size.width * 0.55f
    )
    val lower = Brush.radialGradient(
        listOf(Astrava.Silver.copy(alpha = 0.05f), Color.Transparent),
        center = Offset(size.width * 0.12f, size.height),
        radius = size.width * 0.38f
    )
    val vignette = Brush.radialGradient(
        0.55f to Color.Transparent,
        1f to Color.Black.copy(alpha = 0.32f),
        center = Offset(size.width / 2f, size.height / 2f),
        radius = size.width * 0.66f
    )
    onDrawBehind {
        drawRect(Astrava.Midnight)
        drawRect(upper)
        drawRect(lower)
        drawRect(vignette)
    }
}

/**
 * Full-height navigation rail on the screen edge. [compact] turns it into a
 * narrow icon rail that never scrolls: the main destinations plus "More".
 */
@Composable
internal fun Sidebar(selected: AstravaSection, compact: Boolean, onSelect: (AstravaSection) -> Unit) {
    // The icon rail widens with large system text so its labels stay whole.
    val textScale = LocalDensity.current.fontScale.coerceIn(1f, 1.2f)
    var showMore by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier.fillMaxHeight()
            .background(Astrava.Rail)
            .drawBehind {
                val stroke = 1.dp.toPx()
                drawRect(Astrava.Hairline, Offset(size.width - stroke, 0f), Size(stroke, size.height))
            }
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)
            )
            .width(if (compact) 80.dp * textScale else 208.dp)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (compact) {
            val inMore = selected !in PrimarySections
            val index = if (inMore) PrimarySections.size else PrimarySections.indexOf(selected)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val slot = minOf(maxHeight / (PrimarySections.size + 1), 68.dp)
                SelectionMarker(index, slot)
                Column {
                    PrimarySections.forEach { section ->
                        RailItem(
                            if (section == selected) section.activeIcon else section.icon,
                            section.shortTitle, section == selected, slot
                        ) { onSelect(section) }
                    }
                    RailItem(
                        if (inMore) selected.activeIcon else AstravaIcons.Mods,
                        if (inMore) selected.shortTitle else "More", inMore, slot
                    ) { showMore = true }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                AstravaEmblem(40.dp, description = null)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("ASTRA", color = Astrava.White, style = MaterialTheme.typography.titleLarge)
                    Text("LAUNCHER", color = Astrava.TextSecondary, style = MaterialTheme.typography.labelSmall)
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                AstravaSection.values().toList().groupBy { it.group }.entries.forEach { (group, sections) ->
                    Text(
                        group.label,
                        modifier = Modifier.padding(start = 18.dp, top = 12.dp, bottom = 4.dp),
                        color = Astrava.TextSecondary,
                        style = MaterialTheme.typography.labelSmall
                    )
                    sections.forEach { section ->
                        WideItem(section, section == selected) { onSelect(section) }
                    }
                }
            }
            Text(
                "Local profile  ·  v${BuildConfig.VERSION_NAME}",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                color = Astrava.TextSecondary,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    if (showMore) {
        MorePanel(
            selected,
            onSelect = {
                showMore = false
                onSelect(it)
            },
            onDismiss = { showMore = false }
        )
    }
}

/** The lit slot that slides to the current destination. */
@Composable
private fun SelectionMarker(index: Int, slot: Dp) {
    val top by animateDpAsState(slot * index, spring(dampingRatio = 0.7f, stiffness = 420f), label = "marker")
    Box(
        Modifier.offset(y = top).fillMaxWidth().height(slot).padding(vertical = 2.dp)
            .background(
                Brush.horizontalGradient(
                    listOf(Astrava.Silver.copy(alpha = 0.22f), Astrava.Silver.copy(alpha = 0.03f))
                )
            )
            .drawBehind { drawRect(Astrava.Silver, size = Size(3.dp.toPx(), size.height)) }
    )
}

@Composable
private fun RailItem(icon: ImageVector, label: String, active: Boolean, slot: Dp, onClick: () -> Unit) {
    val tick = rememberTapFeedback()
    val color by animateColorAsState(
        if (active) Astrava.White else Astrava.TextSecondary, tween(160), label = "railColor"
    )
    val scale by animateFloatAsState(if (active) 1.12f else 1f, spring(dampingRatio = 0.45f), label = "railScale")
    Column(
        Modifier.fillMaxWidth().height(slot)
            .selectable(selected = active, role = Role.Tab) {
                tick()
                onClick()
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            icon, contentDescription = null, tint = color,
            modifier = Modifier.size(24.dp).graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
        )
        Spacer(Modifier.height(3.dp))
        Text(label, color = color, style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun WideItem(section: AstravaSection, active: Boolean, onClick: () -> Unit) {
    val tick = rememberTapFeedback()
    val content by animateColorAsState(
        when {
            active -> Astrava.White
            section.enabled -> Astrava.TextSecondary
            else -> Astrava.TextSecondary.copy(alpha = 0.45f)
        },
        tween(160), label = "navContent"
    )
    val glow by animateColorAsState(
        if (active) Astrava.Silver.copy(alpha = 0.2f) else Color.Transparent, tween(160), label = "navGlow"
    )
    Row(
        Modifier.fillMaxWidth().heightIn(min = Astrava.TouchTarget)
            .background(Brush.horizontalGradient(listOf(glow, Color.Transparent)))
            .drawBehind { if (active) drawRect(Astrava.Silver, size = Size(3.dp.toPx(), size.height)) }
            .selectable(selected = active, enabled = section.enabled, role = Role.Tab) {
                tick()
                onClick()
            }
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (active) section.activeIcon else section.icon,
            contentDescription = null, tint = content, modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(14.dp))
        Text(
            section.title,
            modifier = Modifier.weight(1f),
            color = content,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!section.enabled) {
            Text("SOON", color = content, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** The remaining destinations as large tiles. */
@Composable
private fun MorePanel(selected: AstravaSection, onSelect: (AstravaSection) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(horizontal = 24.dp, vertical = 12.dp).widthIn(max = 620.dp).fillMaxWidth()
                .entrance()
                .astravaPanel()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SectionHeading("More") }
                IconAction(AstravaIcons.Close, "Close", onDismiss)
            }
            AstravaSection.values().filter { it !in PrimarySections }.chunked(4).forEach { row ->
                Row(
                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    row.forEach { section ->
                        Tappable(
                            onClick = { onSelect(section) },
                            modifier = Modifier.weight(1f).fillMaxHeight().heightIn(min = 88.dp),
                            enabled = section.enabled,
                            borderColor = if (section == selected) Astrava.Silver else Astrava.Line
                        ) {
                            val alpha = if (section.enabled) 1f else 0.45f
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Icon(
                                    if (section == selected) section.activeIcon else section.icon,
                                    contentDescription = null,
                                    tint = Astrava.Silver.copy(alpha = alpha),
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(section.title, color = Astrava.White.copy(alpha = alpha),
                                    style = MaterialTheme.typography.titleSmall, maxLines = 2,
                                    overflow = TextOverflow.Ellipsis)
                                Text(section.summary, color = Astrava.TextSecondary.copy(alpha = alpha),
                                    style = MaterialTheme.typography.bodySmall, maxLines = 3)
                            }
                        }
                    }
                    // Keeps the tiles of a short last row the same width.
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
