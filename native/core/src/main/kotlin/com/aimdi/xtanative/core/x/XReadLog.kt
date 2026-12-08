package com.aimdi.xtanative.core.x

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.core.x.signing.SigningUnavailableException
import java.io.IOException
import java.io.InterruptedIOException
import java.time.Instant
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl

/** How a read ended, in XTA's words (read_activity.dart's ReadOutcome). */
enum class XReadOutcome(val word: String) {
    PENDING("pending"),
    COMPLETED("completed"),
    FAILED("failed"),
    TIMED_OUT("timedOut"),
    CANCELLED("cancelled"),
}

/**
 * One request a read sent X: the handle of the [account] that asked (`guest`
 * for a guest's), X's HTTP [status] (null when no answer came, and [error]
 * then names the failure's type), how long it took, and X's own error code
 * and message when the answer carried `errors`. Never the account's cookie
 * or tokens, nor the answer itself.
 */
data class XReadAttempt(
    val account: String,
    val status: Int?,
    val millis: Long,
    val errorCode: Int? = null,
    val errorMessage: String? = null,
    val error: String? = null,
) {
    /** `@reader HTTP 400, X 336 "The following features cannot be null" 790ms`. */
    fun text(): String {
        val answer = status?.let { "HTTP $it" } ?: "no answer${error?.let { " ($it)" }.orEmpty()}"
        val said = if (errorCode == null && errorMessage == null) "" else ", X ${errorCode ?: "error"}${errorMessage?.let { " \"$it\"" }.orEmpty()}"
        return "$account $answer$said ${millis}ms"
    }
}

/**
 * A read as Diagnostics lists it: [what] was read (an endpoint's name, or a
 * plugin's), when it started, how it ended and how long it took. One that
 * failed says why: its category ([failure], [XReadLog.failureOf]), the
 * failure's type ([detail], [XReadLog.typeOf]), each request it sent X
 * ([attempts]; null for a read that is not X's) and, for a search, how long
 * its query was and whose posts it asked for first ([asked]).
 */
data class XReadRecord(
    val what: String,
    val startedAt: Long,
    val outcome: XReadOutcome,
    val millis: Long,
    val failure: String? = null,
    val detail: String? = null,
    val attempts: List<XReadAttempt>? = null,
    val asked: String? = null,
) {
    /** Whether the read brought nothing through a failure: a cancelled read is not one. */
    val failed: Boolean get() = outcome == XReadOutcome.FAILED || outcome == XReadOutcome.TIMED_OUT

    /** The read in one line, as the report lists it; a failed one with what tells why. */
    fun line(): String {
        val head = "${Instant.ofEpochMilli(startedAt)} $what ${outcome.word}${failure?.let { " ($it)" }.orEmpty()} ${millis}ms"
        return if (failed) (listOf(head) + listOfNotNull(detail, attempts?.let(::sent), asked)).joinToString(" · ") else head
    }

    private fun sent(attempts: List<XReadAttempt>): String {
        if (attempts.isEmpty()) return "sent no request"
        val accounts = attempts.map { it.account }.distinct().size
        val counts = "sent ${attempts.size} ${if (attempts.size == 1) "request" else "requests"} to $accounts ${if (accounts == 1) "account" else "accounts"}"
        return "$counts: ${attempts.joinToString("; ") { it.text() }}"
    }
}

/**
 * The reads asked of X lately, as XTA's ReadActivityLog keeps them for
 * Diagnostics' "Recent read operations": which read, when it started, how it
 * ended (a failure by its category) and how long it took. A failed read also
 * keeps what tells why ([XReadRecord]): the accounts asked, by handle, X's
 * status and its own error for each, and the failure's type. Never a cookie,
 * a token, a header, the query asked (a search's is kept as its length and
 * first handle), what X answered, nor the text of an error of the app's own.
 * The [capacity] newest are kept, in the order they started, and the
 * [failuresKept] newest failures beyond them, so a failure is still there
 * after a screenful of reads that went well.
 */
