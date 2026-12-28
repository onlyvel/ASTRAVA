package dev.astrava.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CutCornerShape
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt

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

/** The one raised surface: a chamfered sheet with a short silver keel on its top edge. */
internal fun Modifier.astravaPanel(): Modifier =
    clip(Astrava.PanelShape)
        .background(Astrava.SheetFill)
        .border(1.dp, Astrava.Edge, Astrava.PanelShape)
        .drawWithContent {
            drawContent()
            drawRect(Astrava.Silver, Offset.Zero, Size(28.dp.toPx(), 2.dp.toPx()))
        }

/** A hairline along the bottom edge, for rows inside a surface. */
internal fun Modifier.hairlineBelow(visible: Boolean = true): Modifier =
    if (!visible) this else drawBehind {
        val stroke = 1.dp.toPx()
        drawRect(Astrava.Hairline, Offset(0f, size.height - stroke), Size(size.width, stroke))
    }

/** A slanted stroke at the angle of the emblem's legs; marks headings. */
@Composable
internal fun Slash(color: Color = Astrava.Silver, height: Dp = 11.dp) {
    Canvas(Modifier.size(height * 0.62f, height)) {
        val slant = size.width * 0.55f
        drawPath(
            Path().apply {
                moveTo(slant, 0f)
                lineTo(size.width, 0f)
                lineTo(size.width - slant, size.height)
                lineTo(0f, size.height)
                close()
            },
            color
        )
    }
}

/** Small capitals heading for a group of rows. */
@Composable
internal fun SectionHeading(text: String, modifier: Modifier = Modifier) {
    Row(modifier.semantics { heading() }, verticalAlignment = Alignment.CenterVertically) {
        Slash()
        Spacer(Modifier.width(8.dp))
        Text(text.uppercase(), color = Astrava.Silver, style = MaterialTheme.typography.labelSmall)
    }
}

/** A sheet holding one titled group. */
@Composable
internal fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier.astravaPanel().padding(horizontal = 16.dp, vertical = 14.dp)) {
        SectionHeading(title, Modifier.padding(bottom = 6.dp))
        content()
    }
}

/** Plate holding a line icon, for list rows. */
@Composable
internal fun IconTile(icon: ImageVector, size: Dp = 40.dp, tint: Color = Astrava.Silver) {
    Box(
        Modifier.size(size).clip(Astrava.TileShape).background(Astrava.Secondary),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

/** The official emblem, drawn as supplied with nothing around it. */
@Composable
internal fun AstravaEmblem(size: Dp, modifier: Modifier = Modifier, description: String? = "ASTRA") {
    Image(
        painter = painterResource(id = R.drawable.ic_astra_emblem),
        contentDescription = description,
        contentScale = ContentScale.Fit,
        modifier = modifier.size(size)
    )
}

// ---------------------------------------------------------------- controls

/** Scales a control down slightly while it is held. */
@Composable
internal fun Modifier.pressScale(source: InteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.55f, stiffness = 700f), label = "press")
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
    val tick = rememberTapFeedback()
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
                onClick = {
                    tick()
                    onClick()
                }
            ),
        contentAlignment = contentAlignment,
        propagateMinConstraints = false
    ) { content() }
}

private val NoFill = SolidColor(Color.Transparent)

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
    Tappable(
        onClick = onClick,
        modifier = modifier.heightIn(min = Astrava.TouchTarget),
        enabled = active,
        shape = Astrava.ButtonShape,
        fill = if (active) Astrava.SilverFill else SolidColor(Astrava.Secondary),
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
        fill = NoFill,
        pressedFill = SolidColor(Astrava.Secondary),
        borderColor = Astrava.LineBright,
        contentAlignment = Alignment.Center
    ) { ButtonContent(text, icon, busy, if (enabled) color else Astrava.TextSecondary.copy(alpha = 0.6f)) }
}

@Composable
private fun ButtonContent(text: String, icon: ImageVector?, busy: Boolean, color: Color) {
    Row(
        Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(16.dp), color = color, strokeWidth = 2.dp)
            Spacer(Modifier.width(9.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(9.dp))
        }
        Text(text, color = color, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 2)
    }
}

/** Icon-only control with a spoken label; its outline appears only while it is used. */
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
        fill = NoFill,
        pressedFill = SolidColor(Astrava.Secondary),
        borderColor = Color.Transparent,
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (enabled) tint else Astrava.TextSecondary.copy(alpha = 0.35f),
            modifier = Modifier.size(20.dp)
        )
    }
}

// ---------------------------------------------------------------- feedback

