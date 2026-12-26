package dev.astrava.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

internal enum class Tone { NEUTRAL, PROGRESS, SUCCESS, ERROR }

/** Result of the last user action, shown until it is replaced or dismissed. */
internal data class Notice(val text: String, val tone: Tone)

/** Whether a library has been read from System Core. */
internal sealed interface LoadState {
    data object Loading : LoadState
    data object Ready : LoadState
    data class Failed(val message: String) : LoadState
}

internal fun Tone.color(): Color = when (this) {
    Tone.NEUTRAL, Tone.PROGRESS -> Astrava.Silver
    Tone.SUCCESS -> Astrava.Success
    Tone.ERROR -> Astrava.Danger
}

// ---------------------------------------------------------------- surfaces

/** A thin highlight along the top edge gives surfaces their depth without shadows. */
private fun Modifier.topHighlight(): Modifier = drawWithContent {
    drawContent()
    drawRect(
        brush = Brush.horizontalGradient(
            listOf(Color.Transparent, Astrava.Silver.copy(alpha = 0.28f), Color.Transparent)
        ),
        topLeft = Offset.Zero,
        size = Size(size.width * 0.7f, 1.dp.toPx())
    )
}

internal fun Modifier.astravaPanel(): Modifier =
    clip(Astrava.PanelShape)
        .background(Astrava.PanelFill)
        .border(1.dp, Astrava.Edge, Astrava.PanelShape)
        .topHighlight()

@Composable
internal fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier.astravaPanel().padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = Astrava.Silver, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(7.dp))
            }
            Text(title.uppercase(), color = Astrava.TextSecondary, style = MaterialTheme.typography.labelSmall)
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier.weight(1f).height(1.dp)
                    .background(Brush.horizontalGradient(listOf(Astrava.LineBright, Color.Transparent)))
            )
        }
        content()
    }
}

/** Framed tile holding an icon; used to give rows and headers a focal point. */
@Composable
internal fun IconTile(icon: ImageVector, size: Dp = 40.dp, tint: Color = Astrava.Silver) {
    Box(
        Modifier.size(size).clip(Astrava.TileShape)
            .background(Astrava.RaisedFill)
            .border(1.dp, Astrava.LineBright.copy(alpha = 0.7f), Astrava.TileShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.52f))
    }
}

/**
 * The one in-app rendering of the official emblem: a framed midnight tile with
 * the whole mark inset, so the tile's chamfered corners never touch it.
 */
@Composable
internal fun AstravaEmblem(size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.size(size).clip(Astrava.TileShape)
            .background(colorResource(R.color.astrava_midnight))
            .border(1.dp, Astrava.LineBright, Astrava.TileShape)
            .padding(size * 0.08f),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = R.drawable.ic_astra_emblem),
            contentDescription = "ASTRA",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )
    }
}

// ---------------------------------------------------------------- controls

/** Scales a control down slightly while it is held. */
@Composable
internal fun Modifier.pressScale(source: InteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(90), label = "press")
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** Clickable surface with pressed, hovered, focused and disabled states. */
@Composable
internal fun Tappable(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = Astrava.ItemShape,
    fill: Brush = Astrava.RaisedFill,
    pressedFill: Brush = fill,
    borderColor: Color = Astrava.Line,
    contentAlignment: Alignment = Alignment.CenterStart,
    content: @Composable () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val edge = if (enabled && (pressed || hovered || focused)) Astrava.Silver.copy(alpha = 0.8f) else borderColor
    Box(
        modifier.pressScale(source)
            .clip(shape)
            .background(if (pressed) pressedFill else fill)
            .border(1.dp, edge, shape)
            .clickable(
                interactionSource = source,
                indication = LocalIndication.current,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = contentAlignment,
        propagateMinConstraints = false
    ) { content() }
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
    val active = enabled && !busy
    val disabledFill = Brush.verticalGradient(listOf(Astrava.Secondary, Astrava.Secondary))
    Tappable(
        onClick = onClick,
        modifier = modifier.heightIn(min = Astrava.TouchTarget),
        enabled = active,
        shape = Astrava.ButtonShape,
        fill = if (active) Astrava.SilverFill else disabledFill,
        pressedFill = Astrava.SilverPressed,
        borderColor = if (active) Astrava.White else Astrava.Line,
        contentAlignment = Alignment.Center
    ) { ButtonContent(text, icon, busy, if (active) Astrava.Midnight else Astrava.TextSecondary) }
}

@Composable
internal fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    busy: Boolean = false,
    color: Color = Astrava.White
) {
    Tappable(
        onClick = onClick,
        modifier = modifier.heightIn(min = Astrava.TouchTarget),
        enabled = enabled && !busy,
        shape = Astrava.ButtonShape,
        borderColor = Astrava.LineBright,
        contentAlignment = Alignment.Center
    ) { ButtonContent(text, icon, busy, if (enabled) color else Astrava.TextSecondary) }
}

