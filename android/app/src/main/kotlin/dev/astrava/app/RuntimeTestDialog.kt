package dev.astrava.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import dev.astrava.host.GameHostClient

/** Runs the in-app runtime test once and shows its report as it arrives. */
@Composable
internal fun RuntimeTestDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    var report by remember { mutableStateOf("Starting the game host process…") }
    var running by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        report = try {
            GameHostClient.runTest(context) { if (it.isNotBlank()) report = it }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            "FAIL Runtime test: ${error.message ?: error.javaClass.simpleName}"
        }
        running = false
    }
    AstravaDialog(
        title = if (running) "Runtime test running" else "Runtime test",
        icon = AstravaIcons.Cube,
        confirmLabel = "Copy report",
        onConfirm = {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("ASTRA runtime test", report))
            onDismiss()
        },
        onDismiss = onDismiss,
        confirmEnabled = !running
    ) {
        Text(
            "Reads the installed Minecraft's package, library list and assets. It does not " +
                "load or start the game, or change any game file.",
            color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall
        )
        Text(
            report,
            color = Astrava.White,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
        )
    }
}
