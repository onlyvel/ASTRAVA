package dev.astrava.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * The shared shape of ASTRA's managers: a list of items in a pane, and beside it
 * an inspector for the selected one. Where the screen is too narrow for both,
 * the list stands alone and the inspector's content opens as a dialog.
 */

/**
 * [list] is told whether the inspector is showing, so it knows how to open an item.
 * [inspector] is told whether it is short, so it can keep its actions to one row.
 */
@Composable
internal fun Workspace(
    modifier: Modifier,
    list: @Composable (Modifier, Boolean) -> Unit,
    inspector: @Composable (Modifier, Boolean) -> Unit
) {
    BoxWithConstraints(modifier) {
        val twoPane = maxWidth / LocalDensity.current.fontScale.coerceAtLeast(1f) >= 560.dp
        val side = if (maxWidth >= 840.dp) 344.dp else 292.dp
        val short = maxHeight < 420.dp
        if (twoPane) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(Astrava.Gap)) {
                list(Modifier.weight(1f).fillMaxHeight(), true)
                inspector(Modifier.width(side).fillMaxHeight(), short)
            }
        } else {
            list(Modifier.fillMaxSize(), false)
        }
    }
}

/** A pane with scrolling [content] and, pinned under it, the item's [actions]. */
@Composable
internal fun Inspector(
    modifier: Modifier,
    actions: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier.paneSurface()) {
        Column(
            Modifier.weight(1f).fillMaxWidth().pageScroll().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content
        )
        if (actions != null) {
            Column(
                Modifier.fillMaxWidth().hairlineAbove().padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = actions
            )
        }
    }
}

/** What an inspector is showing: the item's mark, its name and what it is. */
@Composable
internal fun InspectorTitle(
    icon: ImageVector,
    title: String,
    kind: String,
    trailing: @Composable () -> Unit = {}
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(44.dp).clip(Astrava.ItemShape).background(Astrava.Secondary),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = Astrava.White, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Astrava.White, style = MaterialTheme.typography.titleMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(kind, color = Astrava.TextSecondary, style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

// ---------------------------------------------------------------- tables

/** A column after the name. It is hidden while the table is narrower than [minTable]. */
internal data class TableColumn(val key: String, val title: String, val width: Dp, val minTable: Dp = 0.dp)

/** An empty [key] is the order System Core reports. */
internal data class SortState(val key: String, val ascending: Boolean) {
    /** Choosing the sorted column again turns it round. Dates and sizes start largest first. */
    fun toggled(column: String): SortState =
        if (column == key) copy(ascending = !ascending) else SortState(column, column == NAME_COLUMN)
}

internal const val NAME_COLUMN = "name"

/** The columns that fit a table of this width, with large system text taken into account. */
@Composable
internal fun visibleColumns(columns: List<TableColumn>, tableWidth: Dp): List<TableColumn> {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    return columns.filter { tableWidth / scale >= it.minTable }
}

/** Column names; each one sorts the table. */
@Composable
internal fun TableHeader(columns: List<TableColumn>, sort: SortState, onSort: (SortState) -> Unit) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    Row(
        Modifier.fillMaxWidth().hairlineBelow().padding(start = 44.dp, end = 22.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HeadCell("Name", NAME_COLUMN, sort, onSort, Modifier.weight(1f), Alignment.CenterStart)
        columns.forEach { column ->
            HeadCell(
                column.title, column.key, sort, onSort,
                Modifier.width(column.width * scale), Alignment.CenterEnd
            )
        }
    }
}

@Composable
private fun HeadCell(
    title: String,
    key: String,
    sort: SortState,
    onSort: (SortState) -> Unit,
    modifier: Modifier,
    alignment: Alignment
) {
    val active = sort.key == key
    val tick = rememberTapFeedback()
    Box(
        modifier.heightIn(min = 40.dp)
            .clickable(role = Role.Button, onClickLabel = "Sort by $title") {
                tick()
                onSort(sort.toggled(key))
            },
        contentAlignment = alignment
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = if (active) Astrava.White else Astrava.TextSecondary,
                style = MaterialTheme.typography.labelSmall, maxLines = 1)
            if (active) {
                Spacer(Modifier.width(3.dp))
                Icon(
                    if (sort.ascending) AstravaIcons.ArrowUp else AstravaIcons.ArrowDown,
                    contentDescription = if (sort.ascending) "ascending" else "descending",
                    tint = Astrava.Silver, modifier = Modifier.size(11.dp)
                )
            }
        }
    }
}

/** One item: its mark, name and note, then a cell per visible column. */
@Composable
internal fun TableRow(
    icon: ImageVector,
    title: String,
    cells: List<String>,
    columns: List<TableColumn>,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    note: String? = null,
    noteTone: Tone = Tone.NEUTRAL,
    enabled: Boolean = true
) {
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val tick = rememberTapFeedback()
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp)
            .facetPlate(selected)
            .hairlineBelow()
            .semantics(mergeDescendants = true) { this.selected = selected }
            .clickable(enabled = enabled, role = Role.Button) {
                tick()
                onClick()
            }
            .padding(start = 14.dp, end = 22.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) Astrava.White else Astrava.Silver,
            modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Astrava.White, style = MaterialTheme.typography.titleSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (note != null) {
                Text(
                    note,
                    color = if (noteTone == Tone.NEUTRAL) Astrava.TextSecondary else noteTone.color(),
                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        columns.forEachIndexed { index, column ->
            Text(
                cells.getOrElse(index) { "" },
                modifier = Modifier.width(column.width * scale),
                color = Astrava.TextSecondary,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ---------------------------------------------------------------- search

/** Narrows a list by name as the user types. */
@Composable
internal fun SearchField(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    focus: FocusRequester? = null
) {
    Row(
        modifier.heightIn(min = Astrava.TouchTarget)
            .clip(Astrava.ItemShape)
            .background(Astrava.Deck)
            .border(1.dp, Astrava.Line, Astrava.ItemShape),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicTextField(
            value = value,
            onValueChange = { onChange(it.take(60)) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = Astrava.White),
            cursorBrush = SolidColor(Astrava.Silver),
            modifier = Modifier.weight(1f)
                .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
                .semantics { contentDescription = label },
            decorationBox = { field ->
                Row(
                    Modifier.heightIn(min = Astrava.TouchTarget).padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(AstravaIcons.Search, contentDescription = null, tint = Astrava.TextSecondary,
                        modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty()) {
                            Text(label, color = Astrava.TextSecondary.copy(alpha = 0.7f),
                                style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                        }
                        field()
                    }
                }
            }
        )
        if (value.isNotEmpty()) IconAction(AstravaIcons.Close, "Clear search", { onChange("") })
    }
}
