package dev.astrava.platform

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager.NameNotFoundException
import android.net.Uri
import android.content.Intent
import android.provider.Settings

/**
 * Read-only information about the installed Minecraft package.
 * This class never opens or modifies Minecraft-owned files or app data.
 */
object MinecraftIntegration {
    enum class State { INSTALLED, NOT_INSTALLED, UNSUPPORTED, ERROR }

    data class Status(
        val state: State,
        val detail: String,
        val versionName: String? = null,
        val versionCode: Long? = null,
        val architecture: String? = null,
        val disabled: Boolean = false,
        val acceptsPacks: Boolean = false
    )

    fun inspect(context: Context): Status {
        val packages = context.packageManager
        return try {
            val info = packages.getPackageInfo(MinecraftLaunchManager.MINECRAFT_PACKAGE, 0)
            val application = info.applicationInfo
            val found = Status(
                state = State.INSTALLED,
                detail = "Installed. ASTRA's in-app runtime bridge is not available yet.",
                versionName = info.versionName,
                versionCode = info.versionCodeCompat(),
                architecture = architectureName(application?.nativeLibraryDir)
            )
            when {
                application?.enabled == false -> found.copy(
                    state = State.ERROR,
                    detail = "Minecraft is disabled in Android settings.",
                    disabled = true
                )
                else -> found.copy(acceptsPacks = PackTransfer.canOpenInMinecraft(context))
            }
        } catch (_: NameNotFoundException) {
            Status(State.NOT_INSTALLED, "Minecraft Bedrock is not installed.")
        } catch (error: RuntimeException) {
            Status(State.ERROR, "Android could not report on Minecraft: ${error.message ?: "unknown error"}")
        }
    }

    fun openStorePage(context: Context): Boolean {
        val id = MinecraftLaunchManager.MINECRAFT_PACKAGE
        return start(context, Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$id"))) ||
            start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$id")))
    }

    fun openAppSettings(context: Context): Boolean = start(
        context,
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", MinecraftLaunchManager.MINECRAFT_PACKAGE, null)
        )
    )

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: android.content.ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    private fun architectureName(nativeLibraryDir: String?): String =
        when (nativeLibraryDir?.substringAfterLast('/')) {
            "arm64" -> "64-bit ARM"
            "arm" -> "32-bit ARM"
            "x86_64" -> "64-bit x86"
            "x86" -> "32-bit x86"
            else -> "Unknown"
        }

    @Suppress("DEPRECATION")
    private fun PackageInfo.versionCodeCompat(): Long =
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) longVersionCode
        else versionCode.toLong()
}
