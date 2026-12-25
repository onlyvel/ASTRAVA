package dev.astrava.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal enum class Tone { NEUTRAL, PROGRESS, SUCCESS, ERROR }

/** Result of the last user action, shown until the next one replaces it. */
internal data class Notice(val text: String, val tone: Tone)

/** Whether a library has been read from System Core. */
internal sealed interface LoadState {
    data object Loading : LoadState
    data object Ready : LoadState
    data class Failed(val message: String) : LoadState
}

private fun Tone.color(): Color = when (this) {
    Tone.NEUTRAL, Tone.PROGRESS -> Astrava.Silver
    Tone.SUCCESS -> Astrava.Success
    Tone.ERROR -> Astrava.Danger
}

internal fun Modifier.astravaPanel(): Modifier =
    clip(Astrava.CardShape)
        .background(Astrava.PanelFill)
        .border(1.dp, Astrava.Edge, Astrava.CardShape)

/** The official emblem. The square artwork is shown whole, with softened corners only. */
@Composable
internal fun AstravaEmblem(size: Dp, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(id = R.drawable.ic_astrava_launcher),
        contentDescription = "ASTRAVA",
        modifier = modifier.size(size).clip(Astrava.ControlShape)
            .border(1.dp, Astrava.Line, Astrava.ControlShape)
    )
}

@Composable
internal fun SectionCard(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.astravaPanel().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(title.uppercase(), color = Astrava.Muted, style = MaterialTheme.typography.labelSmall)
        content()
    }
}

/** One label and value pair on a single row. */
@Composable
internal fun DataRow(label: String, value: String, valueColor: Color = Astrava.White) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(label, color = Astrava.Muted, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.width(10.dp))
        Text(
            value,
            modifier = Modifier.weight(1f),
            color = valueColor,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    busy: Boolean = false
) {
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = modifier.heightIn(min = Astrava.TouchTarget),
        shape = Astrava.ControlShape,
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Astrava.Silver,
            contentColor = Astrava.Midnight,
            disabledContainerColor = Astrava.Selected,
            disabledContentColor = Astrava.Muted
        )
    ) { ButtonContent(text, icon, busy) }
}

@Composable
internal fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    busy: Boolean = false
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = modifier.heightIn(min = Astrava.TouchTarget),
        shape = Astrava.ControlShape,
        border = BorderStroke(1.dp, if (enabled && !busy) Astrava.LineBright else Astrava.Line),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = Astrava.Raised,
            contentColor = Astrava.White,
            disabledContentColor = Astrava.Muted
        )
    ) { ButtonContent(text, icon, busy) }
}

@Composable
private fun ButtonContent(text: String, icon: ImageVector?, busy: Boolean) {
    if (busy) {
        CircularProgressIndicator(Modifier.size(16.dp), color = Astrava.Silver, strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
    } else if (icon != null) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
    }
    Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1)
}

/** Compact status pill with an icon, so state is not conveyed by color alone. */
@Composable
internal fun StatusChip(text: String, tone: Tone, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(Astrava.ControlShape)
            .background(Astrava.Midnight.copy(alpha = 0.7f))
            .border(1.dp, tone.color().copy(alpha = 0.35f), Astrava.ControlShape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToneIcon(tone, 14.dp)
        Spacer(Modifier.width(7.dp))
        Text(
            text,
            color = tone.color(),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ToneIcon(tone: Tone, size: Dp) {
    if (tone == Tone.PROGRESS) {
        CircularProgressIndicator(Modifier.size(size), color = Astrava.Silver, strokeWidth = 2.dp)
    } else {
        Icon(
            when (tone) {
                Tone.SUCCESS -> AstravaIcons.Check
                Tone.ERROR -> AstravaIcons.Alert
                else -> AstravaIcons.About
            },
            contentDescription = null,
            tint = tone.color(),
            modifier = Modifier.size(size)
        )
    }
}

@Composable
internal fun NoticeBanner(notice: Notice, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(Astrava.ControlShape)
            .background(notice.tone.color().copy(alpha = 0.08f))
            .border(1.dp, notice.tone.color().copy(alpha = 0.3f), Astrava.ControlShape)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToneIcon(notice.tone, 16.dp)
        Spacer(Modifier.width(10.dp))
        Text(notice.text, color = notice.tone.color(), style = MaterialTheme.typography.bodyMedium)
    }
}

/** Full-area message used for loading, empty, error and not-yet-available states. */
@Composable
internal fun StateView(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = AstravaIcons.About,
    tone: Tone = Tone.NEUTRAL,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        modifier.astravaPanel().padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
    ) {
        Box(
            Modifier.size(48.dp).clip(Astrava.ItemShape).background(Astrava.Raised),
            contentAlignment = Alignment.Center
        ) {
            if (tone == Tone.PROGRESS) {
                CircularProgressIndicator(Modifier.size(24.dp), color = Astrava.Silver, strokeWidth = 2.dp)
            } else {
                Icon(icon, contentDescription = null, tint = tone.color(), modifier = Modifier.size(24.dp))
            }
        }
        Text(title, color = Astrava.White, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(message, color = Astrava.Muted, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
        action?.invoke()
    }
}

/** Title, description and actions at the top of a library screen. */
@Composable
internal fun ScreenHeader(title: String, subtitle: String, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Astrava.White, style = MaterialTheme.typography.titleLarge)
            Text(subtitle, color = Astrava.Muted, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(Astrava.Gap))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) { actions() }
    }
}

@Composable
internal fun AstravaDialog(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.border(1.dp, Astrava.Edge, Astrava.CardShape),
        shape = Astrava.CardShape,
        containerColor = Astrava.Panel,
        titleContentColor = Astrava.White,
        textContentColor = Astrava.Silver,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = confirmEnabled,
                modifier = Modifier.heightIn(min = Astrava.TouchTarget),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = if (destructive) Astrava.Danger else Astrava.White
                )
            ) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = Astrava.TouchTarget),
                colors = ButtonDefaults.textButtonColors(contentColor = Astrava.Muted)
            ) { Text("CANCEL") }
        }
    )
}
