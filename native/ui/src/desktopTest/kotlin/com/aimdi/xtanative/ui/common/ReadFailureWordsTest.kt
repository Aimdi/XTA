package com.aimdi.xtanative.ui.common

import com.aimdi.xtanative.data.Problem
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.problem_connection_failed
import com.aimdi.xtanative.ui.generated.resources.problem_endpoint_refused_text
import com.aimdi.xtanative.ui.generated.resources.problem_endpoint_refused_title
import com.aimdi.xtanative.ui.generated.resources.problem_oops
import com.aimdi.xtanative.ui.generated.resources.problem_rate_limit_hint
import com.aimdi.xtanative.ui.generated.resources.problem_rate_limited_title
import com.aimdi.xtanative.ui.generated.resources.problem_request_unavailable_text
import com.aimdi.xtanative.ui.generated.resources.problem_request_unavailable_title
import com.aimdi.xtanative.ui.generated.resources.problem_service_unavailable_text
import com.aimdi.xtanative.ui.generated.resources.problem_service_unavailable_title
import com.aimdi.xtanative.ui.generated.resources.problem_sign_in_needed
import com.aimdi.xtanative.ui.generated.resources.problem_signing_text
import com.aimdi.xtanative.ui.generated.resources.problem_signing_title
import com.aimdi.xtanative.ui.generated.resources.problem_source_refused_text
import com.aimdi.xtanative.ui.generated.resources.problem_source_request_unavailable_text
import com.aimdi.xtanative.ui.generated.resources.problem_source_service_unavailable_text
import com.aimdi.xtanative.ui.generated.resources.problem_timed_out_title
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What a failure's sheet says, by whose read failed: a reader of the
 * released app was told "X rejected this request" under "Reddit".
 */
class ReadFailureWordsTest {
    /** The strings that name X or speak of its accounts and request signing. */
    private val xOnly = setOf(
        Res.string.problem_rate_limited_title,
        Res.string.problem_endpoint_refused_title,
        Res.string.problem_endpoint_refused_text,
        Res.string.problem_signing_title,
        Res.string.problem_signing_text,
        Res.string.problem_request_unavailable_text,
        Res.string.problem_service_unavailable_title,
        Res.string.problem_service_unavailable_text,
    )

    private val everyProblem = listOf(
        Problem.NoAccount, Problem.NoWorkingAccount, Problem.RateLimited, Problem.RateLimitedUntil(5), Problem.ReadsPaused(5),
        Problem.Offline, Problem.TimedOut, Problem.Signing, Problem.EndpointRefused, Problem.Other, Problem.Answer(34),
    ) + listOf(400, 401, 403, 404, 408, 418, 429, 500, 502, 503, 504).map { Problem.Refused(it) }

    private fun plugin(problem: Problem, settings: Boolean = true) = ReadFailureWords.of(problem, isX = false, hasSettings = settings)

    @Test
    fun xKeepsItsOwnWords() {
        assertEquals(
            ReadFailureWords(Res.string.problem_request_unavailable_title, Res.string.problem_request_unavailable_text),
            ReadFailureWords.of(Problem.Refused(403), isX = true),
        )
        assertEquals(ReadFailureWords(Res.string.problem_signing_title, Res.string.problem_signing_text), ReadFailureWords.of(Problem.Signing, isX = true))
        assertEquals(
            ReadFailureWords(Res.string.problem_endpoint_refused_title, Res.string.problem_endpoint_refused_text),
            ReadFailureWords.of(Problem.EndpointRefused, isX = true),
        )
        assertEquals(
            ReadFailureWords(Res.string.problem_service_unavailable_title, Res.string.problem_service_unavailable_text),
            ReadFailureWords.of(Problem.Refused(503), isX = true),
        )
        assertEquals(ReadFailureWords(Res.string.problem_rate_limited_title, Res.string.problem_rate_limit_hint), ReadFailureWords.of(Problem.RateLimited, isX = true))
        assertFalse(everyProblem.any { ReadFailureWords.of(it, isX = true).named }, "X's words name X themselves")
    }

    @Test
    fun noPluginsFailureIsSaidInXsWords() {
        everyProblem.forEach { problem ->
            listOf(true, false).forEach { settings ->
                val words = plugin(problem, settings)
                assertFalse(words.title in xOnly, "$problem is headed in X's words")
                assertFalse(words.hint in xOnly, "$problem is explained in X's words")
            }
        }
    }

