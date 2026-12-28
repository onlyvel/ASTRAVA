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
import org.json.JSONArray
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
    assessments: Map<String, JSONObject>,
    loadState: LoadState,
    notice: Notice?,
    onDismissNotice: () -> Unit,
    onImport: () -> Unit,
    onRefresh: () -> Unit,
    minecraft: MinecraftIntegration.Status,
    onOpenInMinecraft: (id: String) -> Unit,
    onSaveCopy: (id: String, name: String) -> Unit,
    onRemove: (id: String) -> Unit
) {
    val importing = notice?.tone == Tone.PROGRESS
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    val kinds = resources.map { PackKind.of(it) }.distinct()
    // A filter whose last pack is gone falls back to showing everything.
    val activeFilter = filter?.takeIf { key -> kinds.any { it.key == key } }
    val shown = if (activeFilter == null) resources else resources.filter { PackKind.of(it).key == activeFilter }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var removeId by rememberSaveable { mutableStateOf<String?>(null) }
    resources.firstOrNull { it.optString("id") == detailId }?.let { pack ->
        val id = pack.optString("id")
        PackDialog(
            pack = pack,
            library = resources,
            assessment = assessments[id],
            minecraft = minecraft,
            onSend = { detailId = null; onOpenInMinecraft(id) },
            onSave = { detailId = null; onSaveCopy(id, pack.optString("name")) },
            onRemove = { detailId = null; removeId = id },
            onDismiss = { detailId = null }
        )
    }
    resources.firstOrNull { it.optString("id") == removeId }?.let { pack ->
        val uuid = pack.optString("header_uuid")
        val dependants = resources.count { other -> dependencies(other).any { it.optString("uuid") == uuid } }
        RemoveDialog(
            name = pack.optString("name"),
            warning = if (dependants == 0) null else
                "$dependants ${if (dependants == 1) "pack in the library depends" else "packs in the library depend"} on this one.",
            onConfirm = {
                onRemove(pack.optString("id"))
                removeId = null
            },
            onDismiss = { removeId = null }
        )
    }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader(AstravaIcons.Resources, "Resource Library", "Private to ASTRA, separate from Minecraft") {
            IconAction(AstravaIcons.Refresh, "Refresh library", onRefresh, enabled = loadState != LoadState.Loading)
            PrimaryButton("IMPORT", onImport, icon = AstravaIcons.Import, busy = importing)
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
                                assessments[item.optString("id")],
                                Modifier.entrance(index.coerceAtMost(6)).sheetRow(first = index == 0, last = index == shown.lastIndex),
                                enabled = !importing
                            ) { detailId = item.optString("id") }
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
            "Choose a .mcpack or .mcaddon file. ASTRA checks each manifest and keeps a private copy.",
            modifier, icon = AstravaIcons.Import
        ) { PrimaryButton("CHOOSE A PACK", onImport, icon = AstravaIcons.Import, busy = importing) }
    }
}

@Composable
private fun SummaryPanel(resources: List<JSONObject>, modifier: Modifier) {
    SidePane(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatBlock(resources.size.toString(), "Packs", Modifier.weight(1f))
        }
        DataRow("Stored", formatBytes(resources.sumOf { it.optLong("size_bytes") }))
        if (resources.isNotEmpty()) {
            SectionHeading("By type", Modifier.padding(top = 6.dp))
            resources.groupingBy { PackKind.of(it) }.eachCount().forEach { (kind, count) ->
                DataRow(kind.label, count.toString(), divider = false)
                Meter(count.toFloat() / resources.size)
            }
        }
        SectionHeading("Import rules", Modifier.padding(top = 6.dp))
        Column {
            DataRow("Packs", ".mcpack .mcaddon")
            DataRow("Size limit", "1 GiB")
            DataRow("Game folders", "Never modified", divider = false)
        }
    }
}

private fun versionText(version: JSONArray?): String? =
    if (version != null && version.length() >= 3) {
        "${version.optInt(0)}.${version.optInt(1)}.${version.optInt(2)}"
    } else null

private fun dependencies(pack: JSONObject): List<JSONObject> {
    val array = pack.optJSONArray("dependencies") ?: return emptyList()
    return List(array.length()) { array.optJSONObject(it) }.filterNotNull()
}

