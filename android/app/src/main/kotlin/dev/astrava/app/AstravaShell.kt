package dev.astrava.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.draw.clip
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

/** Midnight backdrop with two soft light sources. Built once per size. */
internal fun Modifier.astravaBackdrop(): Modifier = drawWithCache {
    val upper = Brush.radialGradient(
        listOf(Color(0xFF1C2B43).copy(alpha = 0.75f), Color.Transparent),
        center = Offset(size.width * 0.72f, 0f),
        radius = size.width * 0.55f
    )
    val lower = Brush.radialGradient(
        listOf(Astrava.Silver.copy(alpha = 0.06f), Color.Transparent),
        center = Offset(0f, size.height),
        radius = size.width * 0.4f
    )
    onDrawBehind {
        drawRect(Astrava.Midnight)
        drawRect(upper)
        drawRect(lower)
    }
}

/** [compact] turns the sidebar into a narrow icon rail for small landscape screens. */
@Composable
internal fun Sidebar(selected: AstravaSection, compact: Boolean, onSelect: (AstravaSection) -> Unit) {
    val scroll = rememberScrollState()
    // The icon rail widens with large system text so its labels stay whole.
    val textScale = LocalDensity.current.fontScale.coerceIn(1f, 1.2f)
    Column(
        Modifier.width(if (compact) 78.dp * textScale else 214.dp).fillMaxHeight()
            .astravaPanel()
            .padding(horizontal = if (compact) 5.dp else 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (compact) {
            AstravaEmblem(38.dp)
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                AstravaEmblem(44.dp)
                Spacer(Modifier.width(11.dp))
                Column {
                    Text("ASTRA", color = Astrava.White, style = MaterialTheme.typography.titleLarge)
                    Text("LAUNCHER", color = Astrava.TextSecondary, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(
            Modifier.fillMaxWidth().height(1.dp).background(
                Brush.horizontalGradient(listOf(Color.Transparent, Astrava.LineBright, Color.Transparent))
            )
        )
        Spacer(Modifier.height(6.dp))
        Column(
            Modifier.weight(1f).fillMaxWidth()
                // Soft fades over cut-off edges show that the list continues.
                .drawWithContent {
                    drawContent()
                    val fade = 28.dp.toPx()
                    if (scroll.canScrollBackward) {
                        drawRect(
                            Brush.verticalGradient(
                                listOf(Astrava.Surface, Color.Transparent),
                                startY = 0f,
                                endY = fade
                            ),
                            size = Size(size.width, fade)
                        )
                    }
                    if (scroll.canScrollForward) {
                        drawRect(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Astrava.Surface),
                                startY = size.height - fade,
                                endY = size.height
                            ),
                            topLeft = Offset(0f, size.height - fade),
                            size = Size(size.width, fade)
                        )
                    }
                }
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            AstravaSection.values().toList().groupBy { it.group }.forEach { (group, sections) ->
                if (!compact) {
                    Text(
                        group.label,
                        modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 2.dp),
                        color = Astrava.TextSecondary.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                sections.forEach { section ->
                    NavigationItem(section, section == selected, compact) { onSelect(section) }
                }
            }
        }
        // Signals that more destinations are below on short screens. The row keeps
        // its height either way, so showing it never resizes the list above.
        if (compact) {
            Text(
                if (scroll.canScrollForward) "▾ MORE" else " ",
                modifier = Modifier.padding(top = 2.dp),
                color = Astrava.Silver,
                style = MaterialTheme.typography.labelSmall
            )
        }
        if (!compact) {
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp).clip(Astrava.ItemShape)
                    .background(Astrava.Midnight.copy(alpha = 0.6f))
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(AstravaIcons.Person, contentDescription = null, tint = Astrava.Silver, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(9.dp))
                Column {
                    Text("Local profile", color = Astrava.White, style = MaterialTheme.typography.labelMedium)
                    Text("v${BuildConfig.VERSION_NAME}", color = Astrava.TextSecondary,
                        style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NavigationItem(section: AstravaSection, active: Boolean, compact: Boolean, onClick: () -> Unit) {
    val requester = remember { BringIntoViewRequester() }
    var itemSize by remember { mutableStateOf(IntSize.Zero) }
    // Scroll the selected item fully clear of the edge fades.
    val clearance = with(LocalDensity.current) { 28.dp.toPx() }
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
    val fillStart by animateColorAsState(
        if (active) Color(0xFF2A3D5C) else Color.Transparent, tween(160), label = "navStart"
    )
    val fillEnd by animateColorAsState(
        if (active) Astrava.Elevated else Color.Transparent, tween(160), label = "navEnd"
    )
    val container = Modifier.fillMaxWidth()
        .bringIntoViewRequester(requester)
        .onSizeChanged { itemSize = it }
        .heightIn(min = if (compact) 48.dp else Astrava.TouchTarget)
        .clip(Astrava.ItemShape)
        .background(Brush.horizontalGradient(listOf(fillStart, fillEnd)))
        .border(1.dp, if (active) Astrava.LineBright else Color.Transparent, Astrava.ItemShape)
        .selectable(selected = active, enabled = section.enabled, role = Role.Tab, onClick = onClick)

    Box(container, contentAlignment = Alignment.CenterStart) {
        if (active) {
            Box(Modifier.width(3.dp).height(26.dp).background(Astrava.SilverFill))
        }
        if (compact) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(section.icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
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
                Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(section.icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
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

@Composable
internal fun TopBar(title: String, coreStatus: String, coreTone: Tone) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 28.dp).padding(horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("ASTRA", color = Astrava.TextSecondary, style = MaterialTheme.typography.labelSmall)
        Text("  /  ", color = Astrava.LineBright, style = MaterialTheme.typography.labelSmall)
        Text(
            title.uppercase(),
            modifier = Modifier.weight(1f),
            color = Astrava.White,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(Astrava.Gap))
        StatusChip(coreStatus, coreTone, Modifier.widthIn(max = 340.dp))
    }
}
