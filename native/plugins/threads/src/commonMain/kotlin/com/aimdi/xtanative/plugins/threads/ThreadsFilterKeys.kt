package com.aimdi.xtanative.plugins.threads

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction

/**
 * The keys of a field that filters as it is typed (the followed accounts',
 * the liked posts', a conversation's replies, a people list's): handles are
 * not autocorrected, and the keyboard's Search key, with nothing left to
 * send, puts it away. The plugin's own copy of the app's `FilterKeys`, which
 * is not part of the plugin API.
 */
internal object ThreadsFilterKeys {
    val options = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search)

    @Composable
    fun actions(): KeyboardActions {
        val keyboard = LocalSoftwareKeyboardController.current
        return remember(keyboard) { KeyboardActions(onSearch = { keyboard?.hide() }) }
    }
}
