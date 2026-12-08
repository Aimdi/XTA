package com.aimdi.xtanative.core.x.client

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.x.FileAccountHealthStore
import com.aimdi.xtanative.core.x.FileRateLimitStore
import com.aimdi.xtanative.core.x.XAccount
import com.aimdi.xtanative.core.x.XAccountHealth
import com.aimdi.xtanative.core.x.XAccountHealthStore
import com.aimdi.xtanative.core.x.XAnswerException
import com.aimdi.xtanative.core.x.XClient
import com.aimdi.xtanative.core.x.XEndpointRefusedException
import com.aimdi.xtanative.core.x.XNoWorkingAccountException
import com.aimdi.xtanative.core.x.XRateLimitedException
import com.aimdi.xtanative.core.x.XRateLimits
import com.aimdi.xtanative.core.x.XReadLog
import com.aimdi.xtanative.core.x.XReadOutcome
import com.aimdi.xtanative.core.x.XRequestException
import com.aimdi.xtanative.core.x.XSigners
import com.aimdi.xtanative.core.x.XUserUnavailableException
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.core.x.signing.SigningUnavailableException
import com.aimdi.xtanative.core.x.signing.TransactionSigner
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.file.Files
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * XTA's read_activity.dart and readFailureLabel: what Diagnostics' recent
 * reads keep, what a failed one tells of why, and nothing more.
 */
class XReadLogTest {
    private val at = 1_784_548_800_000L

    private fun log(capacity: Int = 60) = XReadLog(capacity, clock = { at })

    @Test
    fun aReadIsKeptWithWhenItStartedAndHowItEnded(): Unit = runBlocking {
        val reads = log()
        reads.track("UserTweets") { "page" }
        val line = reads.snapshot().single()
        assertTrue(line.startsWith("2026-07-20T12:00:00Z UserTweets completed "), line)
        assertTrue(line.endsWith("ms"), line)
    }

    @Test
    fun aFailureIsKeptByItsCategoryNeverItsText(): Unit = runBlocking {
        val reads = log()
        assertFailsWith<XRequestException> { reads.track("SearchTimeline") { throw XRequestException(403, "secret query text") } }
        val line = reads.snapshot().single()
        assertTrue(" SearchTimeline failed (unavailable 403) " in line, line)
        assertFalse("secret" in line)
    }

    @Test
    fun timeoutsAndCancellationsAreOutcomesOfTheirOwn(): Unit = runBlocking {
        val reads = log()
        assertFailsWith<SocketTimeoutException> { reads.track("TweetDetail") { throw SocketTimeoutException("timeout") } }
        assertFailsWith<CancellationException> { reads.track("UserByScreenName") { throw CancellationException("left") } }
        val (timedOut, cancelled) = reads.snapshot()
        assertTrue(" TweetDetail timedOut " in timedOut, timedOut)
        assertTrue(" UserByScreenName cancelled " in cancelled, cancelled)
    }

    @Test
    fun onlyTheNewestReadsAreKept(): Unit = runBlocking {
        val reads = log(capacity = 2)
        listOf("a", "b", "c").forEach { what -> reads.track(what) { Unit } }
        assertEquals(listOf("b", "c"), reads.snapshot().map { it.split(' ')[1] })
        val none = log(capacity = 0)
        none.track("a") { Unit }
        assertTrue(none.snapshot().isEmpty())
    }

    @Test
    fun theCategoriesAreXtas() {
        assertEquals("rateLimited", XReadLog.failureOf(XRateLimitedException()))
        assertEquals("session", XReadLog.failureOf(XNoWorkingAccountException()))
        assertEquals("endpointRefused", XReadLog.failureOf(XEndpointRefusedException("UserTweets")))
        assertEquals("unavailable 404", XReadLog.failureOf(XUserUnavailableException("gone", "Suspended")))
        assertEquals("rateLimited 429", XReadLog.failureOf(XRequestException(429, "")))
        assertEquals("session 401", XReadLog.failureOf(XRequestException(401, "")))
        assertEquals("serviceUnavailable 503", XReadLog.failureOf(XRequestException(503, "")))
        assertEquals("unknown XRequestException", XReadLog.failureOf(XRequestException(400, "")))
        assertEquals("session", XReadLog.failureOf(XAnswerException(32, "Could not authenticate you")))
        assertEquals("unknown XAnswerException", XReadLog.failureOf(XAnswerException(34, "")))
        assertEquals("transactionUnavailable", XReadLog.failureOf(SigningUnavailableException("")))
        assertEquals("connection", XReadLog.failureOf(IOException("")))
        assertEquals("unknown IllegalStateException", XReadLog.failureOf(IllegalStateException("")))
    }

