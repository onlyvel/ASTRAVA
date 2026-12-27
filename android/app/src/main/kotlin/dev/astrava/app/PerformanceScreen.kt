package dev.astrava.app

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
        PageHeader("Device", "A read-only snapshot. ASTRA does not tune or change your device.") {
            SecondaryButton("READ AGAIN", { reading++ }, icon = AstravaIcons.Refresh)
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val stacked = maxWidth / LocalDensity.current.fontScale < 540.dp
            val usage: @Composable (Modifier) -> Unit = { modifier ->
                Column(modifier.astravaPanel().padding(horizontal = 16.dp, vertical = 14.dp)) {
                    UsageBlock(
                        "Memory", used = device.totalRam - device.availableRam, total = device.totalRam,
                        available = device.availableRam
                    )
                    Spacer(Modifier.height(16.dp))
                    UsageBlock(
                        "App storage volume", used = device.totalStorage - device.freeStorage,
                        total = device.totalStorage, available = device.freeStorage
                    )
                }
            }
            val facts: @Composable (Modifier) -> Unit = { modifier ->
                SectionCard("Hardware and power", modifier) {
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

@Composable
private fun UsageBlock(title: String, used: Long, total: Long, available: Long) {
    Column(Modifier.semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionHeading(title)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(formatBytes(available), color = Astrava.White, style = MaterialTheme.typography.displaySmall)
            Text(
                "  free", modifier = Modifier.padding(bottom = 5.dp),
                color = Astrava.TextSecondary, style = MaterialTheme.typography.bodyMedium
            )
        }
        Meter(if (total > 0L) used.toFloat() / total else 0f)
        Text(
            "${formatBytes(used)} of ${formatBytes(total)} in use",
            color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall
        )
    }
}
