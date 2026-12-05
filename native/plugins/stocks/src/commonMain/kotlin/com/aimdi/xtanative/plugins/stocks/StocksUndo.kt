package com.aimdi.xtanative.plugins.stocks

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * [text] with [undo] at the foot of the screen, in place of what it showed,
 * as the app offers its own undos; answers whether Undo was pressed.
 */
internal suspend fun SnackbarHostState.offerUndo(text: String, undo: String): Boolean {
    currentSnackbarData?.dismiss()
    return showSnackbar(text, undo, duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed
}

/** Where [state]'s Undo shows: over the foot of the screen or sheet it is drawn in, as the plugin's notices are. */
@Composable
internal fun BoxScope.UndoHost(state: SnackbarHostState, modifier: Modifier = Modifier) {
    SnackbarHost(state, modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 8.dp))
}
