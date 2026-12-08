package com.aimdi.xtanative.ui.feed

import com.aimdi.xtanative.core.x.XReadLog
import com.aimdi.xtanative.networks.NetworkFailure
import java.io.InterruptedIOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException

/**
 * A plugin's failed read for a timeline, as Diagnostics' recent reads keep
 * it beside X's: the plugin's name, the failure's type, the network's HTTP
 * status and what the timeline then said of it. Only what the app is handed
 * with the failure; never its message, which is the plugin's to word and may
 * name what was asked.
 */
object SourceFailures {
    /**
     * [read], the plugin named [name] read for a timeline, kept in [log]
     * when it fails. A read cut short by the timeline's time limit timed
     * out; one the reader left is cancelled, and not kept.
     */
    suspend fun <T> noting(log: XReadLog, name: () -> String, read: suspend () -> T): T {
        val started = System.nanoTime()
        try {
            return read()
        } catch (error: Throwable) {
            val millis = (System.nanoTime() - started) / 1_000_000
            when (error) {
                is TimeoutCancellationException -> log.noteFailed(whatOf(name()), millis, timedOut = true, failure = XReadLog.CALLERS_LIMIT, detail = null)
                is CancellationException -> Unit
                else -> log.noteFailed(whatOf(name()), millis, timedOut = error is InterruptedIOException, failure = categoryOf(error), detail = detailOf(error))
            }
            throw error
        }
    }

    /** How a plugin's read is named among the reads. */
    fun whatOf(name: String): String = "plugin $name"

    /**
     * The failure's category, in the words X's reads use ([XReadLog.failureOf]):
     * a network's answer by its status, where 200 is an answer that could
     * not be used. Null for a read that ran out of time, which its outcome says.
     */
    fun categoryOf(error: Throwable): String? = when (error) {
        is NetworkFailure -> when (val code = error.code) {
            null -> "unknown"
            200 -> "unusableAnswer 200"
            429 -> "rateLimited 429"
            401 -> "session 401"
            500, 502, 503, 504 -> "serviceUnavailable $code"
            403, 404 -> "unavailable $code"
            else -> "refused $code"
        }
        is InterruptedIOException -> null
        else -> XReadLog.failureOf(error)
    }

    /** The failure's type and the step it came from, the network's status, and the problem the timeline's chip shows for it. */
    fun detailOf(error: Throwable): String = listOfNotNull(
        XReadLog.typeOf(error),
        (error as? NetworkFailure)?.code?.let { "HTTP $it" },
        "shown as ${sourceProblemOf(error)}",
    ).joinToString(" · ")
}
