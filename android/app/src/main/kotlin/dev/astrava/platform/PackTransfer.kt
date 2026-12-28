package dev.astrava.platform

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Explicit, user-initiated transfer of an ASTRA-owned pack or world out of private storage.
 *
 * Two routes, both standard Android: give Minecraft temporary read access to one
 * archive, or write a copy to a place the user picks. ASTRA never learns whether
 * the game imported the pack and must not report that it did.
 */
object PackTransfer {
    /** Minecraft picks packs by the file name in the URI, so the type stays generic. */
    private val MIME_TYPES = listOf("application/octet-stream", "*/*")

    fun canOpenInMinecraft(context: Context): Boolean {
        val probe = Uri.parse("content://${authority(context)}/packs/probe.mcpack")
        return resolvedIntent(context, probe) != null
    }

    /**
     * Asks Minecraft to open one archive. A true result only means Android
     * started the game's handler with temporary read access to that file.
     */
    fun openInMinecraft(context: Context, archive: File): Boolean = try {
        val uri = FileProvider.getUriForFile(context, authority(context), archive)
        val intent = resolvedIntent(context, uri)
        if (intent != null) context.startActivity(intent)
        intent != null
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    }

    /** Copies the archive to a document the user just created with the system picker. */
    suspend fun saveCopy(context: Context, archive: File, destination: Uri) = withContext(Dispatchers.IO) {
        val output = context.contentResolver.openOutputStream(destination, "w")
            ?: throw IOException("Android could not open the chosen location.")
        output.use { target -> archive.inputStream().use { it.copyTo(target) } }
        Unit
    }

    fun suggestedName(name: String, extension: String = "mcpack"): String {
        val safe = name
            .replace(Regex("§."), "") // Minecraft colour codes
            .replace(Regex("[^\\p{L}\\p{N} ._-]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim(' ', '.')
            .take(60)
        return "${safe.ifBlank { "astra-content" }}.$extension"
    }

    private fun authority(context: Context) = "${context.packageName}.packs"

    private fun resolvedIntent(context: Context, uri: Uri): Intent? = MIME_TYPES
        .map { type ->
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, type)
                .setPackage(MinecraftLaunchManager.MINECRAFT_PACKAGE)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                .apply { clipData = ClipData.newRawUri(null, uri) }
        }
        .firstOrNull { it.resolveActivity(context.packageManager) != null }
}