    @Test
    fun aReadTheCallerCancelledIsNoFailure() = runBlocking<Unit> {
        val reads = log()
        val job = launch { reads.track("SearchTimeline") { awaitCancellation() } }
        yield()
        job.cancelAndJoin()
        val record = reads.records().single()
        assertEquals(XReadOutcome.CANCELLED, record.outcome)
        assertFalse(record.failed)
        assertFalse(" · " in record.line(), record.line())
    }

    @Test
    fun aReadCutShortByItsCallersTimeLimitTimedOut() = runBlocking<Unit> {
        val reads = log()
        assertNull(withTimeoutOrNull(20) { reads.track("SearchTimeline") { awaitCancellation() } })
        val record = reads.records().single()
        assertTrue(record.failed)
        assertTrue(" SearchTimeline timedOut (the caller's time limit) " in record.line(), record.line())
    }

    @Test
    fun failuresOutlastTheReadsThatWentWellAndTheLogStaysBounded() = runBlocking<Unit> {
        val reads = XReadLog(capacity = 3, clock = { at }, failuresKept = 2)
        listOf("f1", "f2", "f3").forEach { what -> assertFailsWith<XRequestException> { reads.track(what) { throw XRequestException(403, "") } } }
        repeat(50) { reads.track("ok") { Unit } }
        assertEquals(listOf("f2", "f3", "ok", "ok", "ok"), reads.snapshot().map { it.split(' ')[1] })
        repeat(50) { assertFailsWith<XRequestException> { reads.track("f") { throw XRequestException(403, "") } } }
        assertEquals(3, reads.records().size, "a failure among the newest reads is listed once")
    }

    @Test
    fun aFailureOfAnotherSourceIsKeptBesideXs() {
        val reads = log()
        reads.noteFailed("plugin Reddit", 950, timedOut = false, failure = "unavailable 403", detail = "NetworkRequestException HTTP 403")
        assertEquals(
            "2026-07-20T11:59:59.050Z plugin Reddit failed (unavailable 403) 950ms · NetworkRequestException HTTP 403",
            reads.snapshot().single(),
        )
    }

    @Test
    fun aFailuresTypeNamesItsClassAndStepNeverItsText() {
        val type = XReadLog.typeOf(IllegalStateException("secret", NumberFormatException("secret")))
        assertTrue(type.startsWith("IllegalStateException cause NumberFormatException at XReadLogTest.aFailuresTypeNamesItsClassAndStepNeverItsText:"), type)
        assertEquals("XAnswerException X code 131", XReadLog.typeOf(XAnswerException(131, "Dependency: Internal error.")))
        assertEquals("XEndpointRefusedException HTTP 404", XReadLog.typeOf(XEndpointRefusedException("UserTweets")))
        assertEquals("SocketTimeoutException", XReadLog.typeOf(SocketTimeoutException("secret")))
    }

    private val reader = XAccount("ct0-made-up", "reader", mapOf("Cookie" to "auth_token=auth-made-up; ct0=ct0-made-up", "x-csrf-token" to "ct0-made-up"))
    private val second = XAccount("ct0-another", "second", mapOf("Cookie" to "auth_token=auth-another; ct0=ct0-another", "x-csrf-token" to "ct0-another"))

    private fun client(vararg accounts: XAccount, answer: (Map<String, String>) -> XResponse) = XClient(
        http = { _, headers, _ -> answer(headers) },
        accounts = { accounts.toList() },
        signers = XSigners({ TransactionSigner(IntArray(48) { it }, "animation") }),
        clock = { at },
    )

    /** What a report must never carry: the accounts' cookies and tokens, the request's headers, and whom the query asked for past the first. */
    private fun assertNoSecrets(line: String) {
        listOf("ct0-made-up", "auth-made-up", "ct0-another", "auth-another", "auth_token", "Bearer", "csrf-token", "transaction", "bob", "carol", "variables", "rawQuery")
            .forEach { secret -> assertFalse(secret in line, "$secret in $line") }
    }

