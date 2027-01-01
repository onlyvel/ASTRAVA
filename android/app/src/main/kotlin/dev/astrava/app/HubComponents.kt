package dev.astrava.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.astrava.diagnostics.AstraLog
import dev.astrava.download.DownloadItem
import dev.astrava.download.DownloadState
import java.util.Locale

/** The head of a section with several views: the views on the left, actions on the right. */
@Composable
internal fun TabbedHeader(
    segments: List<Segment>,
    selected: String,
    onSelect: (String) -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Astrava.TouchTarget),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SegmentedTabs(segments, selected, onSelect, Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = actions
        )
    }
}

/** A picture from the catalog or GitHub; shows [fallback] until, or unless, it arrives. */
@Composable
internal fun RemoteImage(
    url: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    description: String? = null,
    fallback: ImageVector = AstravaIcons.Cube,
    fill: Boolean = true
) {
    val images = (LocalContext.current.applicationContext as AstravaApplication).runtime.images
    // Twice the dp size is sharp on any phone without decoding the original.
    val pixels = (size.value * 2.5f).toInt()
    val bitmap by produceState(url?.let { images.cached(it, pixels) }, url) {
        value = url?.let { images.load(it, pixels) }
    }
    Box(modifier.clip(Astrava.ItemShape).background(Astrava.Secondary), contentAlignment = Alignment.Center) {
        val shown = bitmap
        if (shown != null) {
            Image(
                shown.asImageBitmap(), description, Modifier.fillMaxSize(),
                contentScale = if (fill) ContentScale.Crop else ContentScale.Fit
            )
        } else {
            Icon(fallback, contentDescription = description, tint = Astrava.Silver, modifier = Modifier.padding(size / 4))
        }
    }
}

/** 950, 12.4k, 3.1M. */
internal fun formatCount(count: Long): String = when {
    count < 1_000 -> count.toString()
    count < 1_000_000 -> String.format(Locale.US, "%.1fk", count / 1_000.0).replace(".0k", "k")
    else -> String.format(Locale.US, "%.1fM", count / 1_000_000.0).replace(".0M", "M")
}

/** Opens a web page in the browser; false when nothing on the device can. */
internal fun Context.openWeb(url: String): Boolean = try {
    require(url.startsWith("https://"))
    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (error: IllegalArgumentException) {
    AstraLog.error("Refused to open $url", error)
    false
}

/** A choice in a short list, such as a category; the current one carries the facet. */
@Composable
internal fun ChoiceRow(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val tick = rememberTapFeedback()
    Row(
        modifier.heightIn(min = Astrava.TouchTarget)
            .facetPlate(selected)
            .selectable(selected = selected, role = Role.RadioButton) {
                tick()
                onClick()
            }
            .padding(start = 12.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = if (selected) Astrava.White else Astrava.TextSecondary,
            style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A labelled text field in ASTRA's style, with its problem underneath. */
@Composable
internal fun FormField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    problem: String? = null,
    hint: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    keyboard: KeyboardType = KeyboardType.Text
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        shape = Astrava.ItemShape,
        singleLine = singleLine,
        minLines = minLines,
        isError = problem != null,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        supportingText = (problem ?: hint)?.let { text -> { Text(text) } },
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedBorderColor = Astrava.LineBright,
            focusedContainerColor = Astrava.Deck,
            unfocusedContainerColor = Astrava.Deck,
            errorContainerColor = Astrava.Deck
        )
    )
}

private val Link = Regex("\\[([^\\]]*)]\\([^)]*\\)")
private val Picture = Regex("!\\[[^\\]]*]\\([^)]*\\)")
private val Html = Regex("</?[a-zA-Z][^>]*>|<!--.*?-->")
private val Emphasis = Regex("\\*\\*(.+?)\\*\\*|`([^`]+)`")

private fun inline(text: String): AnnotatedString = buildAnnotatedString {
    val plain = Link.replace(text) { it.groupValues[1] }
    var end = 0
    Emphasis.findAll(plain).forEach { match ->
        append(plain.substring(end, match.range.first))
        val bold = match.groupValues[1]
        if (bold.isNotEmpty()) {
            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = Astrava.White)) { append(bold) }
        } else {
            withStyle(SpanStyle(fontFamily = FontFamily.Monospace, color = Astrava.Silver)) { append(match.groupValues[2]) }
        }
        end = match.range.last + 1
    }
    append(plain.substring(end))
}

private enum class BlockKind { HEADING, BULLET, TEXT, CODE }

