package dev.astrava.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONObject

/** How each resource kind reported by System Core is presented. */
private enum class PackKind(val key: String, val label: String, val icon: ImageVector) {
    RESOURCE("resource_pack", "Resource pack", AstravaIcons.Resources),
    BEHAVIOR("behavior_pack", "Behaviour pack", AstravaIcons.Code),
    WORLD("world_template", "World template", AstravaIcons.Cube),
    SKIN("skin_pack", "Skin pack", AstravaIcons.Person),
    INTERFACE("font_or_ui", "Font or UI", AstravaIcons.Overlay),
    UNKNOWN("unknown", "Unknown type", AstravaIcons.About);

    companion object {
        fun of(item: JSONObject): PackKind =
            values().firstOrNull { it.key == item.optString("kind") } ?: UNKNOWN
    }
}

@Composable
internal fun ResourceManagerScreen(
    resources: List<JSONObject>,
    loadState: LoadState,
    notice: Notice?,
    onDismissNotice: () -> Unit,
    onImport: () -> Unit,
    onRefresh: () -> Unit
) {
    val importing = notice?.tone == Tone.PROGRESS

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader(AstravaIcons.Resources, "Resource Library", "Packs are stored privately in ASTRA, separate from Minecraft.") {
            IconAction(AstravaIcons.Refresh, "Refresh library", onRefresh, enabled = loadState != LoadState.Loading)
            PrimaryButton("IMPORT PACK", onImport, icon = AstravaIcons.Import, busy = importing)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val twoPane = maxWidth >= 600.dp
            val paneHeight = maxOf(maxHeight, 220.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
                LazyColumn(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (notice != null) {
                        item(key = "notice") { NoticeBanner(notice, onDismissNotice) }
                    }
                    if (loadState is LoadState.Failed && resources.isNotEmpty()) {
                        item(key = "stale") { NoticeBanner(Notice(loadState.message, Tone.ERROR)) }
                    }
                    if (resources.isEmpty()) {
                        item(key = "state") {
                            LibraryState(loadState, importing, onImport, onRefresh,
                                Modifier.fillParentMaxWidth().heightIn(min = paneHeight))
                        }
                    } else {
                        itemsIndexed(
                            resources,
                            key = { index, item -> item.optString("id").ifBlank { "pack-$index" } }
                        ) { _, item -> PackRow(item) }
                    }
                }
                if (twoPane) {
                    SummaryPanel(resources, Modifier.width(236.dp).fillMaxHeight())
                }
            }
        }
    }
}

@Composable
private fun LibraryState(
    loadState: LoadState,
    importing: Boolean,
    onImport: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier
) {
    when (loadState) {
        LoadState.Loading -> StateView(
            "Loading resources", "Reading your pack library.", modifier, tone = Tone.PROGRESS
        )
        is LoadState.Failed -> StateView(
            "Resources unavailable", loadState.message, modifier,
            icon = AstravaIcons.Alert, tone = Tone.ERROR
        ) { SecondaryButton("TRY AGAIN", onRefresh, icon = AstravaIcons.Refresh) }
        LoadState.Ready -> StateView(
            "Your library is empty",
            "Choose a .mcpack file. ASTRAVA checks its manifest and keeps a private ASTRA-only copy.",
            modifier, icon = AstravaIcons.Import
        ) { PrimaryButton("CHOOSE A PACK", onImport, icon = AstravaIcons.Import, busy = importing) }
    }
}

@Composable
private fun SummaryPanel(resources: List<JSONObject>, modifier: Modifier) {
    Column(
        modifier.astravaPanel().verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatBlock(resources.size.toString(), "Packs", Modifier.weight(1f))
            StatBlock(resources.count { it.optBoolean("enabled") }.toString(), "Enabled", Modifier.weight(1f))
        }
        if (resources.isNotEmpty()) {
            Text("BY TYPE", color = Astrava.TextSecondary, style = MaterialTheme.typography.labelSmall)
            resources.groupingBy { PackKind.of(it) }.eachCount().forEach { (kind, count) ->
                DataRow(kind.label, count.toString())
                Meter(count.toFloat() / resources.size)
            }
        }
        Text("IMPORT RULES", color = Astrava.TextSecondary, style = MaterialTheme.typography.labelSmall)
        DataRow("Format", ".mcpack")
        DataRow("Size limit", "512 MiB")
        DataRow("Manifest", "At archive root")
        DataRow("ASTRA storage", "Private"),
        DataRow("Minecraft storage", "Separate"),
        DataRow("Game folders", "Never modified")
    }
}

@Composable
private fun PackRow(item: JSONObject) {
    val kind = PackKind.of(item)
    val version = item.optJSONArray("version")
    val versionText = if (version != null && version.length() >= 3) {
        "v${version.optInt(0)}.${version.optInt(1)}.${version.optInt(2)}"
    } else {
        "Version unavailable"
    }
    val enabled = item.optBoolean("enabled")
    val imported = item.optLong("imported_at_unix", 0L)
    val dependencies = item.optJSONArray("dependencies")?.length() ?: 0
    val details = buildList {
        add(versionText)
        if (imported > 0L) add("Imported ${formatDate(imported)}")
        if (dependencies > 0) add("$dependencies ${if (dependencies == 1) "dependency" else "dependencies"}")
    }.joinToString("  ·  ")

    Row(
        Modifier.fillMaxWidth().heightIn(min = 68.dp).clip(Astrava.ItemShape).background(Astrava.PanelFill)
            .border(1.dp, Astrava.Line, Astrava.ItemShape).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconTile(kind.icon, 46.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.optString("name", "Unnamed pack"),
                color = Astrava.White, style = MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(kind.label.uppercase(), color = Astrava.Silver, style = MaterialTheme.typography.labelSmall)
            Text(details, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        StatusChip(if (enabled) "Enabled" else "Disabled", if (enabled) Tone.SUCCESS else Tone.NEUTRAL)
    }
}
