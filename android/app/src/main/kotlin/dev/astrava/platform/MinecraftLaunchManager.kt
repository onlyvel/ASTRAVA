package dev.astrava.platform

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.PackageManager.NameNotFoundException

/**
 * Launches the user's already-installed official Minecraft Bedrock app.
 *
 * This adapter only asks Android to open the app. It does not access,
 * inspect, copy, migrate, or modify Minecraft-owned files or app data.
 */
object MinecraftLaunchManager {
    const val MINECRAFT_PACKAGE = "com.mojang.minecraftpe"

    sealed interface LaunchResult {
        data object Launched : LaunchResult
        data object NotInstalled : LaunchResult
        data object NoLaunchActivity : LaunchResult
        data class Failed(val reason: String) : LaunchResult
    }

    fun isInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfoCompat(MINECRAFT_PACKAGE)
            true
        } catch (_: NameNotFoundException) {
            false
        }
    }

    fun launch(context: Context): LaunchResult {
        val appContext = context.applicationContext
        val launchIntent = appContext.packageManager
            .getLaunchIntentForPackage(MINECRAFT_PACKAGE)
            ?: return if (isInstalled(appContext)) {
                LaunchResult.NoLaunchActivity
            } else {
                LaunchResult.NotInstalled
            }

        return try {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(launchIntent)
            LaunchResult.Launched
        } catch (_: ActivityNotFoundException) {
            LaunchResult.NoLaunchActivity
        } catch (error: SecurityException) {
            LaunchResult.Failed(error.message ?: "Android denied the launch request")
        } catch (error: RuntimeException) {
            LaunchResult.Failed(error.message ?: "Unable to launch Minecraft")
        }
    }

    @Suppress("DEPRECATION")
    private fun PackageManager.getPackageInfoCompat(packageName: String) =
        getPackageInfo(packageName, 0)
}
