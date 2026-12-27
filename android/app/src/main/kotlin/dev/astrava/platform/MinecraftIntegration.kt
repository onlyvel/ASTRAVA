package dev.astrava.platform

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager.NameNotFoundException
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * What Android itself can tell ASTRA about the installed game, and the system
 * screens that fix the common problems. Nothing here opens Minecraft's files.
 */
object MinecraftIntegration {

    /**
     * INSTALLED means Android can open the game for ASTRA, nothing more. There is
     * deliberately no "connected" state: no ASTRA code runs inside Minecraft.
     */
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
                detail = "Opens as its own app. No ASTRA client is connected.",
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
                packages.getLaunchIntentForPackage(MinecraftLaunchManager.MINECRAFT_PACKAGE) == null ->
                    found.copy(
                        state = State.UNSUPPORTED,
                        detail = "This Minecraft install has no screen that Android can launch."
                    )
                else -> found.copy(acceptsPacks = PackTransfer.canOpenInMinecraft(context))
            }
        } catch (_: NameNotFoundException) {
            Status(State.NOT_INSTALLED, "Minecraft Bedrock is not installed.")
        } catch (error: RuntimeException) {
            Status(State.ERROR, "Android could not report on Minecraft: ${error.message ?: "unknown error"}")
        }
    }

    /** Google Play's page for the game; the web page if no store app answers. */
    fun openStorePage(context: Context): Boolean {
        val id = MinecraftLaunchManager.MINECRAFT_PACKAGE
        return start(context, Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$id"))) ||
            start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$id")))
    }

    /** Android's app info page for Minecraft, where a disabled game is re-enabled. */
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
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    /** Android names the native library folder after the instruction set the app runs on. */
    private fun architectureName(nativeLibraryDir: String?): String? =
        when (nativeLibraryDir?.substringAfterLast('/')) {
            "arm64" -> "64-bit ARM"
            "arm" -> "32-bit ARM"
            "x86_64" -> "64-bit x86"
            "x86" -> "32-bit x86"
            else -> null
        }

    @Suppress("DEPRECATION")
    private fun PackageInfo.versionCodeCompat(): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) longVersionCode else versionCode.toLong()
}