    @Test
    fun aPluginsRefusalNamesThePluginAndPointsAtItsSettings() {
        assertEquals(
            ReadFailureWords(Res.string.problem_request_unavailable_title, Res.string.problem_source_refused_text, named = true),
            plugin(Problem.Refused(403)),
        )
        // Without settings there is nothing to point at, and a 404 is not a network turned away.
        val unavailable = ReadFailureWords(Res.string.problem_request_unavailable_title, Res.string.problem_source_request_unavailable_text, named = true)
        assertEquals(unavailable, plugin(Problem.Refused(403), settings = false))
        assertEquals(unavailable, plugin(Problem.Refused(404)))
        assertEquals(unavailable, plugin(Problem.EndpointRefused), "X's kind, should a plugin ever be told it")
    }

    @Test
    fun aPluginsOtherFailuresAreSaidWithoutANetworksName() {
        assertEquals(ReadFailureWords(Res.string.problem_oops, Res.string.problem_source_service_unavailable_text, named = true), plugin(Problem.Refused(503)))
        assertEquals(ReadFailureWords(Res.string.problem_oops, Res.string.problem_rate_limit_hint), plugin(Problem.RateLimited))
        assertEquals(ReadFailureWords(Res.string.problem_oops, Res.string.problem_rate_limit_hint), plugin(Problem.Refused(429)))
        assertEquals(ReadFailureWords(Res.string.problem_oops), plugin(Problem.Signing))
        assertEquals(ReadFailureWords(Res.string.problem_oops), plugin(Problem.Other))
        assertEquals(ReadFailureWords(Res.string.problem_connection_failed), plugin(Problem.Offline))
        assertEquals(ReadFailureWords(Res.string.problem_timed_out_title), plugin(Problem.TimedOut))
        assertEquals(ReadFailureWords(Res.string.problem_sign_in_needed), plugin(Problem.Refused(401)))
        assertNull(plugin(Problem.Refused(418)).hint)
    }

    @Test
    fun aPluginsKindsAreNeverXsOwn() {
        assertEquals(ReadFailureKind.UNAVAILABLE, ReadFailureKind.of(Problem.EndpointRefused, isX = false))
        assertEquals(ReadFailureKind.UNKNOWN, ReadFailureKind.of(Problem.Signing, isX = false))
        assertEquals(ReadFailureKind.ENDPOINT_REFUSED, ReadFailureKind.of(Problem.EndpointRefused, isX = true))
        everyProblem.forEach { assertEquals(ReadFailureKind.of(it), ReadFailureKind.of(it, isX = true)) }
    }

    @Test
    fun aRequestAPluginsNetworkTurnedAwayIsNeverRetriedOnABackoff() {
        listOf(400, 401, 403, 404, 418).forEach { code ->
            assertEquals(ReadRetry.MANUAL, ReadRetries.of(Problem.Refused(code), isX = false), "HTTP $code")
            assertNull(ReadRetries.recoverable(Problem.Refused(code), isX = false))
        }
        assertEquals(ReadRetry.MANUAL, ReadRetries.of(Problem.EndpointRefused, isX = false))
        // A limit waits for its reset, which a plugin's chip rarely knows, so for the reader; what passes on its own is still retried.
        assertEquals(ReadRetry.AT_RESET, ReadRetries.of(Problem.Refused(429), isX = false))
        assertEquals(ReadRetry.AT_RESET, ReadRetries.of(Problem.RateLimited, isX = false))
        listOf(Problem.Refused(408), Problem.Refused(503), Problem.Offline, Problem.TimedOut, Problem.Other).forEach {
            assertEquals(ReadRetry.BACKOFF, ReadRetries.of(it, isX = false), "$it")
        }
        // X's refusal of the request itself waits for the reader too; its other 4xx keep the backoff.
        assertEquals(ReadRetry.MANUAL, ReadRetries.of(Problem.Refused(403)))
        assertEquals(ReadRetry.MANUAL, ReadRetries.of(Problem.Refused(404), isX = true))
        assertEquals(ReadRetry.BACKOFF, ReadRetries.of(Problem.Refused(400), isX = true))
        assertTrue(everyProblem.all { ReadRetries.of(it) == ReadRetries.of(it, isX = true) })
    }
}
