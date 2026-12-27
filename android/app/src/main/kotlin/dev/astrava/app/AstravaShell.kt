package dev.astrava.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

internal enum class NavGroup(val label: String) { PLAY("PLAY"), TOOLS("TOOLS"), SYSTEM("SYSTEM") }

internal enum class AstravaSection(
    val title: String,
    val shortTitle: String,
    val icon: ImageVector,
    val group: NavGroup,
    val enabled: Boolean = true
) {
    HOME("Home", "Home", AstravaIcons.Home, NavGroup.PLAY),
    GAME_HOST("Game Host", "Host", AstravaIcons.Play, NavGroup.PLAY),
    LAUNCHER("Launcher", "Launcher", AstravaIcons.Projects, NavGroup.PLAY),
    RESOURCES("Resources", "Resources", AstravaIcons.Resources, NavGroup.PLAY),
    MODS("Mod Manager", "Mods", AstravaIcons.Mods, NavGroup.TOOLS),
    PERFORMANCE("Performance", "Device", AstravaIcons.Performance, NavGroup.TOOLS),
    OVERLAY("Overlay", "Overlay", AstravaIcons.Overlay, NavGroup.TOOLS),
    MCP("MCP Connectors", "MCP", AstravaIcons.Connectors, NavGroup.TOOLS),
    SOCIAL("Social", "Social", AstravaIcons.Social, NavGroup.SYSTEM, enabled = false),
    SETTINGS("Settings", "Settings", AstravaIcons.Settings, NavGroup.SYSTEM),
    ABOUT("About", "About", AstravaIcons.About, NavGroup.SYSTEM)
}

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
 * narrow icon rail for small landscape screens.
 */
@Composable
internal fun Sidebar(selected: AstravaSection, compact: Boolean, onSelect: (AstravaSection) -> Unit) {
    val scroll = rememberScrollState()
    // The icon rail widens with large system text so its labels stay whole.
    val textScale = LocalDensity.current.fontScale.coerceIn(1f, 1.2f)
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
            .width(if (compact) 80.dp * textScale else 204.dp)
            .padding(top = 10.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (compact) {
            AstravaEmblem(40.dp)
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                AstravaEmblem(40.dp, description = null)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("ASTRA", color = Astrava.White, style = MaterialTheme.typography.titleLarge)
                    Text("LAUNCHER", color = Astrava.TextSecondary, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Column(
            Modifier.weight(1f).fillMaxWidth()
                // Soft fades over cut-off edges show that the list continues.
                .drawWithContent {
                    drawContent()
                    val fade = 24.dp.toPx()
                    if (scroll.canScrollBackward) {
                        drawRect(
                            Brush.verticalGradient(listOf(Astrava.Rail, Color.Transparent), startY = 0f, endY = fade),
                            size = Size(size.width, fade)
                        )
                    }
                    if (scroll.canScrollForward) {
                        drawRect(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Astrava.Rail),
                                startY = size.height - fade,
                                endY = size.height
                            ),
                            topLeft = Offset(0f, size.height - fade),
                            size = Size(size.width, fade)
                        )
                    }
                }
                .verticalScroll(scroll)
        ) {
            AstravaSection.values().toList().groupBy { it.group }.entries.forEachIndexed { index, (group, sections) ->
                if (compact) {
                    if (index > 0) {
                        Box(
                            Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 5.dp)
                                .height(1.dp).background(Astrava.Hairline)
                        )
                    }
                } else {
                    Text(
                        group.label,
                        modifier = Modifier.padding(start = 16.dp, top = if (index > 0) 12.dp else 2.dp, bottom = 4.dp),
                        color = Astrava.TextSecondary,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                sections.forEach { section ->
                    NavigationItem(section, section == selected, compact) { onSelect(section) }
                }
            }
        }
        if (compact) {
            // Says that more destinations are below. It keeps its height either way,
            // so showing it never resizes the list above.
            Icon(
                AstravaIcons.ChevronDown,
                contentDescription = null,
                tint = if (scroll.canScrollForward) Astrava.Silver else Color.Transparent,
                modifier = Modifier.size(16.dp)
            )
        } else {
            Text(
                "Local profile  ·  v${BuildConfig.VERSION_NAME}",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                color = Astrava.TextSecondary,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NavigationItem(section: AstravaSection, active: Boolean, compact: Boolean, onClick: () -> Unit) {
    val requester = remember { BringIntoViewRequester() }
    var itemSize by remember { mutableStateOf(IntSize.Zero) }
    // Scroll the selected item fully clear of the edge fades.
    val clearance = with(LocalDensity.current) { 24.dp.toPx() }
    LaunchedEffect(active, itemSize) {
        if (active && itemSize != IntSize.Zero) {
            requester.bringIntoView(
                Rect(0f, -clearance, itemSize.width.toFloat(), itemSize.height + clearance)
            )
        }
    }
    val content by animateColorAsState(
        when {
            active -> Astrava.White
            section.enabled -> Astrava.TextSecondary
            else -> Astrava.TextSecondary.copy(alpha = 0.45f)
        },
        tween(160), label = "navContent"
    )
    val glow by animateColorAsState(
        if (active) Astrava.Silver.copy(alpha = 0.16f) else Color.Transparent, tween(160), label = "navGlow"
    )
    val bar by animateColorAsState(
        if (active) Astrava.Silver else Color.Transparent, tween(160), label = "navBar"
    )
    val container = Modifier.fillMaxWidth()
        .bringIntoViewRequester(requester)
        .onSizeChanged { itemSize = it }
        .heightIn(min = if (compact) 52.dp else Astrava.TouchTarget)
        .background(Brush.horizontalGradient(listOf(glow, Color.Transparent)))
        .drawBehind { drawRect(bar, size = Size(3.dp.toPx(), size.height)) }
        .selectable(selected = active, enabled = section.enabled, role = Role.Tab, onClick = onClick)

    Box(container, contentAlignment = Alignment.Center) {
        if (compact) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(section.icon, contentDescription = null, tint = content, modifier = Modifier.size(22.dp))
                Text(
                    section.shortTitle,
                    color = content,
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(section.icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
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
    }
}
