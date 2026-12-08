package com.aimdi.xtanative.data.plugins

import com.aimdi.xtanative.core.log.LogRedaction
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.HttpUrl

/**
 * What stands between the plugins and the network, so every plugin (one
 * already installed too) asks politely without a release of its own: no
 * more than [perHost] requests to one host at a time; a host that answered
 * 429 (or 503 with Retry-After) rests until it said to come back, and while
 * it rests a plugin's request is answered at once with a 429 of the guard's
 * own carrying Retry-After, so the plugin's own throttle handling runs and
 * nothing is sent into the limit; and refusals reach the log, host and code
 * only, once a minute each. XTA's own X client does not go through it.
 * Past [MAX_HOSTS] hosts asked, those idle and done resting are forgotten,
 * so a plugin reading from many hosts over a long session (a feed reader's
 * articles, a federated network's servers) keeps nothing for each.
 */
class PluginHttpGuard(
    private val network: XHttp,
    private val perHost: Int = PER_HOST,
    private val clock: () -> Long = System::currentTimeMillis,
    private val log: (String) -> Unit = ::println,
) {
    private val gates = ConcurrentHashMap<String, Semaphore>()
    private val restingUntil = ConcurrentHashMap<String, Long>()
    private val logged = ConcurrentHashMap<String, Long>()

    /** The [XHttp] plugin [id] is handed; the limits are shared, the log names the plugin. */
    fun of(id: String): XHttp = object : XHttp {
        override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean) =
            send(id, url) { network.get(url, headers, followRedirects) }

        override suspend fun post(url: HttpUrl, headers: Map<String, String>) =
            send(id, url) { network.post(url, headers) }

        override suspend fun post(url: HttpUrl, headers: Map<String, String>, body: String, contentType: String) =
            send(id, url) { network.post(url, headers, body, contentType) }
    }

    private suspend fun send(id: String, url: HttpUrl, call: suspend () -> XResponse): XResponse {
        val host = bucketOf(url.host.lowercase())
        resting(host)?.let { return it }
        if (gates.size > MAX_HOSTS || restingUntil.size > MAX_HOSTS) forgetIdle()
        return gates.getOrPut(host) { Semaphore(perHost) }.withPermit {
            // A request that queued while the host was refused is not sent into it either.
            resting(host) ?: call().also { answer -> heard(id, host, answer) }
        }
    }

    /** Hosts with no request under way and no rest left; one asked again meanwhile only gets a gate anew. */
    private fun forgetIdle() {
        val now = clock()
        gates.entries.removeIf { it.value.availablePermits == perHost }
        restingUntil.entries.removeIf { it.value <= now }
    }

    /** How many hosts a gate or a rest is kept for (tests). */
    internal val hostsKept: Int get() = maxOf(gates.size, restingUntil.size)

    /** The guard's own 429 while [host] rests, or null when it may be asked. */
    private fun resting(host: String): XResponse? {
        val until = restingUntil[host] ?: return null
        val left = until - clock()
        if (left <= 0) {
            restingUntil.remove(host, until)
            return null
        }
        return refusal(left)
    }

    private fun heard(id: String, host: String, answer: XResponse) {
        if (answer.code < 400) return
        val rest = restOf(answer, clock())
        if (rest != null) restingUntil.merge(host, clock() + rest, ::maxOf)
        note(id, host, answer.code, rest)
    }

    private fun note(id: String, host: String, code: Int, rest: Long?) {
        val now = clock()
        val key = "$host $code"
        val last = logged[key]
        if (last != null && now - last < LOG_EVERY_MILLIS) return
        if (logged.size > LOG_KEYS) logged.clear()
        logged[key] = now
        val resting = rest?.let { ", resting ${(it + 999) / 1000} s" }.orEmpty()
        log(LogRedaction.redact("XTA Native: plugin $id: $host answered $code$resting"))
    }

    companion object {
        const val PER_HOST = 4
        const val MIN_REST_MILLIS = 10_000L
        const val MAX_REST_MILLIS = 30 * 60_000L
        const val DEFAULT_REST_MILLIS = 60_000L
        private const val LOG_EVERY_MILLIS = 60_000L
        private const val LOG_KEYS = 1_000

        /** More hosts than plugins ask at once, past which the idle ones are forgotten. */
        const val MAX_HOSTS = 256

        /** Shared rate-limit buckets for subdomain-hosted platforms so N newsletters cannot multiply concurrency into one backend. */
        internal fun bucketOf(host: String): String = when {
            host == "substack.com" || host.endsWith(".substack.com") -> "substack.com"
            else -> host
        }

        /** The header that marks a 429 as the guard's own, not the host's. */
        const val GUARD_HEADER = "X-XTA-Resting"

        /** The guard's answer while a host rests [leftMillis] more. */
        fun refusal(leftMillis: Long): XResponse = XResponse(
            429,
            "",
            mapOf("Retry-After" to listOf(((leftMillis + 999) / 1000).coerceAtLeast(1).toString()), GUARD_HEADER to listOf("1")),
        )

        /**
         * How long a host that gave [answer] rests, clamped to 10 s – 30 min:
         * a 429 always (60 s when it did not say), a 503 only when it set
         * Retry-After. Retry-After is seconds or an HTTP date; without it a
         * rate-limit reset is seconds to wait, or an epoch second when large.
         */
        fun restOf(answer: XResponse, now: Long): Long? {
            val retryAfter = answer.header("retry-after")?.let { retryAfterMillis(it, now) }
            if (answer.code == 503 && retryAfter == null) return null
            if (answer.code != 429 && answer.code != 503) return null
            val reset = retryAfter
                ?: (answer.header("x-ratelimit-reset") ?: answer.header("ratelimit-reset"))?.let { resetMillis(it, now) }
            return (reset ?: DEFAULT_REST_MILLIS).coerceIn(MIN_REST_MILLIS, MAX_REST_MILLIS)
        }

        private fun retryAfterMillis(value: String, now: Long): Long? {
            val text = value.trim()
            text.toDoubleOrNull()?.let { return (it * 1000).toLong() }
            return try {
                ZonedDateTime.parse(text, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() - now
            } catch (e: Exception) {
                null
            }
        }

        private fun resetMillis(value: String, now: Long): Long? {
            val seconds = value.trim().toDoubleOrNull() ?: return null
            return if (seconds > EPOCH_SECONDS_FROM) (seconds * 1000).toLong() - now else (seconds * 1000).toLong()
        }

        /** A reset this large is a moment (epoch seconds, 2001 on), not a wait. */
        private const val EPOCH_SECONDS_FROM = 1_000_000_000.0
    }
}
