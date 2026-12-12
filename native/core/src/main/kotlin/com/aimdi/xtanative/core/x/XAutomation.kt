package com.aimdi.xtanative.core.x

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.x.http.XResponse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** X's own error codes that change how the transport treats an account, whatever the HTTP status they came with. */
object XErrorCodes {
    /** "Rate limit exceeded": a 429 by another name. */
    const val RATE_LIMITED = 88

    /** Daily read limit exceeded for this account: a per-account rate limit, not an automation block. */
    const val DAILY_LIMIT = 344

    /** Account temporarily locked by X (verification/captcha needed): parked longer, never trips the global pause. */
    const val ACCOUNT_LOCKED = 326

    /** X took the request itself for automation: rests the account, and two accounts in a window pause every read. */
    const val AUTOMATION_SUSPECTED = 226

    /** The session's csrf cookie and header do not match: its sign-in is broken, like a 401. */
    const val CSRF_MISMATCH = 353

    /** X's own codes for a sign-in it no longer takes ("Could not authenticate you", "Invalid or expired token", "Bad Authentication data"). */
    const val AUTH_FAILED = 32
    const val INVALID_TOKEN = 89
    const val BAD_AUTH = 215

    /** X's server-side transient GraphQL codes ("Over capacity", "Internal error" / "Dependency: Unspecified"). */
    const val OVER_CAPACITY = 130
    const val INTERNAL_ERROR = 131

    /** Codes that signal X flagged the request as automated (226). */
    val AUTOMATION = setOf(AUTOMATION_SUSPECTED)

    /** Codes that mean X no longer takes the caller's session, even when served with HTTP 200. */
    val SESSION_ERRORS = setOf(AUTH_FAILED, INVALID_TOKEN, BAD_AUTH)

    /** Transient server-side GraphQL errors safe to retry once on the same account when no data arrived. */
    val TRANSIENT_SERVER_ERRORS = setOf(OVER_CAPACITY, INTERNAL_ERROR)

    /** Codes that can only ever describe the caller's own session or quota, even when X attaches a GraphQL path. */
    private val ALWAYS_CALLER_CODES = setOf(RATE_LIMITED, DAILY_LIMIT, CSRF_MISMATCH) + SESSION_ERRORS

    /** The codes in X's `errors` list, empty when the body carries none. */
    fun of(response: XResponse): Set<Int> {
        if (!response.body.contains("\"errors\"")) return emptySet()
        val parsed = runCatching { J.parse(response.body) }.getOrNull() ?: return emptySet()
        return parsed["errors"].list.mapNotNull(::errorCode).toSet()
    }

    /**
     * The codes that speak of the account that asked:
     * - any error carrying X's Bouncer redirect (`bounce.bounce_location`), which
     *   always targets the caller's own locked session even when X attaches a
     *   GraphQL `path` or partial profile `data` alongside it (e.g.
     *   UserByScreenName, UserByRestId, UserOriginalsTimeline, SearchTimeline);
     * - root-level errors (no GraphQL `path`) on a failed answer or one whose
     *   `data` carries no real content (empty wrappers or `__typename`-only shells);
     * - caller-only quota/session codes (88, 344, 353) with a GraphQL `path` on a
     *   failed answer or empty/shell `data`.
     * Partial content errors beside real data without a `bounce` (such as a quoted
     * post's locked author) are ignored so they never blame the caller's account.
     */
    fun ofAccount(response: XResponse): Set<Int> {
        if (!response.body.contains("\"errors\"")) return emptySet()
        val parsed = runCatching { J.parse(response.body) }.getOrNull() ?: return emptySet()
        val errors = parsed["errors"].list
        val bounced = errors
            .filter(::hasBounce)
            .map { errorCode(it) ?: ACCOUNT_LOCKED }
            .toSet()
        if (bounced.isNotEmpty()) return bounced
        val emptyData = isEmptyData(parsed["data"].raw)
        val callerScoped = !response.isSuccessful || emptyData
        val codes = errors
            .filter { error ->
                error["path"].list.isEmpty() ||
                    (callerScoped && errorCode(error) in ALWAYS_CALLER_CODES)
            }
            .mapNotNull(::errorCode)
            .toSet()
        if (codes.isEmpty() || !response.isSuccessful) return codes
        return if (emptyData) codes else emptySet()
    }

    /**
     * Whether [response] is an HTTP 200 GraphQL answer with no real data and a
     * transient server-side error (code 130/131, Dependency: Unspecified,
     * Internal error, Over capacity), safe to retry once on the same account
     * just like an HTTP 500.
     */
    fun isTransientServerError(response: XResponse): Boolean {
        if (!response.isSuccessful || !response.body.contains("\"errors\"")) return false
        val parsed = runCatching { J.parse(response.body) }.getOrNull() ?: return false
        if (!isEmptyData(parsed["data"].raw)) return false
        val errors = parsed["errors"].list
        if (errors.isEmpty() || ofAccount(response).isNotEmpty()) return false
        return errors.any { error ->
            val code = errorCode(error)
            val message = error["message"].string.orEmpty()
            code in TRANSIENT_SERVER_ERRORS ||
                (code == null && (
                    message.startsWith("Dependency:", ignoreCase = true) ||
                        message.equals("Internal error", ignoreCase = true) ||
                        message.equals("Over capacity", ignoreCase = true)
                    ))
        }
    }

    private fun hasBounce(error: J): Boolean =
        !error["bounce"]["bounce_location"].string.isNullOrBlank() ||
            !error["extensions"]["bounce"]["bounce_location"].string.isNullOrBlank()

    private fun errorCode(error: J): Int? =
        error["code"].int ?: error["extensions"]["code"].int

    private fun isEmptyData(element: JsonElement?): Boolean = when (element) {
        null, is JsonNull -> true
        is JsonObject -> element.entries.all { (key, value) ->
            (key == "__typename" && (value as? JsonPrimitive)?.contentOrNull != "UserUnavailable") || isEmptyData(value)
        }
        is JsonArray -> element.all(::isEmptyData)
        else -> false
    }
}

/**
 * The pause on every X read: one account X calls automated rests on its
 * own ([XAccountPolicy.AUTOMATION_PAUSE_MILLIS]); two within
 * [XAccountPolicy.AUTOMATION_WINDOW_MILLIS] stop every read for
 * [XAccountPolicy.GLOBAL_PAUSE_MILLIS], since X is looking at all of them.
 * Kept in memory: each account's own pause is in its health and outlives a
 * restart.
 */
class XReadPause {
    private val reports = ArrayList<Pair<String, Long>>()
    private val until = MutableStateFlow<Long?>(null)

    /** Until when every X read is paused; null while none is. Its end is not cleared: compare with the clock. */
    val pausedUntil: StateFlow<Long?> = until.asStateFlow()

    fun activeUntil(now: Long): Long? = until.value?.takeIf { it > now }

    /** [account] was called automated at [now]; the global pause's end once that makes two accounts. */
    @Synchronized
    fun report(account: String, now: Long): Long? {
        reports.removeAll { (_, at) -> now - at > XAccountPolicy.AUTOMATION_WINDOW_MILLIS }
        reports += account to now
        if (reports.map { it.first }.distinct().size < 2) return activeUntil(now)
        reports.clear()
        return (now + XAccountPolicy.GLOBAL_PAUSE_MILLIS).also { until.value = it }
    }
}
