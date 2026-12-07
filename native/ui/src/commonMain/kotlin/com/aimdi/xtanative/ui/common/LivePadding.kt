package com.aimdi.xtanative.ui.common

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * The top of [padding] alone, and its bottom alone, for the room a bar
 * takes while it slides away under a scroll, which changes at every frame.
 * Each is the same object throughout and reads its size from [padding] where
 * it is applied (a padding modifier, when the page is measured), never here:
 * the page under the bar is measured again as it slides, in the frame the
 * bar moves, and what is composed with these is not composed again. A size
 * read while composing (a list's bottom room) is told only when that edge
 * itself changes. Material's own scaffold (Android) still composes its
 * page's lambda again as its padding changes; the desktop's [Scaffold]
 * does not.
 */
@Composable
fun rememberLiveEdges(padding: PaddingValues): Pair<PaddingValues, PaddingValues> {
    val edges = remember { LiveEdges() }
    edges.source = padding
    return edges.top to edges.bottom
}

/** The padding [rememberLiveEdges] follows, and its two edges, each a size derived from it. */
@Stable
private class LiveEdges {
    var source by mutableStateOf<PaddingValues>(PaddingValues())
    val top = LiveEdge(derivedStateOf { source.calculateTopPadding() }, atTop = true)
    val bottom = LiveEdge(derivedStateOf { source.calculateBottomPadding() }, atTop = false)
}

/** A padding of [size] at the top ([atTop]) or the bottom alone, read when it is asked for. */
@Stable
private class LiveEdge(private val size: State<Dp>, private val atTop: Boolean) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = 0.dp
    override fun calculateTopPadding(): Dp = if (atTop) size.value else 0.dp
    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = 0.dp
    override fun calculateBottomPadding(): Dp = if (atTop) 0.dp else size.value
}