/** Status as an icon and words, so state is not conveyed by color alone. */
@Composable
internal fun StatusChip(text: String, tone: Tone, modifier: Modifier = Modifier) {
    Row(modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        ToneIcon(tone, 13.dp)
        Spacer(Modifier.width(7.dp))
        Text(
            text,
            color = if (tone == Tone.NEUTRAL) Astrava.TextSecondary else tone.color(),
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

/** Outcome of the last action: a bar in the tone's color, the words, a way to dismiss. */
@Composable
internal fun NoticeBanner(notice: Notice, onDismiss: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Astrava.TouchTarget).clip(Astrava.ItemShape)
            .background(Astrava.Elevated)
            .drawBehind { drawRect(notice.tone.color(), size = Size(3.dp.toPx(), size.height)) }
            .padding(start = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToneIcon(notice.tone, 16.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            notice.text,
            modifier = Modifier.weight(1f).padding(vertical = 10.dp),
            color = Astrava.White,
            style = MaterialTheme.typography.bodyMedium
        )
        if (onDismiss != null && notice.tone != Tone.PROGRESS) {
            IconAction(AstravaIcons.Close, "Dismiss", onDismiss)
        } else {
            Spacer(Modifier.width(12.dp))
        }
    }
}

/** Full-area message for loading, empty and error states. */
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
        modifier.padding(horizontal = 24.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
    ) {
        if (tone == Tone.PROGRESS) {
            CircularProgressIndicator(Modifier.size(32.dp), color = Astrava.Silver, strokeWidth = 2.dp)
        } else {
            VoxelMedallion(icon, 96.dp, tone.color())
        }
        Spacer(Modifier.height(2.dp))
        Text(title, color = Astrava.White, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(
            message,
            modifier = Modifier.widthIn(max = 360.dp),
            color = Astrava.TextSecondary,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(4.dp))
        content()
    }
}

// ---------------------------------------------------------------- data

/** One label and value pair; rows are separated by hairlines. */
@Composable
internal fun DataRow(
    label: String,
    value: String,
    valueColor: Color = Astrava.White,
    divider: Boolean = true,
    icon: ImageVector? = null
) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}
            .hairlineBelow(divider).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Astrava.Silver, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(label, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.width(12.dp))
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

/** Large figure with a caption. */
@Composable
internal fun StatBlock(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(value, color = Astrava.White, style = MaterialTheme.typography.headlineMedium, maxLines = 1)
        Text(label, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall, maxLines = 1)
    }
}

/** Proportion bar, 0..1, cut into blocks. */
@Composable
internal fun Meter(fraction: Float, modifier: Modifier = Modifier) {
    val shown = fraction.coerceIn(0f, 1f)
    Canvas(
        modifier.fillMaxWidth().height(7.dp)
            .progressSemantics(shown)
    ) {
        val blocks = 28
        val gap = 2.dp.toPx()
        val width = (size.width - gap * (blocks - 1)) / blocks
        val filled = if (shown <= 0f) 0 else (shown * blocks).roundToInt().coerceAtLeast(1)
        for (index in 0 until blocks) {
            drawRect(
                if (index < filled) Astrava.Silver else Astrava.Secondary,
                topLeft = Offset(index * (width + gap), 0f),
                size = Size(width, size.height)
            )
        }
    }
}

// ---------------------------------------------------------------- page chrome

/** Title and one line of context, ruled off from the page with a silver lead. */
@Composable
internal fun PageHeader(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        Modifier.fillMaxWidth()
            .drawBehind {
                val stroke = 1.dp.toPx()
                drawRect(Astrava.Hairline, Offset(0f, size.height - stroke), Size(size.width, stroke))
                drawRect(Astrava.Silver, Offset(0f, size.height - stroke * 2), Size(40.dp.toPx(), stroke * 2))
            }
            .padding(bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(44.dp).clip(Astrava.TileShape).background(Astrava.RaisedFill)
                .border(1.dp, Astrava.Silver.copy(alpha = 0.35f), Astrava.TileShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Astrava.White, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AstravaDialog(
    title: String,
    icon: ImageVector,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmEnabled: Boolean = true,
    destructive: Boolean = false,
    dismissLabel: String = "CANCEL",
    // Extra buttons beside the confirm one; closing then moves to the title bar.
    actions: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val progress by animateFloatAsState(if (shown) 1f else 0f, tween(160), label = "dialog")
        Column(
            Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
                .widthIn(max = 480.dp)
                .fillMaxWidth()
                .graphicsLayer {
                    alpha = progress
                    scaleX = 0.97f + 0.03f * progress
                    scaleY = 0.97f + 0.03f * progress
                }
                .astravaPanel()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().hairlineBelow().padding(bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(icon, contentDescription = null, tint = if (destructive) Astrava.Danger else Astrava.Silver,
                    modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text(title, modifier = Modifier.weight(1f).semantics { heading() }, color = Astrava.White,
                    style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (actions != null) IconAction(AstravaIcons.Close, "Close", onDismiss)
            }
            Column(
                Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content
            )
            // Wraps onto a second line rather than squeezing with large text.
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (actions != null) actions() else SecondaryButton(dismissLabel, onDismiss)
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

// ---------------------------------------------------------------- panes

/** The secondary column beside a list: set off by a single rule, not another box. */
@Composable
internal fun SidePane(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.drawBehind { drawRect(Astrava.Hairline, size = Size(1.dp.toPx(), size.height)) }
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

/**
 * One row of a list that reads as a single sheet. [first] and [last] shape the
 * sheet's ends; [marked] draws the silver bar of the current item.
 */
internal fun Modifier.sheetRow(first: Boolean, last: Boolean, marked: Boolean = false): Modifier {
    val shape = CutCornerShape(topEnd = if (first) 16.dp else 0.dp)
    return clip(shape)
        .background(if (marked) Astrava.Elevated else Astrava.Surface)
        .drawBehind {
            if (first) drawRect(Astrava.Silver, size = Size(28.dp.toPx(), 2.dp.toPx()))
            if (marked) drawRect(Astrava.Silver, size = Size(3.dp.toPx(), size.height))
        }
        .hairlineBelow(!last)
}

/** A selectable filter or sort choice. */
@Composable
internal fun ChoiceChip(text: String, selected: Boolean, onClick: () -> Unit, icon: ImageVector? = null) {
    Tappable(
        onClick = onClick,
        modifier = Modifier.heightIn(min = 40.dp).semantics { this.selected = selected },
        shape = Astrava.ButtonShape,
        fill = if (selected) Astrava.SilverFill else Astrava.RaisedFill,
        borderColor = if (selected) Astrava.White else Astrava.Line,
        contentAlignment = Alignment.Center
    ) {
        val color = if (selected) Astrava.Midnight else Astrava.Silver
        Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(7.dp))
            }
            Text(text, color = color, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}
