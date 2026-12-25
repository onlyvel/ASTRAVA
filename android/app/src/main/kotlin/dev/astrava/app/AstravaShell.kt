package dev.astrava.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

internal enum class AstravaSection(
    val title: String,
    val shortTitle: String,
    val icon: ImageVector,
    val enabled: Boolean = true
) {
    HOME("Home", "Home", AstravaIcons.Home),
    LAUNCHER("Launcher", "Launcher", AstravaIcons.Projects),
    RESOURCES("Resource Manager", "Resources", AstravaIcons.Resources),
    MODS("Mod Manager", "Mods", AstravaIcons.Mods),
    PERFORMANCE("Performance Center", "Perf.", AstravaIcons.Performance),
    OVERLAY("Overlay", "Overlay", AstravaIcons.Overlay),
    MCP("MCP Connectors", "MCP", AstravaIcons.Connectors),
    SOCIAL("Social", "Social", AstravaIcons.Social, enabled = false),
    SETTINGS("Settings", "Settings", AstravaIcons.Settings),
    ABOUT("About ASTRAVA", "About", AstravaIcons.About)
}

/** [compact] turns the sidebar into a narrow icon rail for small landscape screens. */
@Composable
internal fun Sidebar(selected: AstravaSection, compact: Boolean, onSelect: (AstravaSection) -> Unit) {
    Column(
        Modifier.width(if (compact) 80.dp else 208.dp).fillMaxHeight()
            .astravaPanel()
            .padding(horizontal = if (compact) 6.dp else 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (compact) {
            AstravaEmblem(36.dp)
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                AstravaEmblem(38.dp)
                Spacer(Modifier.width(10.dp))
                Column {
                    Text("ASTRAVA", color = Astrava.White, style = MaterialTheme.typography.titleMedium)
                    Text("LAUNCHER", color = Astrava.Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            AstravaSection.values().forEach { section ->
                NavigationItem(section, section == selected, compact) { onSelect(section) }
            }
        }
        if (!compact) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(Astrava.Line))
            Column(Modifier.fillMaxWidth().padding(start = 8.dp, top = 8.dp)) {
                Text("Local profile", color = Astrava.White, style = MaterialTheme.typography.labelMedium)
                Text(
                    "ASTRAVA · v${BuildConfig.VERSION_NAME}",
                    color = Astrava.Muted,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun NavigationItem(section: AstravaSection, active: Boolean, compact: Boolean, onClick: () -> Unit) {
    val content = when {
        active -> Astrava.White
        section.enabled -> Astrava.Silver
        else -> Astrava.Muted.copy(alpha = 0.6f)
    }
    val fill = if (active) {
        Brush.horizontalGradient(listOf(Astrava.Selected, Astrava.Raised))
    } else {
        Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
    }
    val container = Modifier.fillMaxWidth()
        .heightIn(min = if (compact) 52.dp else Astrava.TouchTarget)
        .clip(Astrava.ControlShape)
        .background(fill)
        .border(1.dp, if (active) Astrava.LineBright else Color.Transparent, Astrava.ControlShape)
        .selectable(selected = active, enabled = section.enabled, role = Role.Tab, onClick = onClick)

    if (compact) {
        Column(
            container.padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
        ) {
            Icon(section.icon, contentDescription = null, tint = content, modifier = Modifier.size(20.dp))
            Text(section.shortTitle, color = content, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    } else {
        Row(container.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.width(3.dp).height(18.dp).clip(Astrava.ControlShape)
                    .background(if (active) Astrava.Silver else Color.Transparent)
            )
            Spacer(Modifier.width(8.dp))
            Icon(section.icon, contentDescription = null, tint = content, modifier = Modifier.size(19.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                section.title,
                modifier = Modifier.weight(1f),
                color = content,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!section.enabled) {
                Text("SOON", color = content, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
internal fun TopBar(title: String, coreStatus: String, coreTone: Tone) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).astravaPanel()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            modifier = Modifier.weight(1f),
            color = Astrava.White,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.width(Astrava.Gap))
        StatusChip(coreStatus, coreTone, Modifier.widthIn(max = 340.dp))
    }
}
