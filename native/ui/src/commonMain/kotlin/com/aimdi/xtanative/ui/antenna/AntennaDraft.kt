package com.aimdi.xtanative.ui.antenna

import com.aimdi.xtanative.core.session.Session
import com.aimdi.xtanative.core.x.model.XThread
import com.aimdi.xtanative.core.x.model.XTimelinePage
import com.aimdi.xtanative.store.antenna.Antenna
import com.aimdi.xtanative.store.antenna.AntennaQuery
import com.aimdi.xtanative.store.antenna.AntennaScope
import com.aimdi.xtanative.ui.search.Page

/**
 * The antenna editor as it is being filled in: the terms as typed, split at
 * commas and line breaks only when saved. [id] is the antenna changed, null
 * for a new one.
 */
data class AntennaDraft(
    val id: String? = null,
    val name: String = "",
    val include: String = "",
    val exclude: String = "",
    val scope: AntennaScope = AntennaScope.SEARCH,
) {
    val isNew: Boolean get() = id == null
    val includeTerms: List<String> get() = Antenna.terms(include)
    val excludeTerms: List<String> get() = Antenna.terms(exclude)

    /** XTA's OK: a name, and at least one term to listen for. */
    val canSave: Boolean get() = Antenna.canSave(name, includeTerms)

    companion object {
        /** The narrowest editor, in dp, that shows the two scopes side by side. */
        const val SEGMENTED_FROM_DP = 480f

        /** The text size from which the scopes stand one under the other, however wide the editor. */
        const val STACKED_FROM_FONT_SCALE = 1.3f

        /** Whether the scopes sit side by side: on a wide enough editor at ordinary text sizes; at 200 % they stack. */
        fun scopesSideBySide(widthDp: Float, fontScale: Float): Boolean = widthDp >= SEGMENTED_FROM_DP && fontScale < STACKED_FROM_FONT_SCALE

        /**
         * What Enter does in one of the editor's fields, as a desktop form's
         * default button: it saves ([SAVE]) once the antenna can be saved
         * ([canSave]); before that a plain Enter goes on to the next field and
         * Ctrl+Enter does nothing.
         */
        fun enter(canSave: Boolean, ctrl: Boolean): EditorEnter = when {
            canSave -> EditorEnter.SAVE
            ctrl -> EditorEnter.NOTHING
            else -> EditorEnter.NEXT_FIELD
        }

        /** The editor for [antenna], or an empty one for a new antenna. */
        fun of(antenna: Antenna?): AntennaDraft = antenna?.let {
            AntennaDraft(it.id, it.name, Antenna.typed(it.includeTerms), Antenna.typed(it.excludeTerms), it.scope)
        } ?: AntennaDraft()
    }
}

/** What Enter does in the antenna editor ([AntennaDraft.enter]). */
enum class EditorEnter { SAVE, NEXT_FIELD, NOTHING }

/** An antenna's feed: one search of its terms, newest first, and for a following antenna only followed accounts' posts. */
object AntennaFeed {
    /** The accounts followed here, when the feed opened: a following antenna keeps their posts. */
    fun followedIds(session: Session?): Set<String> = session?.following?.mapTo(HashSet()) { it.id }.orEmpty()

    /** Who wrote a row, as the antenna reads it: the first post's author, the reposter for a repost. */
    fun authorOf(thread: XThread): String? = thread.posts.firstOrNull()?.author?.id

    /** How many filtered-empty pages with a fresh cursor an antenna steps past before stopping. */
    const val MAX_EMPTY_PAGES = 3

    /** What [antenna] keeps of a page of [threads]. */
    fun kept(antenna: Antenna, threads: List<XThread>, followedIds: Set<String>): List<XThread> =
        AntennaQuery.kept(antenna, threads, followedIds) { authorOf(it) }

    /**
     * Reads one filtered page for [antenna] starting at [start], stepping past
     * up to [MAX_EMPTY_PAGES] pages that yielded nothing matching (common on
     * following antennas) while the cursor keeps advancing.
     */
    suspend fun readPage(
        antenna: Antenna,
        followedIds: Set<String>,
        start: String?,
        read: suspend (String?) -> XTimelinePage,
    ): Page<XThread> {
        var cursor = start
        var kept = emptyList<XThread>()
        var looked = 0
        do {
            val page = read(cursor)
            kept = kept(antenna, page.threads, followedIds)
            cursor = page.bottomCursor?.takeIf { it.isNotEmpty() && it != cursor }
            looked++
        } while (kept.isEmpty() && cursor != null && looked < MAX_EMPTY_PAGES)
        return Page(kept, cursor)
    }
}