private fun blocks(text: String): List<Pair<BlockKind, String>> {
    val result = mutableListOf<Pair<BlockKind, String>>()
    var code = false
    var paragraph = false
    for (raw in text.lineSequence().take(600)) {
        if (raw.trimStart().startsWith("```")) {
            code = !code
            paragraph = false
            continue
        }
        if (code) {
            result += BlockKind.CODE to raw
            continue
        }
        val line = Html.replace(Picture.replace(raw, ""), "").trim()
        when {
            line.isEmpty() -> paragraph = false
            line.startsWith("#") -> {
                result += BlockKind.HEADING to line.trimStart('#').trim()
                paragraph = false
            }
            line.startsWith("- ") || line.startsWith("* ") -> {
                result += BlockKind.BULLET to line.drop(2)
                paragraph = false
            }
            paragraph -> result[result.lastIndex] = BlockKind.TEXT to "${result.last().second} $line"
            else -> {
                result += BlockKind.TEXT to line
                paragraph = true
            }
        }
    }
    return result
}

/**
 * The part of Markdown creators actually write: headings, lists, bold and code.
 * Pictures and raw HTML are left out and links show their text, so reading a
 * description contacts nobody.
 */
@Composable
internal fun PlainMarkdown(text: String, modifier: Modifier = Modifier) {
    val parsed = remember(text) { blocks(text) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        parsed.forEach { (kind, line) ->
            when (kind) {
                BlockKind.HEADING -> Text(inline(line), color = Astrava.White, style = MaterialTheme.typography.titleSmall)
                BlockKind.BULLET -> Row {
                    Text("•", color = Astrava.Silver, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.width(8.dp))
                    Text(inline(line), color = Astrava.TextSecondary, style = MaterialTheme.typography.bodyMedium)
                }
                BlockKind.TEXT -> Text(inline(line), color = Astrava.TextSecondary, style = MaterialTheme.typography.bodyMedium)
                BlockKind.CODE -> Text(
                    line,
                    modifier = Modifier.fillMaxWidth().background(Astrava.Deck).padding(horizontal = 8.dp),
                    color = Astrava.Silver,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace)
                )
            }
        }
    }
}

/** What a download is doing: its words, and how far it has got. */
@Composable
internal fun DownloadProgress(item: DownloadItem) {
    val total = item.spec.size
    val state = item.state
    val text = when (state) {
        DownloadState.Queued -> "Waiting for the download before it"
        is DownloadState.Running ->
            if (total > 0) "${formatBytes(state.bytes)} of ${formatBytes(total)}" else formatBytes(state.bytes)
        DownloadState.Importing -> "Checking the file and adding it to your library"
        is DownloadState.Paused -> state.reason ?: "Paused at ${formatBytes(state.bytes)}"
        is DownloadState.Failed -> state.message
        is DownloadState.Done -> state.message
    }
    val color = when (state) {
        is DownloadState.Failed -> Astrava.Danger
        is DownloadState.Done -> Astrava.Success
        else -> Astrava.TextSecondary
    }
    val arrived = when (state) {
        is DownloadState.Running -> state.bytes
        is DownloadState.Paused -> state.bytes
        else -> null
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (arrived != null && total > 0) Meter((arrived.toDouble() / total).toFloat())
        Text(text, color = color, style = MaterialTheme.typography.bodySmall)
    }
}

/** The controls that apply to a download in its current state. */
@Composable
internal fun DownloadControls(
    item: DownloadItem,
    onResume: (String) -> Unit,
    onPause: (String) -> Unit,
    onCancel: (String) -> Unit
) {
    val id = item.spec.id
    val state = item.state
    Row(verticalAlignment = Alignment.CenterVertically) {
        when (state) {
            DownloadState.Queued, is DownloadState.Running ->
                IconAction(AstravaIcons.Pause, "Pause download", { onPause(id) })
            is DownloadState.Paused -> IconAction(AstravaIcons.Play, "Resume download", { onResume(id) })
            is DownloadState.Failed ->
                if (state.canRetry) IconAction(AstravaIcons.Refresh, "Try again", { onResume(id) })
            DownloadState.Importing, is DownloadState.Done -> Unit
        }
        if (state !is DownloadState.Importing) {
            val finished = state is DownloadState.Failed || state is DownloadState.Done
            IconAction(AstravaIcons.Close, if (finished) "Dismiss" else "Cancel download", { onCancel(id) })
        }
    }
}
