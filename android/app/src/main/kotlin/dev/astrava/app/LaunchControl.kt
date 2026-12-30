package dev.astrava.app

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** A bar whose far end is cut at the angle of the emblem's right leg. */
private object BladeShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val radius = with(density) { 8.dp.toPx() }
        val run = size.height * FACET_SLANT
        return Outline.Generic(
            Path().apply {
                moveTo(radius, 0f)
                lineTo(size.width - run, 0f)
                lineTo(size.width, size.height)
                lineTo(radius, size.height)
                arcTo(Rect(0f, size.height - radius * 2, radius * 2, size.height), 90f, 90f, false)
                lineTo(0f, radius)
                arcTo(Rect(0f, 0f, radius * 2, radius * 2), 180f, 90f, false)
                close()
            }
        )
    }
}

/** The second facet, parallel to the blade's cut on both sides. */
private object FacetShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val run = size.height * FACET_SLANT
        return Outline.Generic(
            Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width - run, 0f)
                lineTo(size.width, size.height)
                lineTo(run, size.height)
                close()
            }
        )
    }
}

private val ControlHeight = 60.dp
private val FacetWidth = 70.dp

/**
 * The one primary action of the app. Its two facets close on each other while it
 * is held; [caption] is used only when the action is something other than play.
 */
@Composable
internal fun LaunchControl(
    title: String,
    caption: String?,
    icon: ImageVector,
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val tick = rememberTapFeedback()
    val gap by animateDpAsState(
        if (pressed) 1.dp else 5.dp, spring(dampingRatio = 0.6f, stiffness = 900f), label = "gap"
    )
    Row(
        modifier.height(IntrinsicSize.Min)
            .clickable(
                interactionSource = source,
                indication = null,
                enabled = !busy,
                role = Role.Button
            ) {
                tick()
                onClick()
            }
    ) {
        Column(
            Modifier.heightIn(min = ControlHeight).fillMaxHeight().widthIn(min = 252.dp)
                .background(if (pressed) Astrava.SilverPressed else Astrava.SilverFill, BladeShape)
                .border(1.dp, if (focused) Astrava.Success else Color.Transparent, BladeShape)
                .padding(start = 22.dp, end = 34.dp, top = 8.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(title, color = Astrava.Midnight, style = MaterialTheme.typography.headlineSmall, maxLines = 2)
            if (caption != null) {
                Text(caption, color = Astrava.Elevated, style = MaterialTheme.typography.bodySmall)
            }
        }
        Box(
            Modifier
                // Slides back over the blade's cut so the two edges stay [gap] apart.
                .offset { IntOffset((gap.toPx() - ControlHeight.toPx() * FACET_SLANT).roundToInt(), 0) }
                .width(FacetWidth).heightIn(min = ControlHeight).fillMaxHeight()
                .background(if (pressed) Astrava.Secondary else Astrava.Elevated, FacetShape)
                .border(1.dp, Astrava.Silver.copy(alpha = 0.7f), FacetShape),
            contentAlignment = Alignment.Center
        ) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(22.dp), color = Astrava.White, strokeWidth = 2.dp)
            } else {
                Icon(icon, contentDescription = null, tint = Astrava.White, modifier = Modifier.size(24.dp))
            }
        }
    }
}