    @Test
    fun aFailedReadSaysWhoAskedWhatXAnsweredAndHowLongItTookAndNoSecret() = runBlocking<Unit> {
        // X's own words are kept; a token they repeated would not be.
        val body = """{"errors":[{"code":336,"message":"The following features cannot be null: rweb_video_screen_enabled (ct0-made-up)"}],"secret":"answer-body"}"""
        val client = client(reader) { XResponse(400, body) }
        assertFailsWith<XRequestException> { client.search("from:alice OR from:bob OR from:carol") }
        val line = client.reads.snapshot().single()
        assertTrue(line.startsWith("2026-07-20T12:00:00Z SearchTimeline failed (unknown XRequestException) "), line)
        assertTrue(Regex("""failed \(unknown XRequestException\) \d+ms · """).containsMatchIn(line), line)
        assertTrue(" · XRequestException HTTP 400 · " in line, line)
        assertTrue(
            Regex("""sent 1 request to 1 account: @reader HTTP 400, X 336 "The following features cannot be null: rweb_video_screen_enabled \(\[removed]\)" \d+ms""").containsMatchIn(line),
            line,
        )
        assertTrue(line.endsWith(" · query 36 chars, first from:alice"), line)
        assertFalse("answer-body" in line, line)
        assertNoSecrets(line)
    }

    @Test
    fun aRefusedReadListsEveryAccountThatWasAsked() = runBlocking<Unit> {
        val client = client(reader, second) { XResponse(403, "") }
        assertFailsWith<XRequestException> { client.search("from:alice OR from:bob", cursor = "next") }
        val line = client.reads.snapshot().single()
        assertTrue(" SearchTimeline failed (unavailable 403) " in line, line)
        assertTrue("sent 2 requests to 2 accounts: " in line, line)
        assertTrue(Regex("""@reader HTTP 403 \d+ms""").containsMatchIn(line) && Regex("""@second HTTP 403 \d+ms""").containsMatchIn(line), line)
        assertTrue(line.endsWith(" · query 22 chars, first from:alice, a later page"), line)
        assertNoSecrets(line)
    }

    @Test
    fun anAnswerThatCarriedXsErrorFailsTheReadWithItsCodeAndWords() = runBlocking<Unit> {
        val client = client(reader) { XResponse(200, """{"errors":[{"code":131,"message":"Dependency: Internal error."}],"data":{}}""") }
        assertFailsWith<XAnswerException> { client.search("kotlin") }
        val record = client.reads.records().single()
        assertEquals(XReadOutcome.FAILED, record.outcome)
        val line = record.line()
        assertTrue(" SearchTimeline failed (unknown XAnswerException) " in line, line)
        assertTrue(" · XAnswerException X code 131 · " in line, line)
        assertTrue("""@reader HTTP 200, X 131 "Dependency: Internal error." """ in line, line)
        assertTrue(line.endsWith(" · query 6 chars"), line)
        assertFalse("kotlin" in line, line)
    }

    @Test
    fun aReadThatGotNoAnswerSaysSoWithoutTheFailuresText() = runBlocking<Unit> {
        val client = client(reader) { throw IOException("secret host") }
        assertFailsWith<IOException> { client.profile("someone") }
        val line = client.reads.snapshot().single()
        assertTrue(" UserByScreenName failed (connection) " in line, line)
        assertTrue(Regex("""sent 1 request to 1 account: @reader no answer \(IOException\) \d+ms""").containsMatchIn(line), line)
        assertFalse("secret" in line, line)
        assertNoSecrets(line)
    }

    @Test
    fun aSearchIsToldByItsLengthAndFirstHandleOnly() {
        fun url(variables: String) = "https://x.com/i/api/graphql/id/SearchTimeline".toHttpUrl().newBuilder().addQueryParameter("variables", variables).build()
        assertEquals("query 22 chars, first from:alice", XReadLog.askedOf(url("""{"rawQuery":"from:alice OR from:bob"}""")))
        assertEquals("query 6 chars, a later page", XReadLog.askedOf(url("""{"rawQuery":"kotlin","cursor":"c"}""")))
        assertNull(XReadLog.askedOf(url("""{"userId":"12"}""")))
        assertNull(XReadLog.askedOf("https://api.twitter.com/1.1/trends/available.json".toHttpUrl()))
    }

