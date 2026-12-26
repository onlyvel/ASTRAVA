package dev.astrava.app

import android.app.ActivityManager
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.view.Display
import dev.astrava.platform.MinecraftLaunchManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Read-only facts from Android. Nothing here changes device or game state. */
internal data class DeviceSnapshot(
    val totalRam: Long,
    val availableRam: Long,
    val lowRamDevice: Boolean,
    val totalStorage: Long,
    val freeStorage: Long,
    val cores: Int,
    val abi: String,
    val display: String,
    val refreshRate: String,
    val thermal: String,
    val powerSaving: Boolean
)

internal fun readDeviceSnapshot(context: Context): DeviceSnapshot {
    val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val memory = ActivityManager.MemoryInfo().also { activityManager.getMemoryInfo(it) }
    val storage = StatFs(context.filesDir.path)
    val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
    val mode = (context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager)
        .getDisplay(Display.DEFAULT_DISPLAY)?.mode
    val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        when (power.currentThermalStatus) {
            PowerManager.THERMAL_STATUS_NONE -> "Normal"
            PowerManager.THERMAL_STATUS_LIGHT -> "Light throttling"
            PowerManager.THERMAL_STATUS_MODERATE -> "Moderate throttling"
            else -> "Severe throttling"
        }
    } else {
        "Not reported"
    }
    return DeviceSnapshot(
        totalRam = memory.totalMem,
        availableRam = memory.availMem,
        lowRamDevice = activityManager.isLowRamDevice,
        totalStorage = storage.totalBytes,
        freeStorage = storage.availableBytes,
        cores = Runtime.getRuntime().availableProcessors(),
        abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "Unknown",
        display = mode?.let {
            "${maxOf(it.physicalWidth, it.physicalHeight)} × ${minOf(it.physicalWidth, it.physicalHeight)}"
        } ?: "Not reported",
        refreshRate = mode?.let { "${it.refreshRate.toInt()} Hz" } ?: "Not reported",
        thermal = thermal,
        powerSaving = power.isPowerSaveMode
    )
}

/** Version name of the installed game, or null when it is not visible. */
@Suppress("DEPRECATION")
internal fun minecraftVersionName(context: Context): String? = try {
    context.packageManager.getPackageInfo(MinecraftLaunchManager.MINECRAFT_PACKAGE, 0).versionName
} catch (_: android.content.pm.PackageManager.NameNotFoundException) {
    null
}

internal fun formatBytes(bytes: Long): String {
    val gigabytes = bytes / (1024.0 * 1024.0 * 1024.0)
    return if (gigabytes >= 10) {
        String.format(Locale.US, "%.0f GB", gigabytes)
    } else {
        String.format(Locale.US, "%.1f GB", gigabytes)
    }
}

internal fun formatDate(unixSeconds: Long): String =
    SimpleDateFormat("d MMM yyyy", Locale.US).format(Date(unixSeconds * 1000L))
