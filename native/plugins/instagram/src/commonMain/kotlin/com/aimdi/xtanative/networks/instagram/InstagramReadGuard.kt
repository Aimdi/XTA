package com.aimdi.xtanative.networks.instagram

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.networks.NetworkRequestException
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * How much a signed-in session may read, as the Threads plugin guards the
 * same Meta account (ThreadsGuardLimits): 15 reads in five minutes, 60 an
 * hour, 300 a day. A 429 rests a session 30 minutes, six hours for another
 * within a day of the last rest, then a day; a guest, which has no account
 * to lose, rests [guestRestMillis]. Meta's Retry-After is honoured when it
 * asks for longer (up to [longestRetryAfterMillis]), or, for a guest, when it
 * says when.
 */
data class InstagramGuardLimits(
    val perFiveMinutes: Int = 15,
    val perHour: Int = 60,
    val perDay: Int = 300,
    val ladderMillis: List<Long> = listOf(30 * MINUTE, 6 * HOUR, DAY),
    val signalWindowMillis: Long = DAY,
    val guestRestMillis: Long = 15 * MINUTE,
    val longestRetryAfterMillis: Long = 7 * DAY,
) {
    internal val windows: List<Pair<Long, Int>> get() = listOf(5 * MINUTE to perFiveMinutes, HOUR to perHour, DAY to perDay)

    companion object {
        const val MINUTE = 60 * 1000L
        const val HOUR = 60 * MINUTE
        const val DAY = 24 * HOUR
    }
}

/** What the guard keeps across restarts, as epoch milliseconds; no cookie or token is in it. */
data class InstagramGuardKept(
    val sent: List<Long> = emptyList(),
    val rung: Int = 0,
    val restEnd: Long? = null,
    val sessionRestUntil: Long? = null,
    val guestRestUntil: Long? = null,
) {
    fun encode(): String = buildJsonObject {
        put("sent", JsonArray(sent.map(::JsonPrimitive)))
        put("rung", rung)
        restEnd?.let { put("rest_end", it) }
        sessionRestUntil?.let { put("session_rest_until", it) }
        guestRestUntil?.let { put("guest_rest_until", it) }
    }.toString()

    companion object {
        /** [text] as [encode] wrote it; anything else reads as nothing kept. */
        fun decode(text: String?): InstagramGuardKept {
            val root = J.parse(text.orEmpty())
            return InstagramGuardKept(
                sent = root["sent"].list.mapNotNull { it.long },
                rung = root["rung"].int?.coerceAtLeast(0) ?: 0,
                restEnd = root["rest_end"].long,
                sessionRestUntil = root["session_rest_until"].long,
                guestRestUntil = root["guest_rest_until"].long,
            )
        }
    }
}

/**
 * The one place an Instagram request asks whether it may leave: never while
 * a 429 rests it, and, with a session, never past a rolling budget. Each
 * change is handed to [onChange] to be kept for the next start.
 */
class InstagramReadGuard(
    kept: InstagramGuardKept = InstagramGuardKept(),
    private val clock: () -> Long = System::currentTimeMillis,
    val limits: InstagramGuardLimits = InstagramGuardLimits(),
    private val onChange: (InstagramGuardKept) -> Unit = {},
) {
    @Volatile
    var kept: InstagramGuardKept = kept
        private set

    /** Why a request may not leave now, nothing sent; else null, and a session request is counted as sent. */
    fun depart(session: Boolean): NetworkRequestException? = synchronized(this) {
        val now = clock()
        val held = kept
        val until = if (session) {
            listOfNotNull(held.sessionRestUntil?.takeIf { it > now }, spentUntil(held.sent, now)).maxOrNull()
        } else {
            held.guestRestUntil?.takeIf { it > now }
        }
        if (until != null) return refused(until)
        if (session) change { it.copy(sent = (it.sent.filter { at -> now - at < InstagramGuardLimits.DAY } + now).takeLast(KEPT_MAX)) }
        null
    }

    /** Instagram limited a request: its kind rests from now, and the end of the rest is returned. */
    fun limited(session: Boolean, retryAfterMillis: Long?): Instant = synchronized(this) {
        val now = clock()
        val asked = retryAfterMillis?.coerceIn(0, limits.longestRetryAfterMillis)
        var until = 0L
        change { held ->
            if (!session) {
                until = maxOf(now + (asked ?: limits.guestRestMillis), held.guestRestUntil ?: 0L)
                held.copy(guestRestUntil = until)
            } else {
                val last = held.restEnd
                val rung = if (last != null && now - last < limits.signalWindowMillis) minOf(held.rung + 1, limits.ladderMillis.lastIndex) else 0
                until = maxOf(now + limits.ladderMillis[rung], now + (asked ?: 0L), held.sessionRestUntil ?: 0L)
                held.copy(rung = rung, restEnd = until, sessionRestUntil = until)
            }
        }
        Instant.ofEpochMilli(until)
    }

    private fun change(edit: (InstagramGuardKept) -> InstagramGuardKept) {
        kept = edit(kept)
        onChange(kept)
    }

    /** When the next session read may leave, if a rolling budget is spent at [now]. */
    private fun spentUntil(sent: List<Long>, now: Long): Long? = limits.windows.mapNotNull { (window, allowed) ->
        val inside = sent.filter { now - it < window }
        if (inside.size < allowed) null else inside[inside.size - allowed] + window
    }.maxOrNull()

    private fun refused(until: Long): NetworkRequestException = Instant.ofEpochMilli(until).let {
        NetworkRequestException(InstagramClient.NETWORK, InstagramClient.RATE_LIMITED, "Instagram reads rest until $it", retryAt = it)
    }

    companion object {
        private const val KEPT_MAX = 400

        /** Retry-After, in seconds or as an HTTP date, as milliseconds from [now]; null when none reads. */
        fun retryAfter(value: String?, now: Long): Long? {
            val text = value?.trim()?.ifEmpty { null } ?: return null
            text.toLongOrNull()?.let { return (it * 1000).takeIf { millis -> millis > 0 } }
            return runCatching { ZonedDateTime.parse(text, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() - now }
                .getOrNull()?.takeIf { it > 0 }
        }
    }
}