@Composable
private fun ButtonContent(text: String, icon: ImageVector?, busy: Boolean, color: Color) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(15.dp), color = color, strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = color, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** Square icon-only control with a spoken label. */
@Composable
internal fun IconAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color = Astrava.Silver
) {
    Tappable(
        onClick = onClick,
        modifier = Modifier.size(Astrava.TouchTarget),
        enabled = enabled,
        shape = Astrava.TileShape,
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (enabled) tint else Astrava.TextSecondary.copy(alpha = 0.35f),
            modifier = Modifier.size(18.dp)
        )
    }
}

// ---------------------------------------------------------------- feedback

/** Compact status label with an icon, so state is not conveyed by color alone. */
@Composable
internal fun StatusChip(text: String, tone: Tone, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(Astrava.ChipShape)
            .background(Astrava.Midnight.copy(alpha = 0.75f))
            .border(1.dp, tone.color().copy(alpha = 0.4f), Astrava.ChipShape)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToneIcon(tone, 12.dp)
        Spacer(Modifier.width(6.dp))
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
internal fun ToneIcon(tone: Tone, size: Dp) {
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
internal fun NoticeBanner(notice: Notice, onDismiss: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Astrava.TouchTarget).clip(Astrava.ItemShape)
            .background(Astrava.Elevated)
            .border(1.dp, notice.tone.color().copy(alpha = 0.45f), Astrava.ItemShape)
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToneIcon(notice.tone, 16.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            notice.text,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            color = notice.tone.color(),
            style = MaterialTheme.typography.bodyMedium
        )
        if (onDismiss != null && notice.tone != Tone.PROGRESS) {
            IconAction(AstravaIcons.Close, "Dismiss", onDismiss)
        }
    }
}

/** Full-area message for loading, empty, error and not-yet-available states. */
@Composable
internal fun StateView(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = AstravaIcons.About,
    tone: Tone = Tone.NEUTRAL,
    content: @Composable ColumnScope.() -> Unit = {}
) {
    Column(
        modifier.astravaPanel().padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
    ) {
        if (tone == Tone.PROGRESS) {
            CircularProgressIndicator(Modifier.size(34.dp), color = Astrava.Silver, strokeWidth = 2.dp)
        } else {
            FramedEmblemIcon(icon, tone.color())
        }
        Text(title, color = Astrava.White, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            message,
            modifier = Modifier.widthIn(max = 420.dp),
            color = Astrava.TextSecondary,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        content()
    }
}

/** An icon inside two nested chamfered frames. */
@Composable
internal fun FramedEmblemIcon(icon: ImageVector, tint: Color = Astrava.Silver) {
    Box(
        Modifier.size(68.dp).border(1.dp, Astrava.Line, Astrava.PanelShape).padding(8.dp),
        contentAlignment = Alignment.Center
    ) {
        IconTile(icon, 52.dp, tint)
    }
}

// ---------------------------------------------------------------- data

/** One label and value pair on a single row. */
@Composable
internal fun DataRow(label: String, value: String, valueColor: Color = Astrava.White) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(label, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall)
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

/** Large number with a caption. */
@Composable
internal fun StatBlock(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier.clip(Astrava.ItemShape)
            .background(Astrava.Midnight.copy(alpha = 0.55f))
            .border(1.dp, Astrava.Line, Astrava.ItemShape)
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(value, color = Astrava.White, style = MaterialTheme.typography.headlineSmall, maxLines = 1)
        Text(label, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1)
    }
}

/** Static proportion bar, 0..1. */
@Composable
internal fun Meter(fraction: Float, modifier: Modifier = Modifier) {
    Box(
        modifier.fillMaxWidth().height(6.dp).clip(Astrava.ChipShape).background(Astrava.Midnight)
    ) {
        Box(
            Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight()
                .background(Brush.horizontalGradient(listOf(Astrava.LineBright, Astrava.Silver)))
        )
    }
}

// ---------------------------------------------------------------- page chrome

@Composable
internal fun PageHeader(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon, 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Astrava.White, style = MaterialTheme.typography.titleLarge, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
            Text(subtitle, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(Astrava.Gap))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = actions
        )
    }
}

// ---------------------------------------------------------------- dialogs

@Composable
internal fun AstravaDialog(
    title: String,
    icon: ImageVector,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val progress by animateFloatAsState(if (shown) 1f else 0f, tween(160), label = "dialog")
        Column(
            Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
                .widthIn(max = 500.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = progress
                    scaleX = 0.96f + 0.04f * progress
                    scaleY = 0.96f + 0.04f * progress
                }
                .astravaPanel()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(icon, 36.dp, if (destructive) Astrava.Danger else Astrava.Silver)
                Spacer(Modifier.width(12.dp))
                Text(title, color = Astrava.White, style = MaterialTheme.typography.titleLarge)
            }
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                SecondaryButton("CANCEL", onDismiss)
                if (destructive) {
                    SecondaryButton(confirmLabel, onConfirm, icon = icon, color = Astrava.Danger,
                        enabled = confirmEnabled)
                } else {
                    PrimaryButton(confirmLabel, onConfirm, enabled = confirmEnabled)
                }
            }
        }
    }
}
