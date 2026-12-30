package dev.astrava.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

internal enum class NavGroup(val label: String) { PLAY("Play"), TOOLS("Tools"), SYSTEM("System") }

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
    GAME_HOST("Game Host", "Host", AstravaIcons.Cube, AstravaIcons.CubeFill, NavGroup.PLAY, "Runtime diagnostics"),
    LAUNCHER("Projects", "Projects", AstravaIcons.Projects, AstravaIcons.ProjectsFill, NavGroup.PLAY, "Projects and sessions"),
    RESOURCES("Library", "Library", AstravaIcons.Resources, AstravaIcons.ResourcesFill, NavGroup.PLAY, "Packs and add-ons"),
    WORLDS("Worlds", "Worlds", AstravaIcons.Globe, AstravaIcons.GlobeFill, NavGroup.PLAY, "Exported worlds"),
    MODS("Mod Manager", "Mods", AstravaIcons.Mods, AstravaIcons.ModsFill, NavGroup.TOOLS, "Mod support status"),
    PERFORMANCE("Performance", "Device", AstravaIcons.Performance, AstravaIcons.PerformanceFill, NavGroup.TOOLS, "Memory, storage, hardware"),
    OVERLAY("Overlay", "Overlay", AstravaIcons.Overlay, AstravaIcons.OverlayFill, NavGroup.TOOLS, "In-game controls status"),
    MCP("MCP Connectors", "MCP", AstravaIcons.Connectors, AstravaIcons.ConnectorsFill, NavGroup.TOOLS, "External tool links"),
    SOCIAL("Social", "Social", AstravaIcons.Social, AstravaIcons.SocialFill, NavGroup.SYSTEM, "Not available yet", enabled = false),
    SETTINGS("Settings", "Settings", AstravaIcons.Settings, AstravaIcons.SettingsFill, NavGroup.SYSTEM, "Animation, storage, log"),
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
 * icon rail that never scrolls: the main destinations plus "More".
 */
@Composable
internal fun Sidebar(selected: AstravaSection, compact: Boolean, onSelect: (AstravaSection) -> Unit) {
    // The icon rail widens with large system text so its labels stay whole.
    val textScale = LocalDensity.current.fontScale.coerceIn(1f, 1.2f)
    var showMore by rememberSaveable { mutableStateOf(false) }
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
            val inMore = selected !in PrimarySections
            val index = if (inMore) PrimarySections.size else PrimarySections.indexOf(selected)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // The mark tops the rail where there is height to spare for it.
                val mark = if (maxHeight >= 440.dp) 60.dp else 0.dp
                val slot = minOf((maxHeight - mark) / (PrimarySections.size + 1), 64.dp)
                if (mark > 0.dp) {
                    Box(Modifier.fillMaxWidth().height(mark), contentAlignment = Alignment.Center) {
                        AstravaEmblem(38.dp, description = null)
                    }
                }
                Column(Modifier.padding(top = mark)) {
                    Box {
                        SelectionMarker(index, slot)
                        Column {
                            PrimarySections.forEach { section ->
                                RailItem(
                                    if (section == selected) section.activeIcon else section.icon,
                                    section.shortTitle, section == selected, slot
                                ) { onSelect(section) }
                            }
                            RailItem(
                                when {
                                    inMore -> selected.activeIcon
                                    else -> AstravaIcons.More
                                },
                                if (inMore) selected.shortTitle else "More", inMore, slot
                            ) { showMore = true }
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
                AstravaSection.values().toList().groupBy { it.group }.entries.forEach { (group, sections) ->
                    Text(
                        group.label,
                        modifier = Modifier.padding(start = 18.dp, top = 14.dp, bottom = 4.dp)
                            .semantics { heading() },
                        color = Astrava.TextSecondary.copy(alpha = 0.75f),
                        style = MaterialTheme.typography.labelSmall
                    )
                    sections.forEach { section ->
                        WideItem(section, section == selected) { onSelect(section) }
                    }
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

/** The plate and facet that slide to the current destination. */
@Composable
private fun SelectionMarker(index: Int, slot: Dp) {
    val top by animateDpAsState(slot * index, spring(dampingRatio = 0.8f, stiffness = 500f), label = "marker")
    Box(
        Modifier.offset(y = top).fillMaxWidth().height(slot)
            .drawBehind {
                drawFacetMark(0f, size.height / 2f, size.height * 0.56f, 3.dp.toPx(), Astrava.Silver)
            }
            .padding(start = 9.dp, end = 7.dp, top = 3.dp, bottom = 3.dp)
            .clip(Astrava.ItemShape)
            .background(Astrava.Secondary)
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
        when {
            active -> Astrava.White
            section.enabled -> Astrava.TextSecondary
            else -> Astrava.TextSecondary.copy(alpha = 0.45f)
        },
        tween(160), label = "navContent"
    )
    val plate by animateColorAsState(
        if (active) Astrava.Secondary else Color.Transparent, tween(160), label = "navPlate"
    )
    Box(
        Modifier.fillMaxWidth().heightIn(min = Astrava.TouchTarget)
            .drawBehind {
                if (active) drawFacetMark(0f, size.height / 2f, size.height * 0.56f, 3.dp.toPx(), Astrava.Silver)
            }
            .selectable(selected = active, enabled = section.enabled, role = Role.Tab) {
                tick()
                onClick()
            }
            .padding(start = 9.dp, end = 8.dp, top = 2.dp, bottom = 2.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(Astrava.ItemShape).background(plate)
                .padding(horizontal = 10.dp),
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
            if (!section.enabled) {
                Text("Soon", color = content, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

/** The remaining destinations, listed in two columns. */
@Composable
private fun MorePanel(selected: AstravaSection, onSelect: (AstravaSection) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(horizontal = 24.dp, vertical = 12.dp).widthIn(max = 520.dp).fillMaxWidth()
                .entrance()
                .astravaPanel()
                .verticalScroll(rememberScrollState())
                .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
        ) {
            Row(Modifier.padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("More", Modifier.weight(1f))
                IconAction(AstravaIcons.Close, "Close", onDismiss)
            }
            AstravaSection.values().filter { it !in PrimarySections }.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { section ->
                        MoreRow(section, section == selected, Modifier.weight(1f)) { onSelect(section) }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun MoreRow(section: AstravaSection, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val tick = rememberTapFeedback()
    val alpha = if (section.enabled) 1f else 0.45f
    Row(
        modifier.heightIn(min = 56.dp)
            .clip(Astrava.ItemShape)
            .background(if (active) Astrava.Secondary else Color.Transparent)
            .drawBehind {
                if (active) drawFacetMark(0f, size.height / 2f, 28.dp.toPx(), 3.dp.toPx(), Astrava.Silver)
            }
            .clickable(enabled = section.enabled, role = Role.Button) {
                tick()
                onClick()
            }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (active) section.activeIcon else section.icon,
            contentDescription = null,
            tint = Astrava.Silver.copy(alpha = alpha),
            modifier = Modifier.size(24.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(section.title, color = Astrava.White.copy(alpha = alpha),
                style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(section.summary, color = Astrava.TextSecondary.copy(alpha = alpha),
                style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
