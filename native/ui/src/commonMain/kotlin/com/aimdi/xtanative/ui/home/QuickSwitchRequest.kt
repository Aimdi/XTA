package com.aimdi.xtanative.ui.home

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation.NavHostController

/**
 * The command palette of a window (Ctrl+P, Ctrl+K, Ctrl+Shift+P), asked for
 * by its keys ([DeskAction.QUICK_SWITCH], [DeskAction.COMMAND_PALETTE]) and
 * drawn by the screens' frame ([QuickSwitchHost]), which leads in [nav].
 * Keeps recent picks for this window and gives keys back on [close].
 */
@Stable
class QuickSwitchRequest(
    val nav: NavHostController,
    private val keysBack: () -> Unit,
    val onShowShortcuts: () -> Unit = {},
    val onRefresh: () -> Boolean = { false },
) {
    var open by mutableStateOf(false)
        private set

    var initialQuery by mutableStateOf("")
        private set

    var recentIds by mutableStateOf<List<String>>(emptyList())
        private set

    fun show(prefix: String = "") {
        initialQuery = prefix
        open = true
    }

    fun record(id: String) {
        recentIds = QuickRecents.with(recentIds, id)
    }

    fun close() {
        if (!open) return
        open = false
        keysBack()
    }

    companion object {
        /** How many recent picks are kept at the top of a blank query. */
        const val MAX_RECENTS = QuickRecents.MOST

        /** Adds [id] to the front of [recents], keeping at most [MAX_RECENTS] unique ids. */
        fun recordRecent(recents: List<String>, id: String): List<String> =
            QuickRecents.with(recents, id)
    }
}

/**
 * The recent picks a palette keeps. It stands beside the request, apart from
 * the palette's ranking, so the keys that ask for the palette (which plugins'
 * screens reach) do not lead to the library search and the app graph behind it.
 */
object QuickRecents {
    /** How many picks are kept. */
    const val MOST = 6

    /** [recents] with [id] at the front, each id once, at most [MOST]. */
    fun with(recents: List<String>, id: String): List<String> =
        (listOf(id) + recents.filterNot { it == id }).take(MOST)
}

/** The window's [QuickSwitchRequest]; null off the desktop. */
val LocalQuickSwitch = staticCompositionLocalOf<QuickSwitchRequest?> { null }
