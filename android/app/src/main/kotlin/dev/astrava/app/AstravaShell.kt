package dev.astrava.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The five places ASTRA has, and the tool pages that open from Settings
 * ([isTool]); a tool page is not a destination of its own.
 */
internal enum class AstravaSection(
    val title: String,
    val shortTitle: String,
    val icon: ImageVector,
    val activeIcon: ImageVector,
    val summary: String,
    val isTool: Boolean = false
) {
    HOME("Home", "Home", AstravaIcons.Home, AstravaIcons.HomeFill, "Launch the game"),
    RESOURCE_CENTER("Resource Center", "Discover", AstravaIcons.Compass, AstravaIcons.CompassFill,
        "Published projects"),
    CONTENT("Content Manager", "Content", AstravaIcons.Resources, AstravaIcons.ResourcesFill,
        "Your packs and worlds"),
    PROJECTS("Projects", "Projects", AstravaIcons.Projects, AstravaIcons.ProjectsFill, "Publish and organise"),
    SETTINGS("Settings", "Settings", AstravaIcons.Settings, AstravaIcons.SettingsFill, "Preferences and tools"),
    GAME_HOST("Game Host", "Host", AstravaIcons.Cube, AstravaIcons.CubeFill, "Runtime diagnostics", isTool = true),
    PERFORMANCE("Performance", "Device", AstravaIcons.Performance, AstravaIcons.PerformanceFill,
        "Memory, storage, hardware", isTool = true),
    MODS("Mod Manager", "Mods", AstravaIcons.Mods, AstravaIcons.ModsFill, "Mod support status", isTool = true),
    OVERLAY("Overlay", "Overlay", AstravaIcons.Overlay, AstravaIcons.OverlayFill, "In-game controls status",
        isTool = true),
    MCP("MCP Connectors", "MCP", AstravaIcons.Connectors, AstravaIcons.ConnectorsFill, "External tool links",
        isTool = true),
    ABOUT("About", "About", AstravaIcons.About, AstravaIcons.AboutFill, "Build and licences", isTool = true)
}

private val Destinations = AstravaSection.values().filter { !it.isTool }

/** Midnight backdrop: one soft light above, a faint silver one below, darkened corners. */
internal fun Modifier.astravaBackdrop(): Modifier = drawWithCache {
    val upper = Brush.radialGradient(
        listOf(Color(0xFF1C2B43).copy(alpha = 0.7f), Color.Transparent),
        center = Offset(size.width * 0.62f, 0f),
        radius = size.width * 0.55f
    )
    val lower = Brush.radialGradient(
        listOf(Astrava.Silver.copy(alpha = 0.04f), Color.Transparent),
        center = Offset(size.width * 0.12f, size.height),
        radius = size.width * 0.38f
    )
    val vignette = Brush.radialGradient(
        0.55f to Color.Transparent,
        1f to Color.Black.copy(alpha = 0.3f),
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
 * Full-height navigation on the screen edge. [compact] turns it into a narrow
 * icon rail that never scrolls.
 */
@Composable
internal fun Sidebar(selected: AstravaSection, compact: Boolean, onSelect: (AstravaSection) -> Unit) {
    // The icon rail widens with large system text so its labels stay whole.
    val textScale = LocalDensity.current.fontScale.coerceIn(1f, 1.2f)
    // A tool page belongs to Settings.
    val current = if (selected.isTool) AstravaSection.SETTINGS else selected
    Column(
        Modifier.fillMaxHeight()
            .background(Astrava.Deck)
            .drawBehind {
                val stroke = 1.dp.toPx()
                drawRect(Astrava.Hairline, Offset(size.width - stroke, 0f), Size(stroke, size.height))
            }
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)
            )
            .width(if (compact) 76.dp * textScale else 204.dp)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (compact) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // The mark tops the rail where there is height to spare for it.
                val mark = if (maxHeight >= 400.dp) 60.dp else 0.dp
                val slot = minOf((maxHeight - mark) / Destinations.size, 68.dp)
                if (mark > 0.dp) {
                    Box(Modifier.fillMaxWidth().height(mark), contentAlignment = Alignment.Center) {
                        AstravaEmblem(38.dp, description = null)
                    }
                }
                Box(Modifier.padding(top = mark)) {
                    SelectionMarker(Destinations.indexOf(current), slot)
                    Column {
                        Destinations.forEach { section ->
                            RailItem(
                                if (section == current) section.activeIcon else section.icon,
                                section.shortTitle, section == current, slot
                            ) { onSelect(section) }
                        }
                    }
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
                AstravaEmblem(36.dp, description = null)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("ASTRA", color = Astrava.White, style = MaterialTheme.typography.titleLarge)
                    Text("Launcher", color = Astrava.TextSecondary, style = MaterialTheme.typography.labelSmall)
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                Spacer(Modifier.height(10.dp))
                Destinations.forEach { section ->
                    WideItem(section, section == current) { onSelect(section) }
                }
            }
            Text(
                "Version ${BuildConfig.VERSION_NAME}",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                color = Astrava.TextSecondary,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** The plate that slides to the current destination. */
@Composable
private fun SelectionMarker(index: Int, slot: Dp) {
    val top by animateDpAsState(slot * index, spring(dampingRatio = 0.8f, stiffness = 500f), label = "marker")
    Box(
        Modifier.offset(y = top).fillMaxWidth().height(slot)
            .padding(start = 7.dp, end = 5.dp, top = 3.dp, bottom = 3.dp)
            .facetPlate(true)
    )
}

@Composable
private fun RailItem(icon: ImageVector, label: String, active: Boolean, slot: Dp, onClick: () -> Unit) {
    val tick = rememberTapFeedback()
    val color by animateColorAsState(
        if (active) Astrava.White else Astrava.TextSecondary, tween(160), label = "railColor"
    )
    Column(
        Modifier.fillMaxWidth().height(slot)
            .selectable(selected = active, role = Role.Tab) {
                tick()
                onClick()
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(2.dp))
        Text(label, color = color, style = MaterialTheme.typography.labelSmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun WideItem(section: AstravaSection, active: Boolean, onClick: () -> Unit) {
    val tick = rememberTapFeedback()
    val content by animateColorAsState(
        if (active) Astrava.White else Astrava.TextSecondary, tween(160), label = "navContent"
    )
    Box(
        Modifier.fillMaxWidth().heightIn(min = Astrava.TouchTarget)
            .selectable(selected = active, role = Role.Tab) {
                tick()
                onClick()
            }
            .padding(start = 9.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).facetPlate(active)
                .padding(start = 10.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                if (active) section.activeIcon else section.icon,
                contentDescription = null, tint = content, modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                section.title,
                modifier = Modifier.weight(1f),
                color = content,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
