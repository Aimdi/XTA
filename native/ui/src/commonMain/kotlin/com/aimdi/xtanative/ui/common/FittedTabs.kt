package com.aimdi.xtanative.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.TabRow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp

/**
 * Whether a row of tabs shares its width evenly or scrolls sideways: Material's
 * [TabRow] cuts every label that is wider than its share, which a long word
 * (German, Arabic) or a large text size soon is.
 */
internal object TabFit {
    /** Room on each side of a tab's label, as Material's tab leaves it. */
    const val LABEL_PADDING = 16f

    /** Whether [count] tabs share [width] dp evenly with the widest label, [widest] dp, whole in its share. */
    fun fills(width: Float, widest: Float, count: Int): Boolean = count > 0 && width / count >= widest + 2 * LABEL_PADDING
}

/**
 * Tabs across the whole width where each of [labels] fits its share
 * ([TabFit.fills], measured in the tab's own style at the reader's text
 * size); otherwise a strip that scrolls sideways over a divider that still
 * runs to the edge. [tabs] draws one tab per label, in their order. Opaque,
 * so it can stand as a list's sticky header.
 */
@Composable
internal fun FittedTabRow(selected: Int, labels: List<String>, modifier: Modifier = Modifier, tabs: @Composable () -> Unit) {
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.titleSmall
    val density = LocalDensity.current
    val widest = remember(labels, style, density) {
        labels.maxOfOrNull { with(density) { measurer.measure(it, style, maxLines = 1).size.width.toDp().value } } ?: 0f
    }
    BoxWithConstraints(modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background)) {
        if (TabFit.fills(maxWidth.value, widest, labels.size)) {
            TabRow(selectedTabIndex = selected, containerColor = MaterialTheme.colorScheme.background, divider = { Hairline() }, tabs = tabs)
        } else {
            // Under the strip (clear over it), so the picked tab's line is drawn over it as the even row's is.
            Hairline(Modifier.align(Alignment.BottomStart).fillMaxWidth())
            ScrollableTabRow(selectedTabIndex = selected, edgePadding = 8.dp, containerColor = Color.Transparent, divider = {}, tabs = tabs)
        }
    }
}
