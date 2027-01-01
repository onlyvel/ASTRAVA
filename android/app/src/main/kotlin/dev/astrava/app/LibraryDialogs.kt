package dev.astrava.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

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

/**
 * What an inspector can do with a pack or world. Where the pane is [short] they
 * sit on one row, so the details keep the height.
 */
@Composable
internal fun ContentActions(
    short: Boolean,
    canSend: Boolean,
    busy: Boolean,
    onSend: () -> Unit,
    onSave: () -> Unit,
    onRename: () -> Unit,
    onRemove: () -> Unit
) {
    val send = canSend && !busy
    if (!short) {
        PrimaryButton("Send to Minecraft", onSend, Modifier.fillMaxWidth(), icon = AstravaIcons.Send, enabled = send)
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (short) {
            PrimaryButton("Send to Minecraft", onSend, Modifier.weight(1f), enabled = send)
            IconAction(AstravaIcons.Save, "Save copy", onSave, enabled = !busy)
        } else {
            SecondaryButton("Save copy", onSave, Modifier.weight(1f), icon = AstravaIcons.Save, enabled = !busy)
        }
        IconAction(AstravaIcons.Edit, "Rename", onRename, enabled = !busy)
        IconAction(AstravaIcons.Trash, "Remove from ASTRA", onRemove, enabled = !busy, tint = Astrava.Danger)
    }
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
