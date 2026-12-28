package dev.astrava.app

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.ScrollAxisRange
import androidx.compose.ui.semantics.scrollBy
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.verticalScrollAxisRange
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt

/**
 * Vertical scrolling for page content, clipped exactly to its own bounds.
 *
 * Used instead of `verticalScroll`, whose clip is widened by 30 dp on each side:
 * on the API 34 emulator that widened clip landed 30 dp short on the right and cut
 * off pages opened after the Device page.
 */
@Composable
internal fun Modifier.pageScroll(): Modifier {
    var offset by rememberSaveable { mutableFloatStateOf(0f) }
    val range = remember { mutableFloatStateOf(0f) }
    val scroll = rememberScrollableState { delta ->
        val next = (offset + delta).coerceIn(0f, range.floatValue)
        val used = next - offset
        offset = next
        used
    }
    return semantics {
        verticalScrollAxisRange = ScrollAxisRange(value = { offset }, maxValue = { range.floatValue })
        scrollBy { _, y ->
            scroll.dispatchRawDelta(y)
            true
        }
    }
        .clipToBounds()
        .scrollable(scroll, Orientation.Vertical, reverseDirection = true)
        .layout { measurable, constraints ->
            val content = measurable.measure(constraints.copy(maxHeight = Constraints.Infinity))
            val height = content.height.coerceAtMost(constraints.maxHeight)
            val hidden = (content.height - height).toFloat()
            range.floatValue = hidden
            layout(content.width, height) {
                content.placeRelative(0, -offset.coerceIn(0f, hidden).roundToInt())
            }
        }
}
