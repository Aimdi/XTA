package com.aimdi.xtanative.ui.links

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import com.aimdi.xtanative.services.links.LinkLaunch

@Composable
internal actual fun rememberLinkPlatform(): LinkPlatform = DesktopLinks

/** Nothing is shared to the desktop app. */
@Composable
internal actual fun SharedTextEffect(onText: (String) -> Unit) = Unit

/** The desktop's launcher has no shortcuts of the app's. */
@Composable
internal actual fun LauncherShortcutEffect(onShortcut: (String) -> Unit) = Unit

/** Hands [onLink] each link `xta-native <url>` opened here ([DesktopIncomingLinks]). */
@Composable
internal actual fun IncomingLinkEffect(onLink: (String) -> Unit) {
    val latest by rememberUpdatedState(onLink)
    LaunchedEffect(Unit) { DesktopIncomingLinks.links.collect { latest(it) } }
}

/** The desktop's one browser, its default ([BrowserHandoff]): only web links leave, and nothing here throws. */
internal object DesktopLinks : LinkPlatform {
    override val desktop: Boolean = true

    override fun launch(launch: LinkLaunch) {
        // Kept as the browser is handed it, which is what a link router hands back.
        val url = BrowserHandoff.webAddress(launch.url) ?: return
        SentOutside.sent(url)
        BrowserHandoff.desktop.send(url)
    }
}
