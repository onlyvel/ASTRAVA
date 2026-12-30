package dev.astrava.app

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** A read-only snapshot, taken when the page opens or on request. No polling. */
@Composable
internal fun PerformanceScreen() {
    val context = LocalContext.current.applicationContext
    var reading by remember { mutableStateOf(0) }
    val device = remember(reading) { readDeviceSnapshot(context) }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader("Performance", "Read-only. ASTRA does not tune your device.") {
            SecondaryButton("Read again", { reading++ }, icon = AstravaIcons.Refresh)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val stacked = maxWidth / LocalDensity.current.fontScale < 540.dp
            val usage: @Composable (Modifier) -> Unit = { modifier ->
                Column(
                    modifier.entrance(0).padding(top = 4.dp, end = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    Usage(
                        "Memory", AstravaIcons.Memory, reading,
                        used = device.totalRam - device.availableRam,
                        total = device.totalRam, available = device.availableRam
                    )
                    Usage(
                        "Storage", AstravaIcons.Storage, reading,
                        used = device.totalStorage - device.freeStorage,
                        total = device.totalStorage, available = device.freeStorage
                    )
                }
            }
            val facts: @Composable (Modifier) -> Unit = { modifier ->
                Inspector(modifier) {
                    SectionTitle("Hardware and power")
                    Column {
                        DataRow("Model", Build.MODEL.ifBlank { "Android device" }, icon = AstravaIcons.Phone)
                        DataRow("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", icon = AstravaIcons.Android)
                        DataRow("Processor cores", device.cores.toString(), icon = AstravaIcons.Cpu)
                        DataRow("Architecture", device.abi, icon = AstravaIcons.Code)
                        DataRow("Display", device.display, icon = AstravaIcons.Display)
                        DataRow("Refresh rate", device.refreshRate, icon = AstravaIcons.Refresh)
                        DataRow("Thermal state", device.thermal, icon = AstravaIcons.Thermal)
                        DataRow("Battery saver", if (device.powerSaving) "On" else "Off", icon = AstravaIcons.Battery)
                        DataRow("Low-memory device", if (device.lowRamDevice) "Yes" else "No", divider = false,
                            icon = AstravaIcons.Memory)
                    }
                }
            }
            if (stacked) {
                Column(
                    Modifier.fillMaxSize().pageScroll(),
                    verticalArrangement = Arrangement.spacedBy(Astrava.Gap)
                ) {
                    usage(Modifier.fillMaxWidth())
                    Column(Modifier.fillMaxWidth().paneSurface().padding(14.dp)) {
                        DataRow("Model", Build.MODEL.ifBlank { "Android device" })
                        DataRow("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                        DataRow("Processor cores", device.cores.toString())
                        DataRow("Architecture", device.abi)
                        DataRow("Display", device.display)
                        DataRow("Refresh rate", device.refreshRate)
                        DataRow("Thermal state", device.thermal)
                        DataRow("Battery saver", if (device.powerSaving) "On" else "Off")
                        DataRow("Low-memory device", if (device.lowRamDevice) "Yes" else "No", divider = false)
                    }
                }
            } else {
                val side = if (maxWidth >= 840.dp) 400.dp else 320.dp
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
                    Column(Modifier.weight(1f).fillMaxHeight().pageScroll()) {
                        usage(Modifier.fillMaxWidth())
                    }
                    facts(Modifier.width(side).fillMaxHeight())
                }
            }
        }
    }
}

/** What is free, and how full the rest is; the bar refills on each new reading. */
@Composable
private fun Usage(
    title: String,
    icon: ImageVector,
    reading: Int,
    used: Long,
    total: Long,
    available: Long
) {
    val motion = motionEnabled()
    val target = if (total > 0L) (used.toFloat() / total).coerceIn(0f, 1f) else 0f
    val shown = remember { Animatable(if (motion) 0f else target) }
    LaunchedEffect(reading, target) {
        if (motion) shown.snapTo(0f)
        shown.animateTo(target, tween(if (motion) 700 else 0))
    }
    Column(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = Astrava.Silver, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(title, color = Astrava.Silver, style = MaterialTheme.typography.titleMedium)
        }
        Row {
            Text(
                formatBytes(available), color = Astrava.White,
                style = MaterialTheme.typography.displaySmall, modifier = Modifier.alignByBaseline()
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "free", color = Astrava.TextSecondary, style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.alignByBaseline()
            )
        }
        Meter(shown.value)
        Text(
            "${formatBytes(used)} of ${formatBytes(total)} in use",
            color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall
        )
    }
}
