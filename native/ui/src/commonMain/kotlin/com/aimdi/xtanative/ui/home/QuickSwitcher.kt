package com.aimdi.xtanative.ui.home

import com.aimdi.xtanative.ui.search.LibrarySearch

/** What a place or command of the command palette is, named beside it. */
enum class QuickKind { SCREEN, TIMELINE, GROUP, ANTENNA, FOLDER, SETTINGS, ACCOUNT, ACTION }

/** Which slice of the palette the reader narrowed to with a leading prefix (`>` or `@`). */
enum class QuickMode { ALL, COMMANDS, ACCOUNTS }

/** A built-in command the palette runs directly without leaving the current screen. */
enum class QuickAction {
    REFRESH,
    SYNC_NOW,
    CYCLE_THEME,
    THEME_SYSTEM,
    THEME_LIGHT,
    THEME_DIM,
    THEME_LIGHTS_OUT,
    TOGGLE_HIGH_CONTRAST,
    TOGGLE_ZEN_MODE,
    RETRY_X_ACCOUNTS,
    CLEAR_IMAGE_CACHE,
    SHOW_SHORTCUTS,
}

/** Where a place of the quick switcher leads, or the command it runs. */
sealed interface QuickGo {
    /** A screen of its own, opened over the one shown. */
    data class Route(val route: String) : QuickGo

    /** A page of Home's bar, by its id: Home, turned to it. */
    data class HomePage(val id: String) : QuickGo

    /** A timeline of Home's strip, by its key ([HomeTab.key]): Home's Feed page, on it. */
    data class Timeline(val key: String) : QuickGo

    /** A tab of Saved (a folder, by its id): Saved, turned to it, as a page of Home's bar where it is one ([onBar]). */
    data class SavedTab(val tab: String, val onBar: Boolean) : QuickGo

    /** A saved Deck layout to load and open in Deck. */
    data class DeckLayout(val presetId: String) : QuickGo

    /** A built-in command executed right away. */
    data class Action(val action: QuickAction) : QuickGo
}

/**
 * One place or command the palette offers: what it is called, optional muted
 * [subtitle] (an `@handle` or current toggle state), of what [kind], named as
 * the row shows it ([label], so "groups" finds them all), extra searchable
 * [keywords], and where it leads ([go]).
 */
data class QuickTarget(
    val id: String,
    val title: String,
    val kind: QuickKind,
    val go: QuickGo,
    val label: String = "",
    val subtitle: String = "",
    val keywords: String = "",
) {
    /** What the switcher ranks by, folded once rather than at every key ([LibrarySearch.fold]). */
    val folded: String = LibrarySearch.fold(title)

    /** Secondary text folded for handle/state matching. */
    internal val foldedSubtitle: String = LibrarySearch.fold(subtitle)

    /** What it finds by: title, subtitle, label and extra keywords. */
    internal val haystack: String = buildList {
        add(folded)
        if (foldedSubtitle.isNotEmpty()) add(foldedSubtitle)
        if (label.isNotEmpty()) add(LibrarySearch.fold(label))
        if (keywords.isNotEmpty()) add(LibrarySearch.fold(keywords))
    }.joinToString(" ")
}

/**
 * The desktop's command palette (Ctrl+P, Ctrl+K, Ctrl+Shift+P): a field over
 * the reader's own places (screens, Home's timelines, groups, antennas,
 * Saved's folders, Settings' pages, followed accounts) and built-in commands,
 * filtered as it is typed into; nothing it searches reaches a network.
 */
object QuickSwitch {
    /** How many places it lists at most. */
    const val SHOWN = 50

    /** How many recent picks are kept at the top of a blank query. */
    const val MAX_RECENTS = QuickSwitchRequest.MAX_RECENTS

    /** The mode a leading `>` (commands) or `@` (followed accounts) chooses. */
    fun modeOf(query: String): QuickMode = when (query.trimStart().firstOrNull()) {
        '>' -> QuickMode.COMMANDS
        '@' -> QuickMode.ACCOUNTS
        else -> QuickMode.ALL
    }

