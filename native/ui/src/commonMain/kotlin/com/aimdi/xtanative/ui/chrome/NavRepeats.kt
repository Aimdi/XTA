package com.aimdi.xtanative.ui.chrome

import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import java.util.WeakHashMap

/**
 * A screen opened twice by one double-tap: the second tap lands on the
 * screen below while the new one slides in, and would stack the same
 * screen again. A push of the route just pushed, while its screen is still
 * the one on top and within [WINDOW_MS], is let go; going back, or
 * waiting a moment, opens it again as before.
 */
internal class NavRepeats {
    private var last: Push? = null

    private data class Push(val route: String, val entryId: String?, val atMs: Long)

    /** Whether [route] may be pushed now, over the screen [topEntryId], at [nowMs]. */
    fun allows(route: String, topEntryId: String?, nowMs: Long): Boolean {
        val push = last ?: return true
        return !(push.route == route && push.entryId == topEntryId && nowMs - push.atMs < WINDOW_MS)
    }

    /** [route] was pushed at [nowMs], and its screen is [entryId]. */
    fun pushed(route: String, entryId: String?, nowMs: Long) {
        last = Push(route, entryId, nowMs)
    }

    companion object {
        /** Longer than a double-tap and a screen's slide in, shorter than a reader meaning to open it again. */
        const val WINDOW_MS = 800L
    }
}

private val repeats = WeakHashMap<NavHostController, NavRepeats>()

/**
 * [route] opened over the screen on top, unless it is the screen that was
 * just opened there ([NavRepeats]); whether it was opened.
 */
internal fun NavHostController.push(route: String): Boolean = push(route) { route }

/**
 * The screen [opening] names, at the route [route] makes, opened as [push]
 * opens one: for a route that differs each time the same screen is opened
 * (one naming a gallery kept under a new key), so a double-tap is still
 * known by [opening]. [route] is made only when the screen opens.
 */
internal fun NavHostController.push(opening: String, route: () -> String): Boolean = open(opening, route) { navigate(it) }

/**
 * [route] opened in place of [entry], while [entry] is the screen on top,
 * as [push] opens one: a second tap on the screen going (a double-tap)
 * opens nothing more. [opening] names the step for that guard: one name for
 * every step a button takes also lets go a second tap landing on the screen
 * just come, where the same button stands. Whether it was opened.
 */
internal fun NavHostController.swap(entry: NavBackStackEntry, route: String, opening: String = route): Boolean {
    if (currentBackStackEntry?.id != entry.id) return false
    return open(opening, { route }) { navigate(it) { popUpTo(entry.destination.id) { inclusive = true } } }
}

/** [go] to the route [route] makes, unless [opening] was just opened over the screen on top ([NavRepeats]). */
private fun NavHostController.open(opening: String, route: () -> String, go: (String) -> Unit): Boolean {
    val guard = synchronized(repeats) { repeats.getOrPut(this) { NavRepeats() } }
    val now = System.currentTimeMillis()
    if (!guard.allows(opening, currentBackStackEntry?.id, now)) return false
    go(route())
    guard.pushed(opening, currentBackStackEntry?.id, now)
    return true
}
