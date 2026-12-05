package com.aimdi.xtanative.ui.feed

import androidx.compose.runtime.staticCompositionLocalOf
import com.aimdi.xtanative.core.x.model.XThread
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * The posts of a home feed in the order it shows them, handed to a post
 * opened from it so the reader can walk on to the post before or after it
 * without going back (Folo's previous and next): [ids] as they grow, [now]
 * as they are at once, [loadMore], the feed's next page, which the
 * opened post asks for as the reader nears the last one, and [reached],
 * told each post a step lands on, so the feed shows the last of them when
 * the reader goes back to it.
 */
class FeedTrail(
    val ids: Flow<List<String>>,
    private val now: () -> List<String>,
    val loadMore: () -> Unit = {},
    val reached: (String) -> Unit = {},
) {
    /** The posts as the feed shows them now. */
    fun ids(): List<String> = now()

    /** Whether a tap on post [id] opens it on this trail: one of the feed's own, not a quote or what one answers. */
    fun holds(id: String): Boolean = id in now()

    companion object {
        /** How many posts from the last one the opened post asks the feed for more. */
        const val FETCH_AHEAD = 3

        /**
         * The trail of a feed whose [state] shows [threads], whose next page
         * [loadMore] reads, and which [reached] tells where a step landed.
         */
        fun <T> of(state: StateFlow<T>, threads: (T) -> List<XThread>, loadMore: () -> Unit, reached: (String) -> Unit = {}): FeedTrail =
            FeedTrail(state.map { idsOf(threads(it)) }.distinctUntilChanged(), { idsOf(threads(state.value)) }, loadMore, reached)

        /**
         * Every post the feed's [threads] show, as a tap opens it (a repost
         * as the post reposted), in order, each once: a conversation's posts
         * are the reader's steps as much as its last one.
         */
        fun idsOf(threads: List<XThread>): List<String> = threads.flatMap { thread -> thread.posts.map { it.shown.id } }.distinct()

        /** The place among [threads] of the one that shows post [id] as a tap opens it; null when none does. */
        fun threadOf(threads: List<XThread>, id: String): Int? =
            threads.indexOfFirst { thread -> thread.posts.any { it.shown.id == id } }.takeIf { it >= 0 }

        /** Where [id] stands among [ids]; null when the feed no longer shows it (refreshed away). */
        fun placeOf(ids: List<String>, id: String): FeedPlace? {
            val at = ids.indexOf(id)
            if (at < 0) return null
            return FeedPlace(previous = ids.getOrNull(at - 1), next = ids.getOrNull(at + 1))
        }

        /** Whether [id] is near enough the end of [ids] to ask the feed for more. */
        fun nearEnd(ids: List<String>, id: String): Boolean {
            val at = ids.indexOf(id)
            return at >= 0 && at >= ids.size - FETCH_AHEAD
        }
    }
}

/** An opened post's neighbours in the feed it came from: the post shown before it, and the one after; null at either end. */
data class FeedPlace(val previous: String?, val next: String?) {
    /** The post [by] steps away: back for a negative step (←), on for a positive one (→); null where there is none. */
    fun step(by: Int): String? = when {
        by < 0 -> previous
        by > 0 -> next
        else -> null
    }
}

/**
 * The trails the opened posts walk, the last few kept: a route names one by
 * its key, as it cannot carry it. Keys carry the run of the app they were
 * made in, so a route kept across a restart names none of the new ones and
 * its post opens without the control (as [com.aimdi.xtanative.ui.media.Galleries]).
 */
object FeedTrails {
    private const val KEPT = 8
    private val kept = object : LinkedHashMap<String, FeedTrail>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FeedTrail>?): Boolean = size > KEPT
    }
    private val run = java.util.UUID.randomUUID().toString().substring(0, 8)
    private var last = 0

    @Synchronized
    fun put(trail: FeedTrail): String = "$run-${++last}".also { kept[it] = trail }

    /** What [key] names; nothing once it was let go, as after the app was restarted. */
    @Synchronized
    fun get(key: String): FeedTrail? = kept[key]
}

/**
 * Opens a post on a feed's trail, as the root's navigation does: provided
 * where posts open as cards that walk on (the app's windows), absent
 * elsewhere, where a feed's posts open as any other.
 */
internal val LocalFeedTrailOpener = staticCompositionLocalOf<((id: String, trail: FeedTrail) -> Unit)?> { null }
