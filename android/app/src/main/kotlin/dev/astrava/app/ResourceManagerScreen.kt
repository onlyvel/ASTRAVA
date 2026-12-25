package dev.astrava.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.json.JSONObject

@Composable
internal fun ResourceManagerScreen(
    resources: List<JSONObject>,
    loadState: LoadState,
    notice: Notice?,
    onImport: () -> Unit,
    onRefresh: () -> Unit
) {
    val importing = notice?.tone == Tone.PROGRESS

    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item(key = "header") {
            ScreenHeader("Resource Library", "Packs stored in ASTRAVA. Minecraft folders are not modified.") {
                SecondaryButton("REFRESH", onRefresh, icon = AstravaIcons.Refresh, busy = loadState == LoadState.Loading)
                PrimaryButton("IMPORT .MCPACK", onImport, icon = AstravaIcons.Add, busy = importing)
            }
        }
        if (notice != null) {
            item(key = "notice") { NoticeBanner(notice) }
        }
        if (loadState is LoadState.Failed && resources.isNotEmpty()) {
            item(key = "stale") { NoticeBanner(Notice(loadState.message, Tone.ERROR)) }
        }

        if (resources.isEmpty()) {
            item(key = "state") {
                val area = Modifier.fillMaxWidth().heightIn(min = 200.dp)
                when (loadState) {
                    LoadState.Loading -> StateView(
                        "Loading resources", "Reading your pack library.",
                        modifier = area, tone = Tone.PROGRESS
                    )
                    is LoadState.Failed -> StateView(
                        "Resources unavailable", loadState.message,
                        modifier = area, icon = AstravaIcons.Alert, tone = Tone.ERROR,
                        action = { SecondaryButton("TRY AGAIN", onRefresh, icon = AstravaIcons.Refresh) }
                    )
                    LoadState.Ready -> StateView(
                        "No resource packs yet", "Import a valid .mcpack file to add it to your ASTRAVA library.",
                        modifier = area, icon = AstravaIcons.Resources,
                        action = {
                            PrimaryButton("IMPORT .MCPACK", onImport, icon = AstravaIcons.Add, busy = importing)
                        }
                    )
                }
            }
        } else {
            items(resources) { item -> ResourceRow(item) }
        }
    }
}

@Composable
private fun ResourceRow(item: JSONObject) {
    val version = item.optJSONArray("version")
    val versionText = if (version != null && version.length() >= 3) {
        "v${version.optInt(0)}.${version.optInt(1)}.${version.optInt(2)}"
    } else {
        "Version unavailable"
    }
    val enabled = item.optBoolean("enabled")

    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(Astrava.ItemShape).background(Astrava.Panel)
            .border(1.dp, Astrava.Line, Astrava.ItemShape).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(38.dp).clip(Astrava.ControlShape).background(Astrava.Raised),
            contentAlignment = Alignment.Center
        ) {
            Icon(AstravaIcons.Resources, contentDescription = null, tint = Astrava.Silver, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.optString("name", "Unnamed pack"),
                color = Astrava.White, style = MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                "${item.optString("kind", "unknown")} · $versionText",
                color = Astrava.Muted, style = MaterialTheme.typography.bodySmall
            )
        }
        Spacer(Modifier.width(8.dp))
        StatusChip(if (enabled) "Enabled" else "Disabled", if (enabled) Tone.SUCCESS else Tone.NEUTRAL)
    }
}