private fun missingUuids(assessment: JSONObject?): Set<String> {
    val array = assessment?.optJSONArray("missing") ?: return emptySet()
    return List(array.length()) { array.optJSONObject(it)?.optString("uuid").orEmpty() }.toSet()
}

/** The one problem worth showing in the list, if any. */
private fun problemOf(assessment: JSONObject?): String? = when {
    assessment == null -> null
    assessment.optString("status") == "needs_newer_game" ->
        "Needs Minecraft ${versionText(assessment.optJSONArray("required_engine")) ?: "update"}"
    missingUuids(assessment).isNotEmpty() -> "Missing a required pack"
    else -> null
}

@Composable
private fun PackDialog(
    pack: JSONObject,
    library: List<JSONObject>,
    assessment: JSONObject?,
    minecraft: MinecraftIntegration.Status,
    onSend: () -> Unit,
    onSave: () -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    val kind = PackKind.of(pack)
    AstravaDialog(
        title = pack.optString("name", "Unnamed pack"),
        icon = kind.icon,
        confirmLabel = "SEND TO MINECRAFT",
        dismissLabel = "CLOSE",
        onConfirm = onSend,
        onDismiss = onDismiss,
        confirmEnabled = minecraft.acceptsPacks
    ) {
        val description = pack.optString("description")
        if (description.isNotBlank()) {
            Text(description, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodyMedium)
        }
        val required = versionText(assessment?.optJSONArray("required_engine"))
            ?: versionText(pack.optJSONArray("min_engine_version"))
        Column {
            DataRow("Type", kind.label)
            DataRow("Version", versionText(pack.optJSONArray("version")) ?: "Unknown")
            DataRow("Needs Minecraft", required?.let { "$it or newer" } ?: "Not stated")
            DataRow(
                "This device",
                when (assessment?.optString("status")) {
                    "compatible" -> "Version is new enough"
                    "needs_newer_game" -> "Minecraft is too old"
                    else -> "Cannot be checked"
                },
                valueColor = when (assessment?.optString("status")) {
                    "compatible" -> Astrava.Success
                    "needs_newer_game" -> Astrava.Danger
                    else -> Astrava.White
                }
            )
            val size = pack.optLong("size_bytes")
            DataRow("Size", if (size > 0) formatBytes(size) else "Unknown")
            val scripts = pack.optJSONArray("script_modules")
            if (scripts != null && scripts.length() > 0) {
                DataRow("Script APIs", List(scripts.length()) { scripts.optString(it) }.joinToString("\n"))
            }
        }
        val needs = dependencies(pack)
        if (needs.isNotEmpty()) {
            val missing = missingUuids(assessment)
            SectionHeading("Requires")
            Column {
                needs.forEach { need ->
                    val uuid = need.optString("uuid")
                    val found = library.firstOrNull { it.optString("header_uuid") == uuid }
                    val absent = uuid in missing
                    DataRow(
                        found?.optString("name") ?: "Pack ${uuid.take(8)}",
                        when {
                            !absent -> "In library"
                            found != null -> "Needs ${versionText(need.optJSONArray("version"))}"
                            else -> "Not in library"
                        },
                        valueColor = if (absent) Astrava.Danger else Astrava.Success
                    )
                }
            }
        }
        TransferNote("pack", minecraft.acceptsPacks)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton("SAVE A COPY…", onSave, Modifier.weight(1f), icon = AstravaIcons.Import)
            SecondaryButton(
                "REMOVE", onRemove, Modifier.weight(1f), icon = AstravaIcons.Trash, color = Astrava.Danger
            )
        }
    }
}

@Composable
private fun PackRow(
    item: JSONObject,
    assessment: JSONObject?,
    modifier: Modifier,
    enabled: Boolean,
    onDetails: () -> Unit
) {
    val kind = PackKind.of(item)
    val imported = item.optLong("imported_at_unix", 0L)
    val size = item.optLong("size_bytes")
    val details = listOfNotNull(
        kind.label,
        versionText(item.optJSONArray("version"))?.let { "v$it" },
        if (size > 0) formatBytes(size) else null,
        if (imported > 0L) "Imported ${formatDate(imported)}" else null
    ).joinToString("  ·  ")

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
            problemOf(assessment)?.let { StatusChip(it, Tone.ERROR) }
        }
        Spacer(Modifier.width(12.dp))
        SecondaryButton("DETAILS", onDetails, enabled = enabled)
    }
}