    /** [query] with its leading mode prefix (`>` or `@`) removed. */
    fun stripPrefix(query: String): String {
        val trimmed = query.trimStart()
        return when (trimmed.firstOrNull()) {
            '>', '@' -> trimmed.drop(1).trimStart()
            else -> trimmed
        }
    }

    /** Adds [id] to the front of [recents], keeping at most [MAX_RECENTS] unique ids. */
    fun recordRecent(recents: List<String>, id: String): List<String> =
        QuickSwitchRequest.recordRecent(recents, id)

    /**
     * The targets matching [query] (with optional `>` / `@` mode prefix):
     * - Blank query in [QuickMode.ALL]: [recentIds] first (in recency order), then the non-account places and actions in order (followed accounts stay out of the way until searched or filtered with `@`).
     * - Blank query in [QuickMode.COMMANDS] or [QuickMode.ACCOUNTS]: that mode's targets in order, recents first.
     * - Non-blank query: every word must appear in title, subtitle, label or keywords (case/accent-insensitive), ranked by title/handle prefix, then word start, then anywhere else.
     */
    fun matching(
        targets: List<QuickTarget>,
        query: String,
        recentIds: List<String> = emptyList(),
        limit: Int = SHOWN,
    ): List<QuickTarget> {
        val mode = modeOf(query)
        val scoped = when (mode) {
            QuickMode.ALL -> targets
            QuickMode.COMMANDS -> targets.filter { it.kind == QuickKind.ACTION }
            QuickMode.ACCOUNTS -> targets.filter { it.kind == QuickKind.ACCOUNT }
        }
        val words = LibrarySearch.words(stripPrefix(query))
        if (words.isEmpty()) {
            val byId = scoped.associateBy { it.id }
            val recents = recentIds.mapNotNull { byId[it] }
            val recentSet = recents.mapTo(HashSet()) { it.id }
            val rest = scoped.filter { target ->
                target.id !in recentSet && (mode != QuickMode.ALL || target.kind != QuickKind.ACCOUNT)
            }
            return (recents + rest).take(limit)
        }
        val whole = words.joinToString(" ")
        return scoped
            .filter { target -> words.all(target.haystack::contains) }
            .sortedBy { rank(it, whole, words.first()) }
            .take(limit)
    }

    private fun rank(target: QuickTarget, whole: String, first: String): Int {
        val title = target.folded
        val handle = target.foldedSubtitle.removePrefix("@")
        return when {
            title.startsWith(whole) || (handle.isNotEmpty() && handle.startsWith(whole)) -> 0
            title.split(' ').any { it.startsWith(first) } || (handle.isNotEmpty() && handle.startsWith(first)) -> 1
            else -> 2
        }
    }

    /** The row chosen after a move [by] rows from [index] among [count]: the arrows wrap round, as a menu's do; none while there are none. */
    fun moved(index: Int, count: Int, by: Int): Int = if (count <= 0) 0 else Math.floorMod(index + by, count)

    /** The row chosen after a jump of a page [by] rows (Page Up and Down), stopping at either end. */
    fun paged(index: Int, count: Int, by: Int): Int = if (count <= 0) 0 else (index + by).coerceIn(0, count - 1)

    /**
     * Where the list scrolls so the [chosen] row shows, its rows [first] to
     * [last] being in view: to it from above when it went up past the first,
     * so it ends the view when it went down past the last ([shown] rows
     * fit); null when it shows already.
     */
    fun scrolledTo(chosen: Int, first: Int, last: Int): Int? = when {
        chosen < first -> chosen
        chosen > last -> first + (chosen - last)
        else -> null
    }

    /** The same places once, the first of each id kept: a group both on the bar and among the groups. */
    fun distinct(targets: List<QuickTarget>): List<QuickTarget> = targets.distinctBy { it.go }
}
