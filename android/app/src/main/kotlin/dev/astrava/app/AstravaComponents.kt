package dev.astrava.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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

internal fun plural(count: Int, noun: String): String = "$count $noun${if (count == 1) "" else "s"}"

// ---------------------------------------------------------------- the facet

/** Horizontal run of the emblem's right leg per unit of height (about 20 degrees). */
internal const val FACET_SLANT = 0.364f

/** A bar with rounded leading corners whose far end is cut like the emblem's right leg. */
internal fun bladePath(size: Size, radius: Float): Path {
    val run = size.height * FACET_SLANT
    return Path().apply {
        moveTo(radius, 0f)
        lineTo(size.width - run, 0f)
        lineTo(size.width, size.height)
        lineTo(radius, size.height)
        arcTo(Rect(0f, size.height - radius * 2, radius * 2, size.height), 90f, 90f, false)
        lineTo(0f, radius)
        arcTo(Rect(0f, 0f, radius * 2, radius * 2), 180f, 90f, false)
        close()
    }
}

/** Marks the current destination or row: a blade-shaped plate with its cut edge lit. */
internal fun Modifier.facetPlate(selected: Boolean): Modifier =
    if (!selected) this else drawBehind {
        drawPath(bladePath(size, 6.dp.toPx()), Astrava.Secondary)
        val stroke = 2.dp.toPx()
        drawLine(
            Astrava.Silver,
            Offset(size.width - size.height * FACET_SLANT - stroke / 2f, 0f),
            Offset(size.width - stroke / 2f, size.height),
            strokeWidth = stroke
        )
    }

// ---------------------------------------------------------------- surfaces

/** A flat pane that lists and inspectors sit on. */
internal fun Modifier.paneSurface(): Modifier =
    clip(Astrava.PanelShape)
        .background(Astrava.Pane)
        .border(1.dp, Astrava.Line, Astrava.PanelShape)

/** A floating surface such as a dialog. */
internal fun Modifier.astravaPanel(): Modifier =
    clip(Astrava.PanelShape)
        .background(Astrava.Surface)
        .border(1.dp, Astrava.LineBright, Astrava.PanelShape)

/** A hairline along the bottom edge, for rows inside a surface. */
internal fun Modifier.hairlineBelow(visible: Boolean = true): Modifier =
    if (!visible) this else drawBehind {
        val stroke = 1.dp.toPx()
        drawRect(Astrava.Hairline, Offset(0f, size.height - stroke), Size(size.width, stroke))
    }

internal fun Modifier.hairlineAbove(): Modifier = drawBehind {
    drawRect(Astrava.Hairline, size = Size(size.width, 1.dp.toPx()))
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
internal fun Modifier.pressScale(source: InteractionSource, amount: Float = 0.97f): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) amount else 1f, spring(dampingRatio = 0.6f, stiffness = 800f), label = "press"
    )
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
    fill: Brush = SolidColor(Astrava.Elevated),
    pressedFill: Brush = SolidColor(Astrava.Secondary),
    borderColor: Color = Astrava.Line,
    contentAlignment: Alignment = Alignment.CenterStart,
    content: @Composable () -> Unit
) {
    val source = remember { MutableInteractionSource() }
    val tick = rememberTapFeedback()
    val pressed by source.collectIsPressedAsState()
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val edge = if (enabled && (hovered || focused)) Astrava.Silver else borderColor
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
        fill = if (active) Astrava.SilverFill else SolidColor(Astrava.Secondary),
        pressedFill = Astrava.SilverPressed,
        borderColor = Color.Transparent,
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
        fill = NoFill,
        borderColor = Astrava.LineBright,
        contentAlignment = Alignment.Center
    ) { ButtonContent(text, icon, busy, if (enabled) color else Astrava.TextSecondary.copy(alpha = 0.55f)) }
}

@Composable
private fun ButtonContent(text: String, icon: ImageVector?, busy: Boolean, color: Color) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(16.dp), color = color, strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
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
        fill = NoFill,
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

// ---------------------------------------------------------------- tabs

internal data class Segment(val key: String, val label: String, val count: Int? = null)

