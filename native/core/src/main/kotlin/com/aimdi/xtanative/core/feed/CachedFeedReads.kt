package com.aimdi.xtanative.core.feed

import com.aimdi.xtanative.core.x.model.XTimelinePage
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext

/**
 * Marks an explicit reader refresh: bypasses [CachedFeedReads]'s short-TTL
 * cache so pull-to-refresh always asks X for fresh posts, while still updating
 * the cache for other surfaces (Home, Deck, Wall).
 */
object FreshFeedRead : AbstractCoroutineContextElement(FreshFeedRead.Key) {
    object Key : CoroutineContext.Key<FreshFeedRead>
}

/** Runs [block] bypassing [CachedFeedReads]'s short-TTL cache. */
suspend fun <T> withFreshFeedRead(block: suspend () -> T): T = withContext(FreshFeedRead) { block() }

/**
 * In-flight single-flight deduplication and short-TTL response cache over
 * [FeedReads]. Identical chunk searches or fallback profile reads issued
 * across Home, Groups, Deck, Wall, sort/rule changes, or follow edits share
 * one X request instead of burning quota repeatedly. Explicit refreshes
 * ([withFreshFeedRead]) bypass completed pages but share a matching live read.
 */
class CachedFeedReads(
    private val reads: FeedReads,
    private val scope: CoroutineScope,
    private val ttlMillis: Long = TTL_MILLIS,
    private val maxEntries: Int = MAX_ENTRIES,
    private val clock: () -> Long = System::currentTimeMillis,
) : FeedReads {
    private sealed interface Key {
        data class Search(val query: String, val cursor: String?, val includeReplies: Boolean) : Key
        data class Posts(val userId: String, val includeReplies: Boolean) : Key
    }

    private class Entry(val at: Long, val page: XTimelinePage)

    private val cache = LinkedHashMap<Key, Entry>(64, 0.75f, true)
    private val inFlight = HashMap<Key, Deferred<XTimelinePage>>()

    override suspend fun search(query: String, cursor: String?, includeReplies: Boolean): XTimelinePage =
        fetch(Key.Search(query, cursor, includeReplies)) { reads.search(query, cursor, includeReplies) }

    override suspend fun userPosts(userId: String, includeReplies: Boolean): XTimelinePage =
        fetch(Key.Posts(userId, includeReplies)) { reads.userPosts(userId, includeReplies) }

    /** Drops every cached page (e.g. after a backup import or account change). */
    fun clear() {
        synchronized(this) {
            cache.clear()
            // Previous callers may finish, but their results no longer belong in this cache.
            inFlight.clear()
        }
    }

    private suspend fun fetch(key: Key, read: suspend () -> XTimelinePage): XTimelinePage {
        val fresh = currentCoroutineContext()[FreshFeedRead.Key] != null
        val deferred = synchronized(this) {
            val now = clock()
            if (!fresh) {
                cache[key]?.let { entry ->
                    if (now - entry.at in 0 until ttlMillis) return entry.page
                    cache.remove(key)
                }
            }
            inFlight[key]?.takeUnless { it.isCompleted } ?: startRead(key, read)
        }
        return deferred.await()
    }

    /** Register before await starts the read, even when the dispatcher can finish it inline. */
    private fun startRead(key: Key, read: suspend () -> XTimelinePage): Deferred<XTimelinePage> {
        val pending = scope.async(start = CoroutineStart.LAZY) {
            val page = read()
            synchronized(this@CachedFeedReads) {
                if (inFlight[key] === coroutineContext.job) {
                    putLocked(key, Entry(clock(), page))
                }
            }
            page
        }
        inFlight[key] = pending
        pending.invokeOnCompletion {
            synchronized(this) {
                if (inFlight[key] === pending) inFlight.remove(key)
            }
        }
        return pending
    }

    private fun putLocked(key: Key, entry: Entry) {
        cache[key] = entry
        while (cache.size > maxEntries) {
            val eldest = cache.entries.iterator().next().key
            cache.remove(eldest)
        }
    }

    companion object {
        /** Short enough that reopened feeds stay current, long enough to absorb Home/Deck/Wall & sort/rule switches. */
        const val TTL_MILLIS = 2 * 60_000L

        /** Holds ~6 full 42-chunk feeds without unbounded memory growth. */
        const val MAX_ENTRIES = 256
    }
}
