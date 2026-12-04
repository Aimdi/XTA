package com.aimdi.xtanative.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.posts_copied
import com.aimdi.xtanative.ui.saved.KeepNotices
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** [text] as the platform's clipboard holds plain text. */
internal expect fun plainTextClip(text: String): ClipEntry

/**
 * What puts a text on the clipboard and says so. It is put there before
 * the call returns, so a sheet or screen that closes right after loses
 * nothing.
 */
@Composable
fun rememberCopyText(): (String) -> Unit {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val copied = stringResource(Res.string.posts_copied)
    return remember(clipboard, scope, copied) {
        { text ->
            scope.launch(start = CoroutineStart.UNDISPATCHED) { clipboard.setClipEntry(plainTextClip(text)) }
            // Said here so every copy answers, a plugin's too; a caller with better words says them after, and they take its place.
            KeepNotices.say(copied)
        }
    }
}
