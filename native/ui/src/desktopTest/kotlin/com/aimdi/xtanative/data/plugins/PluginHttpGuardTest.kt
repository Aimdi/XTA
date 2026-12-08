package com.aimdi.xtanative.data.plugins

import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import okhttp3.HttpUrl.Companion.toHttpUrl

class PluginHttpGuardTest {
    private var now = 1_700_000_000_000L
    private val lines = mutableListOf<String>()
    private val sent = mutableListOf<String>()

    private fun guard(answer: (String) -> XResponse) = PluginHttpGuard(
        network = XHttp { url, _, _ -> sent += url.toString(); answer(url.host) },
        clock = { now },
        log = { lines += it },
    )

    private fun XHttp.read(url: String) = runBlocking { get(url.toHttpUrl(), emptyMap(), true) }

    @Test
    fun successfulAndRedirectAnswersPassUntouched() {
        val ok = XResponse(200, "{}", mapOf("x-ratelimit-reset" to listOf("5")))
        val moved = XResponse(302, "", mapOf("Location" to listOf("https://b.example/")))
        val http = guard { if (it == "a.example") ok else moved }.of("rss")
        assertSame(ok, http.read("https://a.example/feed"))
        assertSame(ok, http.read("https://a.example/feed"))
        assertSame(moved, http.read("https://c.example/x"))
        assertEquals(3, sent.size)
        assertTrue(lines.isEmpty())
    }

    @Test
    fun aThrottledHostRestsAndIsAnsweredWithoutTheNetwork() {
        val http = guard { XResponse(429, "slow down", mapOf("Retry-After" to listOf("120"))) }.of("bluesky")
        assertEquals(429, http.read("https://bsky.example/a").code)
        val parked = http.read("https://bsky.example/b")
        assertEquals(429, parked.code)
        assertEquals("120", parked.header("retry-after"))
        assertEquals("1", parked.header(PluginHttpGuard.GUARD_HEADER))
        assertEquals("", parked.body)
        assertEquals(1, sent.size)
        now += 60_000
        assertEquals("60", http.read("https://bsky.example/c").header("Retry-After"))
        assertEquals(1, sent.size)
        now += 60_001
        http.read("https://bsky.example/d")
        assertEquals(2, sent.size)
    }

    @Test
    fun anotherHostIsNotParked() {
        val http = guard { if (it == "slow.example") XResponse(429, "") else XResponse(200, "ok") }.of("hn")
        http.read("https://slow.example/")
        assertEquals(200, http.read("https://fast.example/").code)
        assertEquals(429, http.read("https://slow.example/").code)
        assertEquals(2, sent.size)
    }

    @Test
    fun theRestIsSharedBetweenPlugins() {
        val guard = guard { XResponse(429, "") }
        guard.of("instagram").read("https://i.example/")
        guard.of("threads").read("https://i.example/")
        assertEquals(1, sent.size)
    }

    @Test
    fun retryAfterFormsAreRead() {
        val date = DateTimeFormatter.RFC_1123_DATE_TIME.format(Instant.ofEpochMilli(now + 300_000).atZone(ZoneOffset.UTC))
        assertEquals(300_000L, rest(429, "Retry-After" to date))
        assertEquals(45_000L, rest(429, "retry-after" to " 45 "))
        assertEquals(90_000L, rest(429, "x-ratelimit-reset" to "90.0"))
        assertEquals(200_000L, rest(429, "ratelimit-reset" to ((now + 200_000) / 1000).toString()))
        assertEquals(30_000L, rest(503, "Retry-After" to "30"))
    }

    @Test
    fun restsAreClampedAndDefaulted() {
        assertEquals(PluginHttpGuard.DEFAULT_REST_MILLIS, rest(429))
        assertEquals(PluginHttpGuard.DEFAULT_REST_MILLIS, rest(429, "Retry-After" to "soon"))
        assertEquals(PluginHttpGuard.MIN_REST_MILLIS, rest(429, "Retry-After" to "1"))
        assertEquals(PluginHttpGuard.MIN_REST_MILLIS, rest(429, "Retry-After" to "-5"))
        assertEquals(PluginHttpGuard.MAX_REST_MILLIS, rest(429, "Retry-After" to "86400"))
    }

    @Test
    fun otherRefusalsDoNotPark() {
        assertNull(rest(503))
        assertNull(rest(500, "Retry-After" to "30"))
        assertNull(rest(403, "Retry-After" to "30"))
        assertNull(rest(200, "Retry-After" to "30"))
        val http = guard { XResponse(503, "") }.of("stocks")
        http.read("https://q.example/")
        http.read("https://q.example/")
        assertEquals(2, sent.size)
    }

    @Test
    fun aPluginRetryingAfterA429GetsTheAnswerAtOnce() = runBlocking {
        val http = guard { XResponse(429, "") }.of("reddit")
        val first = http.get("https://r.example/".toHttpUrl(), emptyMap(), true)
        val again = withTimeout(1_000) { http.get("https://r.example/".toHttpUrl(), emptyMap(), true) }
        assertEquals(429, first.code)
        assertEquals("60", again.header("Retry-After"))
        assertEquals(1, sent.size)
    }

