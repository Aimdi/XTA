package com.aimdi.xtanative.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp

/**
 * [content], an icon button, with [label] shown beside the pointer while it
 * rests on it: on the desktop a mouse has no long press to ask what an icon
 * is. The label is the one the button already gives screen readers. Nothing
 * more on Android.
 */
@Composable
expect fun IconTip(label: String, content: @Composable () -> Unit)

/**
 * [content] with [label] shown beside the pointer while it rests on it,
 * without adding [IconTip]'s circular keyboard focus ring — for controls
 * that draw their own focus ring (e.g. [RowIndication.framed]). Nothing
 * more on Android.
 */
@Composable
internal expect fun HoverTip(label: String, content: @Composable () -> Unit)

/**
 * The ring [IconTip] draws round an icon button the keyboard moved to, for
 * a control drawn without one (a round play button, a toggle): on the
 * desktop only, and never for a focus a click gave. Nothing on Android.
 */
@Composable
internal expect fun Modifier.keyboardFocusRing(): Modifier

/**
 * [content], a control that wears [keyboardFocusRing], with Material's
 * ripple showing no focus of its own in it: on the desktop the ring alone
 * marks the keyboard's focus, not the ring over a grey disc. Nothing more on
 * Android, where the ripple is the focus's only mark.
 */
@Composable
internal expect fun RingedFocus(content: @Composable () -> Unit)

/** [content] inside a [RingedFocus] that draws no ring of its own (a badge on a ringed picture): Material's ripple shows its focus again. */
@Composable
internal expect fun UnringedFocus(content: @Composable () -> Unit)

/**
 * The same ring, drawn [outset] beyond the bounds, for a word that is a
 * button ("Show more"): the icon ring's inset would cross its letters.
 */
@Composable
internal expect fun Modifier.keyboardFocusRing(outset: Dp): Modifier

/**
 * Focus that a click may give but Tab passes by: selectable text takes the
 * focus when the mouse selects in it, so Ctrl+C copies the selection, but
 * the keys can neither select nor copy there, so a Tab stop on it showed
 * nothing and did nothing. Nothing on Android, where no key moves it.
 */
internal expect fun Modifier.pointerOnlyFocus(): Modifier