/** A row of views over one list. The current one is underlined. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SegmentedTabs(
    segments: List<Segment>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val tick = rememberTapFeedback()
    val scroll = rememberScrollState()
    val current = remember { BringIntoViewRequester() }
    LaunchedEffect(selected) {
        // The tab has no position to scroll to until it has been laid out once.
        withFrameNanos { }
        current.bringIntoView()
    }
    Row(
        modifier
            // The edge fades where more views continue off screen.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val fade = 32.dp.toPx()
                if (scroll.canScrollBackward) {
                    drawRect(
                        Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), 0f, fade),
                        blendMode = BlendMode.DstIn
                    )
                }
                if (scroll.canScrollForward) {
                    drawRect(
                        Brush.horizontalGradient(
                            listOf(Color.Black, Color.Transparent), size.width - fade, size.width
                        ),
                        blendMode = BlendMode.DstIn
                    )
                }
            }
            .horizontalScroll(scroll)
    ) {
        segments.forEach { segment ->
            val active = segment.key == selected
            val color = if (active) Astrava.White else Astrava.TextSecondary
            Row(
                Modifier.heightIn(min = Astrava.TouchTarget)
                    .then(if (active) Modifier.bringIntoViewRequester(current) else Modifier)
                    .selectable(selected = active, role = Role.Tab) {
                        tick()
                        onSelect(segment.key)
                    }
                    .drawBehind {
                        if (active) {
                            val stroke = 2.dp.toPx()
                            val inset = 12.dp.toPx()
                            drawRect(
                                Astrava.Silver,
                                Offset(inset, size.height - stroke),
                                Size(size.width - inset * 2, stroke)
                            )
                        }
                    }
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(segment.label, color = color, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                if (segment.count != null) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        segment.count.toString(),
                        color = if (active) Astrava.Silver else Astrava.TextSecondary.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- feedback

/** Status as an icon and words, so state is not conveyed by color alone. */
@Composable
internal fun StatusChip(text: String, tone: Tone, modifier: Modifier = Modifier) {
    Row(modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        ToneIcon(tone, 14.dp)
        Spacer(Modifier.width(6.dp))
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
            .padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ToneIcon(notice.tone, 16.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            notice.text,
            modifier = Modifier.weight(1f).padding(vertical = 8.dp),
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

/**
 * Message for an empty, loading or failed area. Set flush left: it reads as part
 * of the page rather than a poster in the middle of it.
 */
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
        modifier.padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)
    ) {
        if (tone == Tone.PROGRESS) {
            CircularProgressIndicator(Modifier.size(28.dp), color = Astrava.Silver, strokeWidth = 2.dp)
        } else {
            Icon(icon, contentDescription = null, tint = tone.color(), modifier = Modifier.size(36.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(title, color = Astrava.White, style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.semantics { heading() })
        Text(
            message,
            modifier = Modifier.widthIn(max = 380.dp),
            color = Astrava.TextSecondary,
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(4.dp))
        content()
    }
}

// ---------------------------------------------------------------- data

/** Title of a group of rows. */
@Composable
internal fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            modifier = Modifier.weight(1f).semantics { heading() },
            color = Astrava.Silver,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        trailing()
    }
}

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
            .hairlineBelow(divider).padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = Astrava.TextSecondary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(label, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            modifier = Modifier.weight(1f),
            color = valueColor,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.End,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Proportion bar, 0..1. */
@Composable
internal fun Meter(fraction: Float, modifier: Modifier = Modifier) {
    val shown = fraction.coerceIn(0f, 1f)
    Box(
        modifier.fillMaxWidth().height(6.dp).progressSemantics(shown).drawBehind {
            val radius = CornerRadius(size.height / 2f)
            drawRoundRect(Astrava.Secondary, cornerRadius = radius)
            if (shown > 0f) {
                drawRoundRect(
                    Astrava.Silver,
                    size = Size((size.width * shown).coerceAtLeast(size.height), size.height),
                    cornerRadius = radius
                )
            }
        }
    )
}

// ---------------------------------------------------------------- page chrome

/** Set on pages that were opened from another page, which their header returns to. */
internal val LocalBack = compositionLocalOf<(() -> Unit)?> { null }

/** Page title, one line of context and the page's actions. */
@Composable
internal fun PageHeader(
    title: String,
    subtitle: String,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val back = LocalBack.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = Astrava.TouchTarget),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (back != null) {
            IconAction(AstravaIcons.Back, "Back", back)
            Spacer(Modifier.width(4.dp))
        }
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { heading() }) {
            Text(title, color = Astrava.White, style = MaterialTheme.typography.titleLarge, maxLines = 1,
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
    dismissLabel: String = "Cancel",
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
