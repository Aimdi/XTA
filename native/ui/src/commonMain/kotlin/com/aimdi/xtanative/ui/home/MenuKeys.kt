package com.aimdi.xtanative.ui.home

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import com.aimdi.xtanative.ui.common.ContextMenuKey

/**
 * [open] at the Menu key or Shift+F10 while the row this is on has the focus, as a right click opens its menu.
 * In a file of its own, free of the app graph, so the parts plugins reach (a media grid's tile) can take it.
 */
internal fun Modifier.opensMenuByKey(open: () -> Unit): Modifier = onKeyEvent { event ->
    val menu = event.type == KeyEventType.KeyDown && ((event.key == ContextMenuKey && !event.isShiftPressed) || (event.key == Key.F10 && event.isShiftPressed))
    menu.also { if (it) open() }
}
