package dev.astrava.app

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.astrava.platform.MinecraftIntegration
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
    onRefresh: () -> Unit,
    minecraft: MinecraftIntegration.Status,
    onOpenInMinecraft: (id: String) -> Unit,
    onSaveCopy: (id: String, name: String) -> Unit
) {
    val importing = notice?.tone == Tone.PROGRESS
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    val kinds = resources.map { PackKind.of(it) }.distinct()
    // A filter whose last pack is gone falls back to showing everything.
    val activeFilter = filter?.takeIf { key -> kinds.any { it.key == key } }
    val shown = if (activeFilter == null) resources else resources.filter { PackKind.of(it).key == activeFilter }
    var transferId by rememberSaveable { mutableStateOf<String?>(null) }
    val transfer = resources.firstOrNull { it.optString("id") == transferId }
    if (transfer != null) {
        TransferDialog(
            name = transfer.optString("name", "Unnamed pack"),
            minecraft = minecraft,
            onOpen = {
                transferId = null
                onOpenInMinecraft(transfer.optString("id"))
            },
            onSave = {
                transferId = null
                onSaveCopy(transfer.optString("id"), transfer.optString("name"))
            },
            onDismiss = { transferId = null }
        )
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader(AstravaIcons.Resources, "Resource Library", "Private to ASTRA, separate from Minecraft") {
            IconAction(AstravaIcons.Refresh, "Refresh library", onRefresh, enabled = loadState != LoadState.Loading)
            PrimaryButton("IMPORT PACK", onImport, icon = AstravaIcons.Import, busy = importing)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val twoPane = maxWidth >= 600.dp
            val paneHeight = maxOf(maxHeight, 220.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LazyColumn(Modifier.weight(1f).fillMaxHeight()) {
                    if (notice != null) {
                        item(key = "notice") {
                            Column(Modifier.padding(bottom = 8.dp)) { NoticeBanner(notice, onDismissNotice) }
                        }
                    }
                    if (loadState is LoadState.Failed && resources.isNotEmpty()) {
                        item(key = "stale") {
                            Column(Modifier.padding(bottom = 8.dp)) {
                                NoticeBanner(Notice(loadState.message, Tone.ERROR))
                            }
                        }
                    }
                    if (resources.isEmpty()) {
                        item(key = "state") {
                            LibraryState(loadState, importing, onImport, onRefresh,
                                Modifier.fillParentMaxWidth().heightIn(min = paneHeight))
                        }
                    } else {
                        if (kinds.size > 1) {
                            item(key = "filter") {
                                Row(
                                    Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ChoiceChip("All ${resources.size}", activeFilter == null, { filter = null })
                                    kinds.forEach { kind ->
                                        ChoiceChip(kind.label, activeFilter == kind.key, { filter = kind.key }, kind.icon)
                                    }
                                }
                            }
                        }
                        itemsIndexed(
                            shown,
                            key = { index, item -> item.optString("id").ifBlank { "pack-$index" } }
                        ) { index, item ->
                            PackRow(
                                item,
                                Modifier.entrance(index.coerceAtMost(6)).sheetRow(first = index == 0, last = index == shown.lastIndex),
                                enabled = !importing
                            ) { transferId = item.optString("id") }
                        }
                    }
                }
                if (twoPane) {
                    SummaryPanel(resources, Modifier.width(216.dp).fillMaxHeight())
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
            "Choose a .mcpack file. ASTRA checks its manifest and keeps a private ASTRA-only copy.",
            modifier, icon = AstravaIcons.Import
        ) { PrimaryButton("CHOOSE A PACK", onImport, icon = AstravaIcons.Import, busy = importing) }
    }
}

@Composable
private fun SummaryPanel(resources: List<JSONObject>, modifier: Modifier) {
    SidePane(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatBlock(resources.size.toString(), "Packs", Modifier.weight(1f))
            StatBlock(resources.count { it.optBoolean("enabled") }.toString(), "Enabled", Modifier.weight(1f))
        }
        if (resources.isNotEmpty()) {
            SectionHeading("By type", Modifier.padding(top = 6.dp))
            resources.groupingBy { PackKind.of(it) }.eachCount().forEach { (kind, count) ->
                DataRow(kind.label, count.toString(), divider = false)
                Meter(count.toFloat() / resources.size)
            }
        }
        SectionHeading("Import rules", Modifier.padding(top = 6.dp))
        Column {
            DataRow("Format", ".mcpack")
            DataRow("Size limit", "512 MiB")
            DataRow("Manifest", "At archive root")
            DataRow("Game folders", "Never modified", divider = false)
        }
    }
}

@Composable
private fun TransferDialog(
    name: String,
    minecraft: MinecraftIntegration.Status,
    onOpen: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    AstravaDialog(
        title = "Use in Minecraft",
        icon = AstravaIcons.External,
        confirmLabel = "SEND TO MINECRAFT",
        onConfirm = onOpen,
        onDismiss = onDismiss,
        confirmEnabled = minecraft.acceptsPacks
    ) {
        Text(name, color = Astrava.White, style = MaterialTheme.typography.titleMedium)
        Text(
            if (minecraft.acceptsPacks) {
                "Minecraft gets temporary read access to this one pack file and imports it itself. " +
                    "ASTRA keeps its own copy and cannot see whether the import succeeds."
            } else {
                "Minecraft can't receive the file directly on this device. Save a copy, then open it " +
                    "from your file manager."
            },
            color = Astrava.TextSecondary, style = MaterialTheme.typography.bodyMedium
        )
        SecondaryButton("SAVE A COPY…", onSave, icon = AstravaIcons.Import)
    }
}

@Composable
private fun PackRow(item: JSONObject, modifier: Modifier, enabled: Boolean, onUse: () -> Unit) {
    val kind = PackKind.of(item)
    val version = item.optJSONArray("version")
    val versionText = if (version != null && version.length() >= 3) {
        "v${version.optInt(0)}.${version.optInt(1)}.${version.optInt(2)}"
    } else {
        "Version unavailable"
    }
    val isEnabled = item.optBoolean("enabled")
    val imported = item.optLong("imported_at_unix", 0L)
    val dependencies = item.optJSONArray("dependencies")?.length() ?: 0
    val details = buildList {
        add(kind.label)
        add(versionText)
        if (imported > 0L) add("Imported ${formatDate(imported)}")
        if (dependencies > 0) add("$dependencies ${if (dependencies == 1) "dependency" else "dependencies"}")
    }.joinToString("  ·  ")

    Row(
        modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconTile(kind.icon, 44.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.optString("name", "Unnamed pack"),
                color = Astrava.White, style = MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(details, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            StatusChip(if (isEnabled) "Enabled" else "Disabled", if (isEnabled) Tone.SUCCESS else Tone.NEUTRAL)
        }
        Spacer(Modifier.width(12.dp))
        SecondaryButton("USE", onUse, enabled = enabled)
    }
}
