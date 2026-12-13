package com.aimdi.xtanative.core.feed

import com.aimdi.xtanative.core.feed.Posts.ids
import com.aimdi.xtanative.core.feed.Posts.page
import com.aimdi.xtanative.core.feed.Posts.thread
import com.aimdi.xtanative.core.x.model.XTimelinePage
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking

class CachedFeedReadsTest {
    @Test
    fun servesCachedSearchWithinTtlAndRefetchesAfterExpiryOrFreshRead() = runBlocking {
        var now = 1_000L
        val calls = AtomicInteger()
        val backing = object : FeedReads {
            override suspend fun search(query: String, cursor: String?, includeReplies: Boolean): XTimelinePage {
                val n = calls.incrementAndGet()
                return page(thread(100L + n, by = "a"), next = "c$n")
            }

            override suspend fun userPosts(userId: String, includeReplies: Boolean) = page()
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val cached = CachedFeedReads(backing, scope, ttlMillis = 60_000L, clock = { now })
            val first = cached.search("from:a", null, true)
            val second = cached.search("from:a", null, true)
            assertEquals(1, calls.get(), "second identical search within TTL hits cache")
            assertEquals(ids(first.threads), ids(second.threads))

            // Explicit reader refresh bypasses cache and replaces it.
            val forced = withFreshFeedRead { cached.search("from:a", null, true) }
            assertEquals(2, calls.get())
            assertEquals(listOf("102"), ids(forced.threads))
            assertEquals(listOf("102"), ids(cached.search("from:a", null, true).threads))
            assertEquals(2, calls.get(), "subsequent normal read gets the freshly cached page")

            // After TTL expiry, reads again.
            now += 60_000L
            val expired = cached.search("from:a", null, true)
            assertEquals(3, calls.get())
            assertEquals(listOf("103"), ids(expired.threads))
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun coalescesConcurrentIdenticalSearchesIntoOneRequest() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val backing = object : FeedReads {
            override suspend fun search(query: String, cursor: String?, includeReplies: Boolean): XTimelinePage {
                calls.incrementAndGet()
                started.complete(Unit)
                release.await()
                return page(thread(200, by = "a"))
            }

            override suspend fun userPosts(userId: String, includeReplies: Boolean) = page()
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val cached = CachedFeedReads(backing, scope, ttlMillis = 60_000L)
            val a = async { cached.search("from:a", null, true) }
            started.await()
            val b = async { cached.search("from:a", null, true) }
            val c = async(start = CoroutineStart.UNDISPATCHED) { withFreshFeedRead { cached.search("from:a", null, true) } }
            release.complete(Unit)
            assertEquals(listOf("200"), ids(a.await().threads))
            assertEquals(listOf("200"), ids(b.await().threads))
            assertEquals(listOf("200"), ids(c.await().threads))
            assertEquals(1, calls.get(), "three concurrent callers share one underlying request")
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun clearingDuringALoadDetachesTheOldReadAndKeepsTheNewAnswer() = runBlocking {
        val release = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        var calls = 0
        val backing = object : FeedReads {
            override suspend fun search(query: String, cursor: String?, includeReplies: Boolean): XTimelinePage {
                val n = ++calls
                if (n == 1) {
                    started.complete(Unit)
                    release.await()
                }
                return page(thread(n.toLong(), by = "a"))
            }

            override suspend fun userPosts(userId: String, includeReplies: Boolean) = page()
        }
        val cached = CachedFeedReads(backing, this)
        val old = async { cached.search("from:a", null, true) }
        started.await()
        cached.clear()
        val current = async(start = CoroutineStart.UNDISPATCHED) { cached.search("from:a", null, true) }
        release.complete(Unit)
        assertEquals(listOf("2"), ids(current.await().threads))
        assertEquals(listOf("1"), ids(old.await().threads))
        assertEquals(listOf("2"), ids(cached.search("from:a", null, true).threads))
    }

    @Test
    fun immediateFailuresAreNotCachedAndClearEvictsEntries() = runBlocking {
        var fail = true
        val calls = AtomicInteger()
        val backing = object : FeedReads {
            override suspend fun search(query: String, cursor: String?, includeReplies: Boolean): XTimelinePage {
                calls.incrementAndGet()
                if (fail) throw IOException("offline")
                return page(thread(300, by = "a"))
            }

            override suspend fun userPosts(userId: String, includeReplies: Boolean) = page()
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val cached = CachedFeedReads(backing, scope, ttlMillis = 60_000L)
            assertFailsWith<IOException> { cached.search("from:a", null, true) }
            fail = false
            assertEquals(listOf("300"), ids(cached.search("from:a", null, true).threads))
            assertEquals(2, calls.get(), "failure was not cached")
            cached.clear()
            cached.search("from:a", null, true)
            assertEquals(3, calls.get(), "clear() forces next search to hit backing reads")
        } finally {
            scope.cancel()
        }
    }
}
