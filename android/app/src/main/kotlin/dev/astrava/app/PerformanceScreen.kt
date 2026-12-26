package dev.astrava.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** A read-only snapshot, taken when the page opens or on request. No polling. */
@Composable
internal fun PerformanceScreen() {
    val context = LocalContext.current.applicationContext
    var reading by remember { mutableStateOf(0) }
    val device = remember(reading) { readDeviceSnapshot(context) }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
        PageHeader(
            AstravaIcons.Performance, "Device Performance",
            "A read-only snapshot. ASTRAVA does not tune or change your device."
        ) {
            SecondaryButton("READ AGAIN", { reading++ }, icon = AstravaIcons.Refresh)
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Astrava.Gap)
        ) {
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)
            ) {
                UsageCard(
                    "Memory", AstravaIcons.Memory,
                    used = device.totalRam - device.availableRam, total = device.totalRam,
                    available = device.availableRam, modifier = Modifier.weight(1f).fillMaxHeight()
                )
                UsageCard(
                    "App storage volume", AstravaIcons.Storage,
                    used = device.totalStorage - device.freeStorage, total = device.totalStorage,
                    available = device.freeStorage, modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)
            ) {
                SectionCard("Processor and display", Modifier.weight(1f).fillMaxHeight(), AstravaIcons.Overlay) {
                    DataRow("Processor cores", device.cores.toString())
                    DataRow("Architecture", device.abi)
                    DataRow("Display", device.display)
                    DataRow("Refresh rate", device.refreshRate)
                }
                SectionCard("Power and thermal", Modifier.weight(1f).fillMaxHeight(), AstravaIcons.Power) {
                    DataRow("Thermal state", device.thermal)
                    DataRow("Battery saver", if (device.powerSaving) "On" else "Off")
                    DataRow("Low-memory device", if (device.lowRamDevice) "Yes" else "No")
                }
            }
        }
    }
}

@Composable
private fun UsageCard(
    title: String,
    icon: ImageVector,
    used: Long,
    total: Long,
    available: Long,
    modifier: Modifier
) {
    SectionCard(title, modifier, icon) {
        Text(
            "${formatBytes(available)} free",
            color = Astrava.White,
            style = MaterialTheme.typography.headlineMedium
        )
        Meter(if (total > 0L) used.toFloat() / total else 0f)
        DataRow("In use", "${formatBytes(used)} of ${formatBytes(total)}")
    }
}
