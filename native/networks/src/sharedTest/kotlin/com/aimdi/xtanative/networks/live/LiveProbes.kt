package com.aimdi.xtanative.networks.live

import com.aimdi.xtanative.networks.NetworkFailure
import java.io.IOException
import kotlinx.coroutines.TimeoutCancellationException
import org.junit.jupiter.api.Assumptions.assumeTrue

// What the live probes (every `*LiveTest`, CI's live job) share. This folder
// is compiled into :networks' tests and into every plugin's desktopTest
// (networks/build.gradle.kts, plugins/build.gradle.kts, tool/jvmcheck.sh);
// :core's XLiveTest reads X's own failures the same way.

/** The mark of a probe's inconclusive line in the log, which the live job's summary lists (tool/live_summary.py). */
const val INCONCLUSIVE_MARK: String = "LIVE inconclusive:"

/**
 * Whether a live read's failure is the network not serving it at all: it
 * throttled the reader, stood behind an outage, maintenance or a challenge
 * page, or never answered. None of that says whether the reader still reads
 * the network, so a probe that meets it is inconclusive, not failed. An
 * answer that came and could not be read, a missing account or a changed
 * payload, is none of these: it still fails the probe.
 */
object Unserved {
    /** The statuses of a network that is down, in maintenance, or behind a gateway that lost it (Cloudflare's 52x). */
    private val DOWN: Set<Int> = setOf(502, 503, 504) + (520..530)

    /** Words of the challenge pages a firewall shows a data centre in place of the page (Cloudflare's, DDoS-Guard's). */
    private val CHALLENGES = listOf("just a moment", "attention required", "cf-chl", "ddos-guard")

    /** How deep a failure's causes are looked through: a reading layer wraps what its transport threw. */
    private const val MAX_CAUSES = 8

    /**
     * Why [failure] says the network did not serve the read, or null when it
     * answered and the read failed on what it said. A 429 is every reading
     * layer's word for its network's throttle; [own] names what a network
     * says besides (a ban page, a throttle its reading layer keeps apart).
     */
    fun reason(failure: Throwable, own: (Throwable) -> String? = { null }): String? =
        generateSequence(failure) { it.cause }.take(MAX_CAUSES).firstNotNullOfOrNull { own(it) ?: generic(it) }

    /** Why an answer with [code] is the network not serving the read, or null when it is an answer to read. */
    fun status(code: Int): String? = when (code) {
        429 -> "rate limited (429)"
        in DOWN -> "down or in maintenance ($code)"
        else -> null
    }

    private fun generic(failure: Throwable): String? = when (failure) {
        is IOException -> "no answer (${failure.javaClass.simpleName}: ${failure.message})"
        is TimeoutCancellationException -> "no answer in time (${failure.message})"
        is NetworkFailure -> failure.code?.let { code -> status(code) ?: challenge(code, failure.message) }
        else -> null
    }

    private fun challenge(code: Int, message: String?): String? =
        "behind a challenge page ($code)".takeIf { code == 403 && CHALLENGES.any { message.orEmpty().contains(it, ignoreCase = true) } }
}

/**
 * Logs [why] as a part of a probe that could not be read ([INCONCLUSIVE_MARK]),
 * for a probe that goes on with its other parts.
 */
fun noteInconclusive(why: String) = println("$INCONCLUSIVE_MARK $why")

/** Ends the running probe as inconclusive: [why] goes to the log ([noteInconclusive]) and to JUnit, which skips the test. */
fun inconclusive(why: String): Nothing {
    noteInconclusive(why)
    assumeTrue(false, why)
    error("JUnit went on past a failed assumption: $why")
}

/**
 * [read]'s answer; when [network] did not serve it ([Unserved], with the
 * network's [own] signals), the probe is [inconclusive], naming [what] it
 * read and why. Any other failure fails the probe as it is.
 */
suspend fun <T> served(network: String, what: String, own: (Throwable) -> String? = { null }, read: suspend () -> T): T = try {
    read()
} catch (e: Exception) {
    val why = Unserved.reason(e, own) ?: throw e
    inconclusive("$network did not serve $what: $why")
}
