package com.aimdi.xtanative.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarColors
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A screen's top bar over content kept in a centred column [column] wide
 * (the reading column, or a settings page's): the bar's background still
 * spans the screen, but Back, the title and the actions stand over the
 * column, not at the window's far edges. Where the screen is no wider than
 * the column (a phone, a narrow window) it is the plain [TopAppBar]. A
 * title that takes more lines than the bar holds (a long name at a large text
 * size in a narrow window) makes the bar as much taller ([TextRoom.holding]).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ColumnTopAppBar(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    colors: TopAppBarColors = TopAppBarDefaults.topAppBarColors(),
    scrollBehavior: TopAppBarScrollBehavior? = null,
    column: Dp = ReadingColumn.MAX_WIDTH.dp,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val inset = ReadingColumn.inset(maxWidth.value, column.value).dp
        var titleHeight by remember { mutableIntStateOf(0) }
        val oneLine = TopAppBarDefaults.TopAppBarExpandedHeight.holdingText(TITLE_LINE, TITLE_AROUND)
        val asked = with(LocalDensity.current) { titleHeight.toDp() }
        TopAppBar(
            title = { Box(Modifier.atItsOwnHeight { titleHeight = it }) { title() } },
            navigationIcon = navigationIcon,
            actions = actions,
            expandedHeight = TextRoom.holding(oneLine.value, asked.value, TITLE_EDGES.value).dp,
            windowInsets = TopAppBarDefaults.windowInsets.add(WindowInsets(left = inset, right = inset)),
            colors = colors,
            scrollBehavior = scrollBehavior,
        )
    }
}

/** A bar's title's line (the theme's titleLarge) and the room round it: the bar grows from Material's 64 dp once a large text size needs it. */
private val TITLE_LINE = 24.dp
private val TITLE_AROUND = 16.dp

/** What a bar that grew to its title keeps above and below it. */
private val TITLE_EDGES = 8.dp

/**
 * A bar's title measured at the height it asks for, however low the bar, and
 * centred on the bar's own room; [onHeight] hears that height, px, so the
 * bar can grow to it.
 */
private fun Modifier.atItsOwnHeight(onHeight: (Int) -> Unit): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(maxHeight = Constraints.Infinity))
    onHeight(placeable.height)
    val height = placeable.height.coerceAtMost(constraints.maxHeight)
    layout(placeable.width, height) { placeable.placeRelative(0, (height - placeable.height) / 2) }
}

/**
 * [content], a row that belongs with a [ColumnTopAppBar] (a group's chips),
 * no wider than [column] and centred under it.
 */
@Composable
fun InBarColumn(column: Dp = ReadingColumn.MAX_WIDTH.dp, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.widthIn(max = column).fillMaxWidth()) { content() }
    }
}
