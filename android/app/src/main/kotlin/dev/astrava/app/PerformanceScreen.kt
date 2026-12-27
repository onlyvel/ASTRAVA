package dev.astrava.app

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** A read-only snapshot, taken when the page opens or on request. No polling. */
@Composable
internal fun PerformanceScreen() {
    val context = LocalContext.current.applicationContext
    var reading by remember { mutableStateOf(0) }
    val device = remember(reading) { readDeviceSnapshot(context) }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader(AstravaIcons.Performance, "Device", "Read-only. ASTRA does not tune your device.") {
            SecondaryButton("READ AGAIN", { reading++ }, icon = AstravaIcons.Refresh)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val stacked = maxWidth / LocalDensity.current.fontScale < 540.dp
            val usage: @Composable (Modifier) -> Unit = { modifier ->
                Row(
                    modifier.entrance(0).astravaPanel().padding(horizontal = 12.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    UsageGauge(
                        "Memory", AstravaIcons.Memory, reading, used = device.totalRam - device.availableRam,
                        total = device.totalRam, available = device.availableRam, Modifier.weight(1f)
                    )
                    UsageGauge(
                        "Storage", AstravaIcons.Storage, reading,
                        used = device.totalStorage - device.freeStorage,
                        total = device.totalStorage, available = device.freeStorage, Modifier.weight(1f)
                    )
                }
            }
            val facts: @Composable (Modifier) -> Unit = { modifier ->
                SectionCard("Hardware and power", modifier.entrance(1)) {
                    DataRow("Model", Build.MODEL.ifBlank { "Android device" }, icon = AstravaIcons.Phone)
                    DataRow("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", icon = AstravaIcons.Android)
                    DataRow("Processor cores", device.cores.toString(), icon = AstravaIcons.Cpu)
                    DataRow("Architecture", device.abi, icon = AstravaIcons.Code)
                    DataRow("Display", device.display, icon = AstravaIcons.Display)
                    DataRow("Refresh rate", device.refreshRate, icon = AstravaIcons.Refresh)
                    DataRow("Thermal state", device.thermal, icon = AstravaIcons.Thermal)
                    DataRow("Battery saver", if (device.powerSaving) "On" else "Off", icon = AstravaIcons.Battery)
                    DataRow("Low-memory device", if (device.lowRamDevice) "Yes" else "No", divider = false, icon = AstravaIcons.Memory)
                }
            }
            if (stacked) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Astrava.Gap)
                ) {
                    usage(Modifier.fillMaxWidth())
                    facts(Modifier.fillMaxWidth())
                }
            } else {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        usage(Modifier.fillMaxWidth())
                    }
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                        facts(Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

/** A segmented dial that fills to the share in use; it refills on each new reading. */
@Composable
private fun UsageGauge(
    title: String,
    icon: ImageVector,
    reading: Int,
    used: Long,
    total: Long,
    available: Long,
    modifier: Modifier
) {
    val motion = motionEnabled()
    val target = if (total > 0L) (used.toFloat() / total).coerceIn(0f, 1f) else 0f
    val shown = remember { Animatable(if (motion) 0f else target) }
    LaunchedEffect(reading, target) {
        if (motion) shown.snapTo(0f)
        shown.animateTo(target, tween(if (motion) 900 else 0))
    }
    Column(modifier.semantics(mergeDescendants = true) {}, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.widthIn(max = 148.dp).fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().progressSemantics(target)) {
                val stroke = size.width * 0.085f
                val segments = 30
                val step = 270f / segments
                val lit = shown.value * segments
                for (index in 0 until segments) {
                    drawArc(
                        color = if (index < lit) Astrava.Silver else Astrava.Secondary,
                        startAngle = 135f + index * step,
                        sweepAngle = step - 2.2f,
                        useCenter = false,
                        topLeft = Offset(stroke / 2f, stroke / 2f),
                        size = Size(size.width - stroke, size.height - stroke),
                        style = Stroke(stroke)
                    )
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(icon, contentDescription = null, tint = Astrava.Silver, modifier = Modifier.size(22.dp))
                Text(formatBytes(available), color = Astrava.White, style = MaterialTheme.typography.headlineSmall)
                Text("free", color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(title.uppercase(), color = Astrava.Silver, style = MaterialTheme.typography.labelSmall)
        Text(
            "${formatBytes(used)} of ${formatBytes(total)} in use",
            color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center
        )
    }
}
