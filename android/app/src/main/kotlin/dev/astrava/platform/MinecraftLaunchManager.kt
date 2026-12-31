package dev.astrava.platform

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.PackageManager.NameNotFoundException

/**
 * In-app Minecraft runtime entry point.
 *
 * ASTRA must never fall back to launching the official Minecraft Activity:
 * that would leave the ASTRA process and violate the in-app hosting contract.
 * A real host can be enabled only after a licensed, compatible runtime bridge
 * is present and has passed device-level validation.
 */
object MinecraftLaunchManager {
    const val MINECRAFT_PACKAGE = "com.mojang.minecraftpe"

    sealed interface LaunchResult {
        data object Launched : LaunchResult
        data object NotInstalled : LaunchResult
        data object RuntimeUnavailable : LaunchResult
        data class Failed(val reason: String) : LaunchResult
    }

    fun isInstalled(context: Context): Boolean =
        try {
            context.packageManager.getPackageInfoCompat(MINECRAFT_PACKAGE)
            true
        } catch (_: NameNotFoundException) {
            false
        }

    /**
     * Deliberately fails closed until ASTRA has a verified in-process runtime.
     * Package visibility and APK inspection do not make the game's Activity or
     * native runtime loadable inside another application's sandbox.
     */
    fun launch(context: Context): LaunchResult =
        if (!isInstalled(context)) LaunchResult.NotInstalled
        else LaunchResult.RuntimeUnavailable

    @Suppress("DEPRECATION")
    private fun PackageManager.getPackageInfoCompat(packageName: String) =
        getPackageInfo(packageName, 0)
}