    @Test
    fun noMoreThanFourRequestsToOneHostAtOnce() = runBlocking {
        val inFlight = AtomicInteger()
        var most = 0
        val release = CompletableDeferred<Unit>()
        val http = PluginHttpGuard(XHttp { _, _, _ ->
            most = maxOf(most, inFlight.incrementAndGet())
            release.await()
            inFlight.decrementAndGet()
            XResponse(200, "")
        }).of("hn")
        val calls = (1..10).map { async { http.get("https://h.example/$it".toHttpUrl(), emptyMap(), true) } }
        repeat(20) { yield() }
        assertEquals(PluginHttpGuard.PER_HOST, inFlight.get())
        release.complete(Unit)
        calls.awaitAll()
        assertEquals(PluginHttpGuard.PER_HOST, most)
    }

    @Test
    fun requestsQueuedBehindA429AreNotSent() = runBlocking {
        val release = CompletableDeferred<Unit>()
        var count = 0
        val http = PluginHttpGuard(XHttp { _, _, _ ->
            count++
            release.await()
            XResponse(429, "")
        }, perHost = 1, clock = { now }, log = {}).of("tiktok")
        val calls = (1..3).map { async { http.get("https://t.example/".toHttpUrl(), emptyMap(), true) } }
        repeat(10) { yield() }
        release.complete(Unit)
        assertTrue(calls.awaitAll().all { it.code == 429 })
        assertEquals(1, count)
    }

    @Test
    fun postsAreGuardedToo() = runBlocking {
        val http = PluginHttpGuard(object : XHttp {
            override suspend fun get(url: okhttp3.HttpUrl, headers: Map<String, String>, followRedirects: Boolean) = XResponse(200, "")
            override suspend fun post(url: okhttp3.HttpUrl, headers: Map<String, String>, body: String, contentType: String): XResponse {
                sent += url.toString()
                return XResponse(429, "")
            }
        }, clock = { now }, log = {}).of("threads")
        http.post("https://g.example/api".toHttpUrl(), emptyMap(), "q", "text/plain")
        assertEquals(429, http.post("https://g.example/api".toHttpUrl(), emptyMap(), "q", "text/plain").code)
        assertEquals(429, http.get("https://g.example/x".toHttpUrl(), emptyMap(), true).code)
        assertEquals(1, sent.size)
    }

    @Test
    fun refusalsAreLoggedOncePerHostAndCodeAMinute() {
        var code = 404
        val http = guard { XResponse(code, "secret body", mapOf("Set-Cookie" to listOf("sessionid=abc"))) }.of("mastodon")
        http.read("https://m.example/api/v1/accounts?access_token=TOKEN123")
        http.read("https://m.example/other")
        code = 500
        http.read("https://m.example/other")
        now += 59_000
        code = 404
        http.read("https://m.example/again")
        now += 2_000
        http.read("https://m.example/again")
        assertEquals(
            listOf(
                "XTA Native: plugin mastodon: m.example answered 404",
                "XTA Native: plugin mastodon: m.example answered 500",
                "XTA Native: plugin mastodon: m.example answered 404",
            ),
            lines,
        )
    }

    @Test
    fun aRestIsLoggedWithItsLength() {
        guard { XResponse(429, "", mapOf("Retry-After" to listOf("90"))) }.of("tiktok").read("https://t.example/api/item?secUid=PRIVATE")
        assertEquals(listOf("XTA Native: plugin tiktok: t.example answered 429, resting 90 s"), lines)
        assertTrue(lines.none { "PRIVATE" in it || "/api" in it })
    }

    private fun rest(code: Int, vararg headers: Pair<String, String>): Long? =
        PluginHttpGuard.restOf(XResponse(code, "", headers.associate { it.first to listOf(it.second) }), now)

    @Test
    fun hostsAskedOverALongSessionAreForgottenOnceIdleButARestStands() {
        val guard = guard { host -> if (host == "busy.example") XResponse(429, "", mapOf("Retry-After" to listOf("600"))) else XResponse(200, "") }
        val http = guard.of("rss")
        assertEquals(429, http.read("https://busy.example/feed").code)
        repeat(PluginHttpGuard.MAX_HOSTS * 4) { http.read("https://site$it.example/feed") }
        assertTrue(guard.hostsKept <= PluginHttpGuard.MAX_HOSTS + 1, "kept ${guard.hostsKept}")
        val before = sent.size
        assertEquals("1", http.read("https://busy.example/again").header(PluginHttpGuard.GUARD_HEADER))
        assertEquals(before, sent.size)
    }

    @Test
    fun substackSubdomainsShareOneGuardBucket() {
        val guard = guard { host -> if (host == "one.substack.com") XResponse(429, "", mapOf("Retry-After" to listOf("60"))) else XResponse(200, "") }
        val http = guard.of("substack")
        assertEquals(429, http.read("https://one.substack.com/api/v1/posts").code)
        val other = http.read("https://two.substack.com/api/v1/posts")
        assertEquals(429, other.code)
        assertEquals("1", other.header(PluginHttpGuard.GUARD_HEADER), "other Substack subdomains rest with the shared substack.com bucket")
        assertEquals(listOf("https://one.substack.com/api/v1/posts"), sent)
    }
}