    @Test
    fun theClientKeepsEveryReadItAsksOfX(): Unit = runBlocking {
        val x = XHttp { _, _, _ -> XResponse(503, "") }
        val client = XClient(
            http = x,
            accounts = { listOf(XAccount("ct0-made-up", "reader", mapOf("Cookie" to "auth_token=made-up; ct0=ct0-made-up"))) },
            signers = XSigners({ TransactionSigner(IntArray(48) { it }, "animation") }),
            clock = { at },
        )
        assertFailsWith<XRequestException> { client.profile("someone") }
        val line = client.reads.snapshot().single()
        assertTrue(" UserByScreenName failed (serviceUnavailable 503) " in line, line)
        assertFalse("ct0-made-up" in line)
    }
}

/** XTA keeps each account's health in its accounts table; here one small file keeps it across launches. */
class FileAccountHealthStoreTest {
    private val dir = Files.createTempDirectory("health").toFile()
    private val file = dir.resolve("account-health.json")

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun aFlagOutlivesTheStoreThatWroteIt() {
        FileAccountHealthStore(file).write("ct0-made-up", XAccountHealth(3, 1_000L))
        assertEquals(XAccountHealth(3, 1_000L), FileAccountHealthStore(file).read("ct0-made-up"))
        assertTrue(FileAccountHealthStore(file).read("another").isClean)
    }

    @Test
    fun theLastRefusalAPauseAndALockAreKeptAndAnOlderFileWithoutThemStillReads() {
        val kept = XAccountHealth(
            3,
            1_000L,
            lastStatus = 403,
            lastCode = 326,
            pausedUntil = 9_000L,
            lockedAt = 5_000L,
            signedOutNoticeDismissed = true,
            lockedNoticeDismissed = true,
        )
        FileAccountHealthStore(file).write("ct0-made-up", kept)
        assertEquals(kept, FileAccountHealthStore(file).read("ct0-made-up"))
        val key = J.parse(file.readText())["accounts"].keys.single()
        file.writeText("""{"v":1,"accounts":{"$key":{"refusals":44,"flaggedAt":1000}}}""")
        assertEquals(XAccountHealth(44, 1_000L), FileAccountHealthStore(file).read("ct0-made-up"), "v1 files from 1.0.18 have no status")
    }

    @Test
    fun datedRateLimitRefusalsSurviveRestartWithoutNamingSessionTokens() {
        val limitsFile = dir.resolve("rate-limits.json")
        var now = 1_700_000_000_000L
        val first = XRateLimits(FileRateLimitStore(limitsFile), clock = { now })
        first.flag("ct0-secret-token", "/SearchTimeline", now + 300_000, refused = true)
        assertFalse("ct0-secret-token" in limitsFile.readText())

        val afterRestart = XRateLimits(FileRateLimitStore(limitsFile), clock = { now })
        assertTrue(afterRestart.isRefused("ct0-secret-token", "/SearchTimeline", now))
        assertTrue(afterRestart.isLimited("ct0-secret-token", "/SearchTimeline", now))
        now += 300_001
        assertFalse(afterRestart.isRefused("ct0-secret-token", "/SearchTimeline", now))
    }

    @Test
    fun theFileNamesNoSession() {
        FileAccountHealthStore(file).write("ct0-made-up", XAccountHealth(1))
        assertFalse("ct0-made-up" in file.readText())
    }

    @Test
    fun aCleanAccountIsForgotten() {
        val store: XAccountHealthStore = FileAccountHealthStore(file)
        store.write("ct0-made-up", XAccountHealth(2))
        store.write("ct0-made-up", XAccountHealth())
        assertTrue(FileAccountHealthStore(file).read("ct0-made-up").isClean)
        assertFalse("refusals" in file.readText())
    }

    @Test
    fun anUnreadableFileReadsAsHealthy() {
        file.writeText("not json")
        assertTrue(FileAccountHealthStore(file).read("ct0-made-up").isClean)
    }
}
