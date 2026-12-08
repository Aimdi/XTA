package com.aimdi.xtanative.ui.feed

import com.aimdi.xtanative.core.x.XAccount
import com.aimdi.xtanative.core.x.XEndpoints
import com.aimdi.xtanative.core.x.XRateLimits
import com.aimdi.xtanative.core.x.XReadLog
import com.aimdi.xtanative.core.x.XReadOutcome
import com.aimdi.xtanative.networks.NetworkRequestException
import com.aimdi.xtanative.store.settings.Settings
import com.aimdi.xtanative.ui.settings.DiagnosticsReport
import java.io.IOException
import java.net.SocketTimeoutException
import java.time.Instant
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

/** A plugin's failed read for a timeline, as Diagnostics lists it beside X's: by what the app is handed, never the failure's text. */
class SourceFailuresTest {
    private val at = 1_784_548_800_000L

    private fun log() = XReadLog(clock = { at })

    @Test
    fun aRefusedPluginReadIsListedWithItsNameStatusTypeAndWhatTheChipShows() = runBlocking<Unit> {
        val reads = log()
        assertFailsWith<NetworkRequestException> {
            SourceFailures.noting(reads, { "Reddit" }) { throw NetworkRequestException("Reddit", 403, "r/secret-subreddit refused") }
        }
        val record = reads.records().single()
        assertEquals(XReadOutcome.FAILED, record.outcome)
        assertNull(record.attempts, "no request of X's")
        val line = record.line()
        assertTrue(Regex("""^\S+ plugin Reddit failed \(unavailable 403\) \d+ms · NetworkRequestException at SourceFailuresTest\S+ · HTTP 403 · shown as Refused\(code=403\)$""").matches(line), line)
        assertFalse("secret" in line, line)
    }

    @Test
    fun anAnswerThatCouldNotBeUsedAndALostConnectionAreToldApart() = runBlocking<Unit> {
        val reads = log()
        assertFailsWith<NetworkRequestException> { SourceFailures.noting(reads, { "Reddit" }) { throw NetworkRequestException("Reddit", 200, "no listing") } }
        assertFailsWith<IOException> { SourceFailures.noting(reads, { "Bluesky" }) { throw IOException("secret host") } }
        assertFailsWith<SocketTimeoutException> { SourceFailures.noting(reads, { "Mastodon" }) { throw SocketTimeoutException("secret host") } }
        val (unusable, offline, slow) = reads.snapshot()
        assertTrue(" plugin Reddit failed (unusableAnswer 200) " in unusable && unusable.endsWith(" · HTTP 200 · shown as Other"), unusable)
        assertTrue(" plugin Bluesky failed (connection) " in offline && offline.endsWith(" · IOException · shown as Offline"), offline)
        assertTrue(" plugin Mastodon timedOut " in slow && slow.endsWith(" · SocketTimeoutException · shown as Offline"), slow)
        assertFalse(reads.snapshot().any { "secret" in it || "no listing" in it })
    }

    @Test
    fun aReadTheTimelineGaveUpOnTimedOutAndOneTheReaderLeftIsNotKept() = runBlocking<Unit> {
        val reads = log()
        assertNull(withTimeoutOrNull(20) { SourceFailures.noting(reads, { "Reddit" }) { awaitCancellation() } })
        assertTrue(" plugin Reddit timedOut (the caller's time limit) " in reads.snapshot().single())
        val left = log()
        val job = launch { SourceFailures.noting(left, { "Reddit" }) { awaitCancellation() } }
        yield()
        job.cancelAndJoin()
        assertTrue(left.records().isEmpty())
    }

    @Test
    fun theCopiedReportListsAPluginsFailureBesideXsAndNamesNoSession() = runBlocking<Unit> {
        val reads = log()
        assertFailsWith<NetworkRequestException> { SourceFailures.noting(reads, { "Reddit" }) { throw NetworkRequestException("Reddit", 429, "slow down") } }
        val report = DiagnosticsReport.of(
            "1.0",
            listOf(XAccount("ct0-made-up", "reader", mapOf("Cookie" to "auth_token=auth-made-up; ct0=ct0-made-up"))),
            XEndpoints(),
            XRateLimits(),
            Settings(),
            0,
            Instant.ofEpochMilli(at),
            operations = reads.snapshot(),
        )
        val text = report.toPlainText()
        assertTrue("${DiagnosticsReport.READS_HEADING}\n" in text, text)
        assertTrue(text.lines().last().contains(" plugin Reddit failed (rateLimited 429) "), text)
        assertFalse("made-up" in text, text)
    }
}
