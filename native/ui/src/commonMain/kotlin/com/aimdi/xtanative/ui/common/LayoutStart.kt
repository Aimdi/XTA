package com.aimdi.xtanative.ui.common

import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * A label given more room than its words take (a row's weight, a whole
 * width), drawn only as wide as its words at the start of that room as the
 * layout runs. A text takes its direction from its words, so a label that
 * fills its room lines up where its own words begin: a Latin name (a
 * network, a group, a plugin) in the Arabic app at the room's far left, away
 * from its icon on the right, and an Arabic name in the English app at the
 * far right. Wrapped, the room puts it at its start, as it puts a label in
 * the app's language, and what follows the room (a check, a menu) keeps the
 * row's end. Modifiers before this one (a click, a drag) still cover the
 * whole room. Never for a post's or an article's text, which keeps its own.
 */
internal fun Modifier.labelAtStart(): Modifier = wrapContentWidth(LayoutStart.label)

/**
 * The alignment that starts each line of a block that fills its width (a
 * folder's path under a setting) at the layout's start whatever way its
 * words read, as [labelAtStart] places a label: TextAlign.Start follows the
 * text's own direction, so a Latin path in the Arabic app starts at the left.
 */
@Composable
@ReadOnlyComposable
internal fun layoutStartAlign(): TextAlign = LayoutStart.align(LocalLayoutDirection.current == LayoutDirection.Rtl)

/**
 * The direction of a line the app says in its own language that begins with
 * a name (a network's): the layout's, so a Latin name at its start does not
 * turn an Arabic line round and leave the name at the line's far end.
 */
@Composable
@ReadOnlyComposable
internal fun layoutTextDirection(): TextDirection = LayoutStart.direction(LocalLayoutDirection.current == LayoutDirection.Rtl)

/** Where text starts in a layout that runs right to left ([rtl]) or left to right, whatever its words. */
internal object LayoutStart {
    /** Where [labelAtStart] puts a label in its room: the room's start as the layout runs, not as the label's words do. */
    val label: Alignment.Horizontal = Alignment.Start

    /** The side a line starts on: the right in a right-to-left layout. */
    fun align(rtl: Boolean): TextAlign = if (rtl) TextAlign.Right else TextAlign.Left

    /** The layout's own direction, for a line of the app's words. */
    fun direction(rtl: Boolean): TextDirection = if (rtl) TextDirection.Rtl else TextDirection.Ltr
}
