package com.aimdi.xtanative.plugins.pixiv

import com.aimdi.xtanative.networks.pixiv.FakePixivHttp
import com.aimdi.xtanative.networks.pixiv.PixivUser
import com.aimdi.xtanative.networks.pixiv.answer
import com.aimdi.xtanative.ui.plugins.FeedKinds
import java.time.Instant
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

class PixivCreatorWorksCacheTest {
    private fun datedWork(id: Long, userId: Long) = work(id, userId = userId).copy(
        createdAt = Instant.ofEpochSecond(1_700_000_000L + id),
    )

    private fun userIllustsJson(userId: Long): String =
        """{"illusts":[{"id":${userId * 100},"title":"Art $userId","type":"illust",""" +
            """"image_urls":{"square_medium":"https://i.pximg.net/s/$userId.jpg","medium":"https://i.pximg.net/m/$userId.jpg","large":"https://i.pximg.net/l/$userId.jpg"},""" +
            """"caption":"","user":{"id":$userId,"name":"Artist $userId","account":"artist$userId","profile_image_urls":{"medium":"https://i.pximg.net/u/$userId.jpg"}},""" +
            """"tags":[],"create_date":"2026-10-30T12:00:00+09:00","page_count":1,"width":800,"height":600,"x_restrict":0,"sanity_level":2,"meta_single_page":{},"meta_pages":[]}]}"""

    @Test
    fun perCreatorCacheHonoursTtlForceBypassAndLruBound() = runBlocking {
        var now = 1_000_000L
        val cache = PixivCreatorWorksCache(ttlMillis = 60_000L, maxCreators = 2, clock = { now })
        val calls = HashMap<Long, Int>()
        val fetch: suspend (Long) -> List<com.aimdi.xtanative.networks.pixiv.PixivIllust> = { id ->
            val n = synchronized(calls) { calls.merge(id, 1, Int::plus)!! }
            listOf(datedWork(id * 10 + n, id))
        }

        // First read populates cache; second within TTL hits cache.
        val first = cache.read(listOf(1L, 2L), fetch = fetch)
        assertEquals(setOf(11L, 21L), first.mapTo(HashSet()) { it.id })
        now += 30_000L
        val second = cache.read(listOf(1L, 2L), fetch = fetch)
        assertEquals(setOf(11L, 21L), second.mapTo(HashSet()) { it.id })
        assertEquals(mapOf(1L to 1, 2L to 1), calls)

        // force = true bypasses cache and updates entries.
        val forced = cache.read(listOf(1L), force = true, fetch = fetch)
        assertEquals(listOf(12L), forced.map { it.id })
        assertEquals(2, calls[1L])

        // Adding a 3rd creator evicts the least recently used (2L; 1L was refreshed more recently).
        cache.read(listOf(3L), fetch = fetch)
        assertEquals(2, cache.size)
        cache.read(listOf(1L), fetch = fetch)
        assertEquals(2, calls[1L], "creator 1 stayed in LRU cache")
        cache.read(listOf(2L), fetch = fetch)
        assertEquals(2, calls[2L], "creator 2 was evicted as LRU")

        // After TTL expires, cached entries are fetched again.
        now += 61_000L
        cache.read(listOf(2L), fetch = fetch)
        assertEquals(3, calls[2L])
    }

    @Test
    fun concurrentReadersForSameCreatorCoalesceIntoOneFetch() = runBlocking {
        val cache = PixivCreatorWorksCache()
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val fetches = AtomicInteger()

        val first = async {
            cache.read(listOf(42L)) { id ->
                fetches.incrementAndGet()
                started.complete(Unit)
                release.await()
                listOf(datedWork(100L, id))
            }
        }
        started.await()
        val second = async {
            cache.read(listOf(42L)) { id ->
                fetches.incrementAndGet()
                listOf(datedWork(999L, id))
            }
        }
        release.complete(Unit)

        val (a, b) = listOf(first, second).awaitAll()
        assertEquals(1, fetches.get(), "concurrent callers must share one in-flight request")
        assertEquals(listOf(100L), a.map { it.id })
        assertEquals(listOf(100L), b.map { it.id })
    }

