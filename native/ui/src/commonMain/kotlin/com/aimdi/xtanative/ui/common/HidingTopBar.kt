package com.aimdi.xtanative.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.TopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Constraints
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aimdi.xtanative.store.settings.ThemePrefs
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * A top bar's scroll behaviour: with [hideOnScroll] (Theme's switch, as
 * Home's bars follow it) it leaves as the page under it scrolls down and comes
 * back as it scrolls up, except while a screen reader is on, which keeps it
 * where it was found. While motion is reduced, a bar let go halfway settles at
 * once instead of sliding the rest of the way.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberHidingTopBar(hideOnScroll: Boolean): TopAppBarScrollBehavior {
    val reader = rememberScreenReaderOn()
    val reduced = LocalReducedMotion.current
    return when {
        !hideOnScroll || reader -> TopAppBarDefaults.pinnedScrollBehavior()
        reduced -> TopAppBarDefaults.enterAlwaysScrollBehavior(snapAnimationSpec = snap())
        else -> TopAppBarDefaults.enterAlwaysScrollBehavior()
    }
}

/** [rememberHidingTopBar] for a screen outside Home, following Theme's switch in the reader's settings. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberReadingTopBar(): TopAppBarScrollBehavior {
    val settings = LocalSettingsStore.current.state.collectAsStateWithLifecycle()
    val hides by remember(settings) { derivedStateOf { settings.value?.get(ThemePrefs.hideNavigationOnScroll) != false } }
    return rememberHidingTopBar(hides)
}

/**
 * The bar [bar] moves, back in full as the keyboard's focus comes into it
 * (what this is on): a control the keys reach (Tab from the desktop frame
 * onto the page's bar, [pageBar], or Shift+Tab up out of the page) is never
 * one hidden above the page, clipped to nothing. It slides back, or is there
 * at once while motion is reduced.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun Modifier.showsBarOnFocus(bar: TopAppBarScrollBehavior): Modifier {
    val state = bar.state
    val reduced = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    val slide = remember { Animatable(0f) }
    return onFocusChanged { focus ->
        when {
            !focus.hasFocus || state.heightOffset == 0f -> Unit
            reduced -> state.heightOffset = 0f
            else -> scope.launch {
                slide.snapTo(state.heightOffset)
                slide.animateTo(0f) { state.heightOffset = value }
            }
        }
    }
}

/**
 * [content], a header of more than one row, drawn whole while [bar] is
 * expanded and moved up out of sight as the page under it scrolls (the
 * TopAppBar's own enterAlways), so its rows hide and return together.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CollapsingBar(bar: TopAppBarScrollBehavior, content: @Composable () -> Unit) {
    val state = bar.state
    Layout(
        // Keyed by the state, so a new one (hide on scroll turned on or off) is told the height too.
        { key(state) { Box(Modifier.onSizeChanged { state.collapsesBy(it.height) }) { content() } } },
        Modifier.clipToBounds(),
    ) { measurables, constraints ->
        val placeable = measurables.single().measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        val offset = state.heightOffset.roundToInt().coerceIn(-placeable.height, 0)
        layout(placeable.width, placeable.height + offset) { placeable.place(0, offset) }
    }
}

/**
 * Lets the header hide by [height], its measured height, as its rows come
 * and go (a plugin handing its feeds, a pane without them), and keeps what
 * is hidden within that, so a shorter header is not owed scroll it no
 * longer has.
 */
@OptIn(ExperimentalMaterial3Api::class)
private fun TopAppBarState.collapsesBy(height: Int) {
    heightOffsetLimit = -height.toFloat()
    heightOffset = heightOffset.coerceIn(heightOffsetLimit, 0f)
}
