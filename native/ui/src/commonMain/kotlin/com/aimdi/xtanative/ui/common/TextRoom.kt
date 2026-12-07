package com.aimdi.xtanative.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

/**
 * Room for text as the reader's text size grows (the system's font size
 * times Settings › Accessibility's text size, up to three times the
 * normal): a bar, a row or a card that must keep a set height (its parts
 * fill it, a list or a placement counts on it) still holds its text whole.
 */
internal object TextRoom {
    /**
     * [base] dp, or, where more is needed, [text] dp of lines (their height
     * at the normal size) grown by [fontScale] with [around] dp beside them
     * (icons, padding). It stays [base] wherever the text still fits, so at
     * the normal size a place looks as it did.
     */
    fun height(base: Float, text: Float, around: Float, fontScale: Float): Float = maxOf(base, text * fontScale + around)

    /**
     * [base] dp while the [content] dp a place's content was measured to ask
     * for fits in it, so whatever fitted looks as it did; once it does not (a
     * title that took a second line at a large text size), that content with
     * [around] dp beside it.
     */
    fun holding(base: Float, content: Float, around: Float): Float = if (content <= base) base else content + around
}

/** This height, or the room [text] (its lines at the normal size) and [around] it take at the reader's text size where that is more ([TextRoom.height]). */
@Composable
internal fun Dp.holdingText(text: Dp, around: Dp = 0.dp): Dp = TextRoom.height(value, text.value, around.value, LocalDensity.current.fontScale).dp

/** This size as text that keeps it whatever the reader's text size: a letter or an emoji on a mark that does not grow. */
@Composable
internal fun Dp.unscaledSp(): TextUnit = with(LocalDensity.current) { toSp() }

/** This style with its size and line kept as they are at the normal text size ([unscaledSp]), for text on a mark that does not grow. */
@Composable
internal fun TextStyle.unscaled(): TextStyle = copy(fontSize = fontSize.unscaled(), lineHeight = lineHeight.unscaled())

@Composable
private fun TextUnit.unscaled(): TextUnit = if (isSp) value.dp.unscaledSp() else this