    @Test
    fun largeFollowListsCapUncachedFetchesConcurrencyAndRotateAcrossLoads() = runBlocking {
        val cache = PixivCreatorWorksCache()
        val creators = (1L..45L).toList()
        val inFlight = AtomicInteger()
        val peak = AtomicInteger()
        val fetchedOrder = mutableListOf<Long>()

        val fetch: suspend (Long) -> List<com.aimdi.xtanative.networks.pixiv.PixivIllust> = { id ->
            peak.accumulateAndGet(inFlight.incrementAndGet(), ::maxOf)
            synchronized(fetchedOrder) { fetchedOrder += id }
            delay(5)
            inFlight.decrementAndGet()
            listOf(datedWork(id, id))
        }

        // First load caps at 30 uncached creators (1..30) with max concurrency 3.
        val load1 = cache.read(creators, fetch = fetch)
        assertEquals(30, fetchedOrder.size)
        assertEquals((1L..30L).toSet(), fetchedOrder.toSet())
        assertEquals(30, load1.size)
        assertTrue(peak.get() <= PixivCreatorWorksCache.ACCOUNTS_AT_ONCE, "concurrency peaked at ${peak.get()}")

        // Second load reuses cached 1..30 and rotates to fetch the remaining 31..45.
        fetchedOrder.clear()
        val load2 = cache.read(creators, fetch = fetch)
        assertEquals((31L..45L).toSet(), fetchedOrder.toSet(), "artists beyond the first 30 are reached on the next load")
        assertEquals(45, load2.size, "all 45 artists are present (30 cached + 15 newly fetched)")

        // Third non-forced load hits cache for all 45 artists with zero network calls.
        fetchedOrder.clear()
        val load3 = cache.read(creators, fetch = fetch)
        assertTrue(fetchedOrder.isEmpty())
        assertEquals(45, load3.size)

        // Forced pulls cap at 30 and rotate across loads so every artist is refreshed.
        fetchedOrder.clear()
        cache.read(creators, force = true, fetch = fetch)
        val firstPull = fetchedOrder.toSet()
        assertEquals(30, firstPull.size)

        fetchedOrder.clear()
        cache.read(creators, force = true, fetch = fetch)
        val secondPull = fetchedOrder.toSet()
        assertEquals(30, secondPull.size)
        assertEquals(creators.toSet(), firstPull + secondPull, "all 45 artists refreshed across rotated pulls")
    }

    @Test
    fun runtimeFeedAndFollowedHereSharePerCreatorCacheAndRespectForce() {
        val http = FakePixivHttp { asked ->
            val id = asked.query["user_id"]?.toLong() ?: 1L
            answer(userIllustsJson(id))
        }
        val initial = listOf(1L, 2L, 3L).fold(signedInSettings()) { settings, id ->
            PixivFollows.followed(settings, PixivUser(id, "Artist $id", "artist$id"), "2026-10-30T00:00:00Z")
        }
        withRuntime(PixivTestHost(initial = initial, http = http)) { runtime ->
            val fromFeed = runtime.feed.posts(listOf("1", "2", "3"), FeedKinds.ALL, force = false)
            assertEquals(3, fromFeed.size)
            assertEquals(3, http.reads.size)

            // PixivFollowedHere reuses the exact same cached creator works with 0 extra HTTP requests.
            val fromFollowedHere = PixivFollowedHere.read(runtime)
            assertEquals(3, fromFollowedHere.items.size)
            assertEquals(3, http.reads.size, "PixivFollowedHere must reuse runtime.creatorWorks cache")

            // force = true in PixivRuntime.feed bypasses the cache and re-fetches.
            val forced = runtime.feed.posts(listOf("1", "2", "3"), FeedKinds.ALL, force = true)
            assertEquals(3, forced.size)
            assertEquals(6, http.reads.size, "force = true must bypass the creator cache")
        }
    }
}
