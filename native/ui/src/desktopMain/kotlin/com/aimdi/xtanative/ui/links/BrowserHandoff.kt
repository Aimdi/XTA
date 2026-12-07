package com.aimdi.xtanative.ui.links

import com.aimdi.xtanative.ui.common.ChildProcess
import java.awt.Desktop
import java.net.URI
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Web links handed to the desktop's default browser on a thread of their
 * own: java.awt.Desktop's browse goes through GTK (gtk_show_uri), which with
 * a cold browser or a slow portal could stall the window it was clicked in.
 * Only http(s) links leave, each as one plain address ([webAddress]); a
 * post's link never starts a program of its own, and nothing here throws.
 */
class BrowserHandoff(private val open: (String) -> Unit = ::browseOrXdgOpen) {
    private val thread: ExecutorService = Executors.newSingleThreadExecutor { task -> Thread(task, "xta-native-browse").apply { isDaemon = true } }

    /** Sends [url] to the browser as [webAddress] reads it, without waiting for it; false (and nothing sent) for anything but a web link. */
    fun send(url: String): Boolean {
        val address = webAddress(url) ?: return false
        runCatching { thread.execute { runCatching { open(address) } } }
        return true
    }

    /** Waits (a few seconds at most) for the links sent so far; for tests. */
    fun settle() {
        thread.submit {}.get(5, TimeUnit.SECONDS)
    }

    companion object {
        /** The desktop's own browser. */
        val desktop: BrowserHandoff by lazy { BrowserHandoff() }

        fun isWeb(url: String): Boolean = webAddress(url) != null

        /**
         * [url] as the browser is handed it: an http(s) address with a host,
         * read as a browser reads one (the scheme in any case, the tabs and
         * line breaks inside it dropped), in ASCII alone, with every space,
         * quote, control character and letter past ASCII escaped and the
         * host in its ASCII form. What reaches the browser, or xdg-open where
         * Java cannot browse, is one line of one address: never a second
         * line a script there could take for a `file://` address of its own.
         * Null for anything else, a `javascript:` or `file:` link among them.
         */
        fun webAddress(url: String): String? = runCatching { url.trim().toHttpUrlOrNull()?.toUri()?.toASCIIString() }.getOrNull()

        /** java.awt.Desktop, or xdg-open where that cannot (desktops without GNOME's libraries). */
        private fun browseOrXdgOpen(url: String) {
            val browsed = runCatching {
                val desktop = Desktop.getDesktop()
                desktop.isSupported(Desktop.Action.BROWSE).also { supported -> if (supported) desktop.browse(URI(url)) }
            }.getOrDefault(false)
            if (!browsed) runCatching { ChildProcess.start("xdg-open", url) }
        }
    }
}
