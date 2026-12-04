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

    /** Codes that signal X flagged the request as automated (226). */
    val AUTOMATION = setOf(AUTOMATION_SUSPECTED)

    /** The codes in X's `errors` list, empty when the body carries none. */
    fun of(response: XResponse): Set<Int> {
        if (!response.body.contains("\"errors\"")) return emptySet()
        val parsed = runCatching { J.parse(response.body) }.getOrNull() ?: return emptySet()
        return parsed["errors"].list.mapNotNull { it["code"].int }.toSet()
    }

    /**
     * The codes that speak of the account that asked: root-level errors (no
     * GraphQL `path`) on a failed answer or one that carries no `data`; none on
     * a successful answer with data, and never errors carrying a GraphQL `path`
     * (which describe a target post or author inside the response, such as a
     * quoted post or profile whose author is locked with 326).
     */
    fun ofAccount(response: XResponse): Set<Int> {
        if (!response.body.contains("\"errors\"")) return emptySet()
        val parsed = runCatching { J.parse(response.body) }.getOrNull() ?: return emptySet()
        val codes = parsed["errors"].list
            .filter { it["path"].list.isEmpty() }
            .mapNotNull { it["code"].int }
            .toSet()
        if (codes.isEmpty() || !response.isSuccessful) return codes
        return if (isEmptyData(parsed["data"].raw)) codes else emptySet()
    }

    private fun isEmptyData(element: JsonElement?): Boolean = when (element) {
        null, is JsonNull -> true
        is JsonObject -> element.values.all(::isEmptyData)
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
