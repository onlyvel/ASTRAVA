package dev.astrava.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

/** The way out of ASTRA shared by packs and worlds: send to the game, or save a copy. */
@Composable
internal fun TransferNote(noun: String, canSend: Boolean) {
    Text(
        if (canSend) {
            "Sending gives Minecraft temporary read access to this one $noun file. ASTRA keeps its " +
                "own copy and cannot see whether the game imports it."
        } else {
            "Minecraft can't receive the file directly on this device. Save a copy, then open it " +
                "from your file manager."
        },
        color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall
    )
}

/** Confirms deleting ASTRA's copy. Minecraft's own data is never involved. */
@Composable
internal fun RemoveDialog(
    name: String,
    warning: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AstravaDialog(
        title = "Remove from ASTRA?",
        icon = AstravaIcons.Trash,
        confirmLabel = "Remove",
        destructive = true,
        onConfirm = onConfirm,
        onDismiss = onDismiss
    ) {
        Text(
            "ASTRA's copy of “$name” will be deleted. Anything already imported into Minecraft stays there.",
            color = Astrava.TextSecondary, style = MaterialTheme.typography.bodyLarge
        )
        if (warning != null) {
            Text(warning, color = Astrava.Danger, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