class XReadLog(
    private val capacity: Int = 60,
    private val clock: () -> Long = System::currentTimeMillis,
    private val failuresKept: Int = FAILURES_KEPT,
) {
    /**
     * A read under way or ended; it rides in the read's coroutine context,
     * where [watching] finds it. [ofX] unless the read is another source's.
     */
    private class Entry(val what: String, val startedAt: Long, private val started: Long, ofX: Boolean = true) : AbstractCoroutineContextElement(Entry) {
        companion object Key : CoroutineContext.Key<Entry>

        private var outcome = XReadOutcome.PENDING
        private var failure: String? = null
        private var detail: String? = null
        private var ended: Long? = null
        private var attempts: List<XReadAttempt>? = if (ofX) emptyList() else null
        private var asked: String? = null

        /** Ends the read once, and says whether it did: a later word of it changes nothing. */
        @Synchronized
        fun end(how: XReadOutcome, why: String? = null, type: String? = null): Boolean {
            if (outcome != XReadOutcome.PENDING) return false
            failure = why
            detail = type
            ended = System.nanoTime()
            outcome = how
            return true
        }

        /** X answered, but the answer could not be used: the read failed after all. */
        @Synchronized
        fun unusable(why: String, type: String): Boolean {
            if (outcome != XReadOutcome.COMPLETED) return false
            failure = why
            detail = type
            outcome = XReadOutcome.FAILED
            return true
        }

        @Synchronized
        fun sent(attempt: XReadAttempt, url: HttpUrl) {
            if (attempts.isNullOrEmpty()) asked = askedOf(url)
            attempts = attempts.orEmpty() + attempt
        }

        @Synchronized
        fun record(): XReadRecord =
            XReadRecord(what, startedAt, outcome, ((ended ?: System.nanoTime()) - started) / 1_000_000, failure, detail, attempts, asked)
    }

    /** The read one of the client's calls tracked last, for [answering] to fail when its answer could not be used. */
    private class Answering : AbstractCoroutineContextElement(Answering) {
        companion object Key : CoroutineContext.Key<Answering>

        @Volatile var last: Entry? = null
    }

    private val entries = ArrayDeque<Entry>()
    private val failures = ArrayDeque<Entry>()

    /**
     * [read] run as one read named [what] (an endpoint's name), and kept with
     * how it ended. A read cut short by a time limit its caller set is timed
     * out, as one that ran out of its own time is; one the caller cancelled
     * is cancelled, and no failure.
     */
    suspend fun <T> track(what: String, read: suspend () -> T): T {
        val entry = begin(what)
        currentCoroutineContext()[Answering]?.last = entry
        try {
            return withContext(entry) { read() }.also { entry.end(XReadOutcome.COMPLETED) }
        } catch (error: Throwable) {
            when (error) {
                is TimeoutCancellationException -> fail(entry, XReadOutcome.TIMED_OUT, CALLERS_LIMIT)
                is CancellationException -> entry.end(XReadOutcome.CANCELLED)
                is InterruptedIOException -> fail(entry, XReadOutcome.TIMED_OUT, type = typeOf(error))
                else -> fail(entry, XReadOutcome.FAILED, failureOf(error), typeOf(error))
            }
            throw error
        }
    }

    /**
     * [block] as one of the client's calls, which reads X ([track]) and then
     * parses the answer: when X answered and [block] still fails (X's own
     * error in place of what was asked, or a parser's), the read is kept as
     * failed with that, not as completed.
     */
    suspend fun <T> answering(block: suspend () -> T): T {
        val scope = Answering()
        try {
            return withContext(scope) { block() }
        } catch (error: Throwable) {
            if (error !is CancellationException) scope.last?.let { if (it.unusable(failureOf(error), typeOf(error))) keep(it) }
            throw error
        }
    }

    /**
     * A failed read that was not X's (a plugin's feed for a timeline), kept
     * beside X's: [what] names it, [millis] is how long it took, [failure]
     * its category and [detail] its type and status. [timedOut] when it ran
     * out of time.
     */
    fun noteFailed(what: String, millis: Long, timedOut: Boolean, failure: String?, detail: String?) {
        val entry = Entry(what, clock() - millis, System.nanoTime() - millis * 1_000_000, ofX = false)
        begin(entry)
        fail(entry, if (timedOut) XReadOutcome.TIMED_OUT else XReadOutcome.FAILED, failure, detail)
    }

    /** The reads kept, oldest first: the newest [capacity], and before them the failures kept from earlier. */
    @Synchronized
    fun records(): List<XReadRecord> = (failures.filterNot { it in entries } + entries).map { it.record() }

    /** One line a read, oldest first, as XTA's report lists them. */
    fun snapshot(): List<String> = records().map { it.line() }

    private fun begin(what: String): Entry = Entry(what, clock(), System.nanoTime()).also(::begin)

    @Synchronized
    private fun begin(entry: Entry) {
        if (capacity <= 0) return
        entries.addLast(entry)
        while (entries.size > capacity) entries.removeFirst()
    }

    private fun fail(entry: Entry, how: XReadOutcome, why: String? = null, type: String? = null) {
        if (entry.end(how, why, type)) keep(entry)
    }

    /** [entry] failed: it stays among the failures once newer reads have taken its place among the newest. */
    @Synchronized
    private fun keep(entry: Entry) {
        if (capacity <= 0 || failuresKept <= 0) return
        failures.addLast(entry)
        while (failures.size > failuresKept) failures.removeFirst()
    }

    /** [XHttp] telling the read under way of every GET it sends for it. */
    private class Watched(private val http: XHttp, private val accounts: () -> List<XAccount>) : XHttp {
        override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean): XResponse {
            val entry = currentCoroutineContext()[Entry] ?: return http.get(url, headers, followRedirects)
            val started = System.nanoTime()
            fun millis() = (System.nanoTime() - started) / 1_000_000
            val response = try {
                http.get(url, headers, followRedirects)
            } catch (error: Throwable) {
                entry.sent(XReadAttempt(who(headers), null, millis(), error = error::class.simpleName.takeIf { error !is CancellationException }), url)
                throw error
            }
            val said = errorOf(response)
            entry.sent(XReadAttempt(who(headers), response.code, millis(), said?.get("code")?.int, said?.get("message")?.string?.let { plain(it, headers) }), url)
            return response
        }

        override suspend fun post(url: HttpUrl, headers: Map<String, String>): XResponse = http.post(url, headers)

        override suspend fun post(url: HttpUrl, headers: Map<String, String>, body: String, contentType: String): XResponse =
            http.post(url, headers, body, contentType)

        /** Whose request [headers] are: an account by its handle, or its place among the accounts when it has none. */
        private fun who(headers: Map<String, String>): String {
            if (headers.keys.any { it.equals("x-guest-token", ignoreCase = true) }) return "guest"
            val pool = accounts()
            val index = pool.indexOfFirst { account -> account.headers.isNotEmpty() && account.headers.all { (name, value) -> headers[name] == value } }
            return pool.getOrNull(index)?.let { account -> account.screenName?.let { "@$it" } ?: "account ${index + 1}" } ?: "unknown account"
        }
    }

    companion object {
        /** The failures kept beyond the newest reads. */
        const val FAILURES_KEPT = 20

        /** Why a read timed out that had time of its own left: whoever asked for it waited no longer. */
        const val CALLERS_LIMIT = "the caller's time limit"

        /** The longest of X's own error message a report carries. */
        private const val MESSAGE_CHARS = 200

        /** A header value shorter than this is no secret worth looking for in X's words. */
        private const val SECRET_CHARS = 8

        private val SECRET_HEADERS = setOf("cookie", "authorization", "x-csrf-token", "x-guest-token", "x-client-transaction-id")
        private val FIRST_HANDLE = Regex("""\bfrom:(\w+)""")
        private val SPACES = Regex("""\s+""")

        /**
         * [http] as the transport sends through it, telling the read under
         * way ([track]) of each request: which of [accounts] asked, by its
         * handle, X's status and its own error, and how long it took.
         */
        internal fun watching(http: XHttp, accounts: () -> List<XAccount>): XHttp = Watched(http, accounts)

        /**
         * A failure's category for the report, with X's HTTP status where it
         * answered one (`rateLimited 429`, `unavailable 403`), as XTA's
         * readFailureLabel writes it; anything else names its type.
         */
        fun failureOf(error: Throwable): String = when (error) {
            is XRateLimitedException -> "rateLimited"
            is XNoAccountException -> "session"
            is XEndpointRefusedException -> "endpointRefused"
            is XRequestException -> statusOf(error)
            is XAnswerException -> if (error.errorCode in SESSION_ERRORS) "session" else unknown(error)
            is SigningUnavailableException -> "transactionUnavailable"
            is InterruptedIOException -> "timedOut"
            is IOException -> "connection"
            else -> unknown(error)
        }

        /**
         * A failure's type for the report: its class, X's status or error
         * code where it carries one, what caused it, and, for a failure that
         * is none of the app's typed ones (a parser's, most often), the step
         * of the app's code it came from. Never its message.
         */
        fun typeOf(error: Throwable): String = listOfNotNull(
            error::class.simpleName ?: "Throwable",
            (error as? XRequestException)?.let { "HTTP ${it.code}" },
            (error as? XAnswerException)?.errorCode?.let { "X code $it" },
            error.cause?.let { "cause ${it::class.simpleName}" },
            stepOf(error)?.let { "at $it" },
        ).joinToString(" ")

        private fun stepOf(error: Throwable): String? {
            if (error is XReadException || error is IOException || error is SigningUnavailableException) return null
            val frame = error.stackTrace.firstOrNull { it.className.startsWith(APP_PACKAGE) } ?: return null
            val line = frame.lineNumber.takeIf { it > 0 }?.let { ":$it" }.orEmpty()
            return "${frame.className.substringAfterLast('.')}.${frame.methodName}$line"
        }

        /** The first of X's `errors` in [response], when it carries any. */
        private fun errorOf(response: XResponse): J? {
            if (!response.body.contains("\"errors\"")) return null
            return J.parse(response.body)["errors"][0].takeIf { it.exists }
        }

        /**
         * X's own [message] in one line of no more than [MESSAGE_CHARS], with
         * anything of the request's secret [headers] it might repeat taken out.
         */
        private fun plain(message: String, headers: Map<String, String>): String {
            val secrets = headers.filterKeys { it.lowercase() in SECRET_HEADERS }.values
                .flatMap { value -> value.split(';', ' ', '=').map(String::trim) + value.trim() }
                .filter { it.length >= SECRET_CHARS }
                .sortedByDescending { it.length }
            val scrubbed = secrets.fold(message) { text, secret -> text.replace(secret, "[removed]") }
            return scrubbed.replace(SPACES, " ").replace('"', '\'').trim().take(MESSAGE_CHARS)
        }

        /**
         * What a request asked for, in the little a report may say of it: a
         * search's query as its length and the first handle it names (a
         * feed's chunk names every followed account), and whether a later
         * page was asked. Never the query itself.
         */
        internal fun askedOf(url: HttpUrl): String? {
            val variables = url.queryParameter("variables")?.let(J::parse) ?: return null
            val query = variables["rawQuery"].string?.let { text ->
                "query ${text.length} chars" + FIRST_HANDLE.find(text)?.let { ", first from:${it.groupValues[1]}" }.orEmpty()
            }
            val page = "a later page".takeIf { variables["cursor"].exists }
            return listOfNotNull(query, page).joinToString(", ").ifEmpty { null }
        }

        private fun statusOf(error: XRequestException): String = when (error.code) {
            429 -> "rateLimited 429"
            401 -> "session 401"
            500, 502, 503, 504 -> "serviceUnavailable ${error.code}"
            403, 404 -> "unavailable ${error.code}"
            else -> unknown(error)
        }

        private fun unknown(error: Throwable) = "unknown ${error::class.simpleName}"

        private const val APP_PACKAGE = "com.aimdi.xtanative."

        /** X's own codes for a sign-in it no longer takes (XTA's read_failure_kind.dart). */
        private val SESSION_ERRORS = setOf(32, 89, 215)
    }
}
