package com.aimdi.xtanative.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.ui.home.ReadList
import com.aimdi.xtanative.ui.home.movedByKeys
import com.aimdi.xtanative.ui.home.verticalScrollByKeys
import com.aimdi.xtanative.ui.theme.LocalDesignStyle

/**
 * [content] given [padding] with the room on either side that keeps a list
 * of posts in a centred column of [ReadingColumn.MAX_WIDTH] dp in a wide
 * window (reading_column.dart's ReadingColumn). The list itself still fills
 * the width, so the wheel and the scrollbar work across all of it. Given
 * the [list], the desktop's scrollbar stands at the window's end edge,
 * and the desktop's keys move it (Page Down, Space, Home …) and act on the
 * posts in it (Enter, l, b …).
 */
@Composable
fun WithReadingColumn(padding: PaddingValues, list: LazyListState? = null, content: @Composable (PaddingValues) -> Unit) {
    val direction = LocalLayoutDirection.current
    val columnMax = LocalDesignStyle.current.columnWidth.maxDp
    BoxWithConstraints(if (list != null) Modifier.movedByKeys(list) else Modifier) {
        val inset = ReadingColumn.inset(maxWidth.value, columnMax).dp
        val column = PaddingValues(
            start = padding.calculateStartPadding(direction) + inset,
            top = padding.calculateTopPadding(),
            end = padding.calculateEndPadding(direction) + inset,
            bottom = padding.calculateBottomPadding(),
        )
        if (list != null) ReadList(list) { content(column) } else content(column)
        if (list != null) {
            ListScrollbar(
                list,
                Modifier.align(Alignment.TopEnd).padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()),
            )
        }
    }
}

/**
 * A page read top to bottom that scrolls as a whole (an article, an archived
 * page): [content] in the centred reading column of a wide window, as the
 * lists of posts are ([WithReadingColumn]), inside [padding] and then
 * [inner]. The page itself fills the width, so the wheel works across all
 * of it, the desktop's scrollbar stands at its end edge, and the desktop's
 * keys move it ([verticalScrollByKeys]).
 */
@Composable
fun ReadingPage(padding: PaddingValues, inner: PaddingValues, content: @Composable ColumnScope.() -> Unit) {
    val scroll = rememberScrollState()
    val columnMax = LocalDesignStyle.current.columnWidth.maxDp
    BoxWithConstraints(Modifier.fillMaxSize().padding(padding)) {
        val inset = ReadingColumn.inset(maxWidth.value, columnMax).dp
        Column(Modifier.fillMaxSize().verticalScrollByKeys(scroll).padding(horizontal = inset).padding(inner), content = content)
        ColumnScrollbar(scroll, Modifier.align(Alignment.TopEnd))
    }
}

/**
 * [content] no wider than the active reading column plus [extra], centred in a
 * wide window: for a page that is a list of rows with its own bars, such as
 * Discover, whose search and rows would otherwise run across the screen.
 */
@Composable
fun CenteredPage(extra: Dp = 0.dp, content: @Composable () -> Unit) {
    val columnMax = LocalDesignStyle.current.columnWidth.maxDp
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val widthModifier = if (columnMax.isFinite()) Modifier.widthIn(max = columnMax.dp + extra) else Modifier
        Box(widthModifier.fillMaxSize()) { content() }
    }
}
