package com.aimdi.xtanative.ui.home

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import com.aimdi.xtanative.ui.common.LocalReducedMotion
import com.aimdi.xtanative.ui.common.scrollToTop
import com.aimdi.xtanative.ui.plugins.ScrollsToTop

/**
 * How often the reader tapped the place on Home's bar of the page shown again
 * (home_screen.dart's _onBarDestination): each page of the bar is given its
 * own count. A screen of its own beside the desktop's wide frame is given
 * how often its row of the frame's column was tapped again while it was
 * shown; any other, 0.
 */
val LocalBarRetap = compositionLocalOf { 0 }

/**
 * The bar's place tapped again on this page: [list] back to the top, or,
 * already there, [atTop] (Discover's search takes the focus). The same for
 * the row of the wide frame's column of a screen shown on its own
 * ([LocalBarRetap]).
 */
@Composable
fun RetapsToTop(list: LazyListState, atTop: () -> Unit = {}) {
    val reduced = LocalReducedMotion.current
    val onTop by rememberUpdatedState(atTop)
    ScrollsToTop(LocalBarRetap.current) {
        if (list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0) onTop() else list.scrollToTop(reduced)
    }
}

/** A list's state that goes back to the top when Home's bar is tapped again on its page ([RetapsToTop]). */
@Composable
fun rememberRetappedList(): LazyListState = rememberLazyListState().also { RetapsToTop(it) }

/**
 * [content] told its own tab was tapped again ([retaps], a count that only
 * grows) as its place on the bar is ([LocalBarRetap]): the lists in it go
 * back to the top for either, as a reader's tabs do.
 */
@Composable
fun TabRetaps(retaps: Int, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBarRetap provides LocalBarRetap.current + retaps, content = content)
}

/**
 * Re-tap counts by id (a bar page's, a screen's place in the navigation),
 * counts that only grow: what [LocalBarRetap] is given. They are saved with
 * the screen that keeps them, as the lists keep the last count they answered
 * ([ScrollsToTop]): counted again from nothing, a re-tap would do nothing
 * until the count passed the old one.
 */
internal object RetapCounts {
    /** [counts] with [id]'s one more. */
    fun tapped(counts: Map<String, Int>, id: String): Map<String, Int> = counts + (id to (counts[id] ?: 0) + 1)

    /**
     * [counts] of the ids still in [live] alone; [counts] itself when none
     * has gone, or [live] is empty (a navigation whose graph is not set yet,
     * as the screens come back, has lost none of them).
     */
    fun kept(counts: Map<String, Int>, live: Collection<String>): Map<String, Int> =
        live.toSet().let { ids -> if (ids.isEmpty() || counts.keys.all { it in ids }) counts else counts.filterKeys { it in ids } }

    /** The counts as a recreated screen keeps them (rememberSaveable). */
    val saver: Saver<MutableState<Map<String, Int>>, ArrayList<String>> = Saver(
        save = { state -> ArrayList(state.value.flatMap { (id, n) -> listOf(id, n.toString()) }) },
        restore = { saved -> mutableStateOf(saved.chunked(2).mapNotNull { (id, n) -> n.toIntOrNull()?.let { id to it } }.toMap()) },
    )
}
