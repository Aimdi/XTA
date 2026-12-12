package com.aimdi.xtanative.core.x

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XRequestBudget
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.core.x.http.withRequestBudget
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl

/**
 * Every request XTA Native sends X, as XTA's transport.dart sends them: over
 * the stored accounts in turn, healthy ones first, a guest's when there is no
 * account. A 429 sets the account aside on that endpoint until X says it
 * resets and asks one more; one X refused with a dated 429 is not asked
 * there again before that reset, and a feed's reads ([XFeedRead]) leave an
 * account's last [XAccountPolicy.FEED_RESERVE] requests there to what the reader asks for
 * by hand. A read no account answered because those that work are limited
 * says when the first of them is back. Accounts the reader
 * turned off for the feeds stand in once every other one is limited, except
 * for the feeds' own reads ([XFeedRead]). A refusal (401, 403, 404) is tried on one more
 * account, and is only held against the account that gave it once another
 * account was answered on the same endpoint. A refusal that is plainly the
 * account's own (a sign-in X no longer takes, or an account another one
 * already proved broken) does not use up that one more try: the read goes
 * on to the accounts that work. An account flagged for it gets
 * no request until its cooldown ends, then a single probe. X's own failure
 * (500) is asked of the same account once more after a short pause; any
 * other failure is surfaced at once: another account would get the same.
 * Every read, whatever it tries,
 * has [budgetMillis] in all, as XTA's RequestBudget gives it.
 */
internal class XTransport(
    private val http: XHttp,
    private val accounts: () -> List<XAccount>,
    private val signers: XSigners,
    private val endpoints: XEndpoints,
    private val clock: () -> Long,
    private val guest: XGuest?,
    private val health: XAccountHealthStore,
    private val disabled: () -> Set<String>,
    private val budgetMillis: Long = XRequestBudget.READ_MILLIS,
    private val pacer: XPacer = XPacer(),
    rateLimitStore: XRateLimitStore? = null,
) {
    val limits = XRateLimits(rateLimitStore, clock)
    private val load = XAccountLoad()
    private val probes = XProbes()

    /** Every X read paused at once, once X calls two accounts automated (code 226). */
    val pause = XReadPause()

    /** Each read, how it ended and how long it took, for Diagnostics. */
    val reads = XReadLog(clock = clock)

    /** Breaks ties when the reads move to another account. */
    private val turn = AtomicInteger()

    /**
     * The account interactive reads stay with while it has quota to spare: one
     * user action (profile, thread) reads as one account, as a browser would.
     * Bulk feed chunk reads ([XFeedRead]) spread across the healthy pool instead
     * so no single account gets hammered with back-to-back searches.
     */
    @Volatile
    private var current: String? = null

    /** X reads in flight at once, all accounts together. */
    private val gate = Semaphore(MAX_IN_FLIGHT)

    private enum class Kind { ANSWER, LIMITED, DAILY_LIMITED, LOCKED, AUTOMATION, REFUSED, OTHER }

    /** What an answer says of the account that asked: [code] is X's relevant error code, when it sent any. */
    private class Verdict(val kind: Kind, val code: Int?)

    /** A refusal held against [account] once another account is answered; [own] when it plainly is the account's ([isAccountsOwn]). */
    private class Refusal(val account: XAccount, val status: Int, val code: Int?, val own: Boolean)

    private sealed interface Outcome {
        class Answer(val body: J) : Outcome
        class Refused(val accounts: List<XAccount>) : Outcome
    }

    suspend fun graphql(endpoint: String, params: Map<String, String>): J = get(endpoints.url(endpoint, params), endpoint)

    suspend fun get(url: HttpUrl, what: String): J = reads.track(what) {
        withRequestBudget(budgetMillis, what) {
            pause.activeUntil(clock())?.let { throw XReadsPausedException(it) }
            val off = disabled()
            val pool = accounts()
            if (pool.isEmpty()) return@withRequestBudget asGuest(what, url)
            val feedRead = currentCoroutineContext()[XFeedRead.Key] != null
            // Every account tried refused with 404: surfaced at once, as XTA
            // does; a signer is derived again only when its lifetime ends.
            when (val outcome = rotate(pool, off, url, what, feedRead)) {
                is Outcome.Answer -> outcome.body
                is Outcome.Refused -> throw refusal(outcome.accounts, what)
            }
        }
    }

    /**
     * [url] read with [account] alone, as XTA's fetchAs reads a chosen
     * account's own home timeline: no other account stands in for it.
     */
    suspend fun getAs(account: XAccount, url: HttpUrl, what: String): J = reads.track(what) {
        withRequestBudget(budgetMillis, what) {
            pause.activeUntil(clock())?.let { throw XReadsPausedException(it) }
            readAs(account, url, what)
        }
    }

    private suspend fun readAs(account: XAccount, url: HttpUrl, what: String): J {
        val path = url.encodedPath
        val now = clock()
        val state = health.read(account.id)
        // A resting account is not asked, not even for its own timeline; past its cooldown, one probe is.
        if (state.resting(now)) throw restingError(listOf(account), now)
        // X dated this refusal itself: another request before then is only refused again.
        if (limits.isRefused(account.id, path, now)) throw XRateLimitedException(limits.resetAt(account.id, path, now))
        if (state.needsProbe(now) && !probes.claim(account.id, now)) throw XNoWorkingAccountException()
        val response = sendAgainOnServerError(account, url, path)
        val verdict = verdictOf(response)
        if (state.needsProbe(now) && verdict.kind == Kind.REFUSED) refusedAgain(account, response.code, verdict.code)
        return when (verdict.kind) {
            Kind.ANSWER -> answered(account, emptyList(), path, response)
            Kind.AUTOMATION -> {
                val code = verdict.code ?: XErrorCodes.AUTOMATION_SUSPECTED
                if (state.needsProbe(now)) {
                    probes.settled(account.id)
                    val updated = health.update(account.id) { it.afterAutomation(clock(), response.code, code) }
                    throw XAutomationSuspectedException(code, updated.pausedUntil)
                }
                throw automated(account, response.code, code)
            }
            Kind.LOCKED -> {
                lockedAccount(account, response.code, verdict.code ?: XErrorCodes.ACCOUNT_LOCKED)
                throw XNoWorkingAccountException()
            }
            Kind.DAILY_LIMITED -> {
                flagDailyLimited(account, path, response)
                throw XRateLimitedException(limits.resetAt(account.id, path, clock()))
            }
            Kind.LIMITED -> {
                flagLimited(account, path, response)
                throw XRateLimitedException(limits.resetAt(account.id, path, clock()))
            }
            Kind.REFUSED -> {
                val status = if (response.isSuccessful) 401 else response.code
                throw XRequestException(status, "X answered $what for @${account.screenName} with $status")
            }
            Kind.OTHER -> {
                throw XRequestException(response.code, "X answered $what for @${account.screenName} with ${response.code}")
            }
        }
    }

    /**
     * A POST of [body] with one healthy account, as XTA's one-shot requests
     * (translation) pick one; with no account, the same request without an
     * account's headers, signed without a session, as XTA sends it then. It
     * is signed as the POST it is, and carries the web app's origin, as a
     * request from x.com to api.x.com does.
     */
    suspend fun post(url: HttpUrl, body: String, contentType: String): XResponse = withRequestBudget(budgetMillis, url.encodedPath) {
        val path = url.encodedPath
        val now = clock()
        pause.activeUntil(now)?.let { throw XReadsPausedException(it) }
        val pool = accounts()
        val account = if (pool.isEmpty()) {
            null
        } else {
            val resting = pool.filter { health.read(it.id).resting(now) }
            if (resting.size == pool.size) throw restingError(resting, now)
            val usable = (pool - resting.toSet()).filterNot { health.read(it.id).needsProbe(now) }
            if (usable.isEmpty()) throw restingError(resting, now)
            val askable = usable.filterNot { limits.isRefused(it.id, path, now) }
            if (askable.isEmpty()) throw XRateLimitedException(earliestReset(usable, path))
            val off = disabled()
            XAccountSelector(
                askable,
                rateLimited = { limits.isLimited(it.id, path, now) },
                remaining = { limits.remaining(it.id, path, now) },
                inFlight = { load.of(it.id, path) },
                spare = { it.id in off },
                low = { limits.isLow(it.id, path, now) },
            ).pick(emptySet(), turn.getAndIncrement()) ?: throw XNoWorkingAccountException()
        }
        val signer = signers.forSession(account?.cookie)
        val headers = (BASE_HEADERS - "content-type") + POST_HEADERS + account?.headers.orEmpty() +
            ("x-client-transaction-id" to signer.transactionId("POST", path))
        val response = if (account != null) {
            load.begin(account.id, path)
            try {
                pacer.await(account.id)
                gate.withPermit {
                    limits.consume(account.id, path, clock())
                    http.post(url, headers, body, contentType)
                }
            } finally {
                load.end(account.id, path)
            }
        } else {
            gate.withPermit { http.post(url, headers, body, contentType) }
        }
        if (account != null) {
            val verdict = verdictOf(response)
            when (verdict.kind) {
                Kind.ANSWER -> limits.record(account.id, path, response::header, clock())
                Kind.AUTOMATION -> throw automated(account, response.code, verdict.code ?: XErrorCodes.AUTOMATION_SUSPECTED)
                Kind.LOCKED -> lockedAccount(account, response.code, verdict.code ?: XErrorCodes.ACCOUNT_LOCKED)
                Kind.DAILY_LIMITED -> flagDailyLimited(account, path, response)
                Kind.LIMITED -> flagLimited(account, path, response)
                else -> Unit
            }
        }
        response
    }

    private suspend fun rotate(pool: List<XAccount>, off: Set<String>, url: HttpUrl, what: String, feedRead: Boolean): Outcome {
        val path = url.encodedPath
        val now = clock()
        // A flagged, locked or paused account gets no request while that lasts.
        val resting = pool.filter { health.read(it.id).resting(now) }
        if (resting.size == pool.size) throw restingError(resting, now)
        // X dated these refusals itself: another request before then is only refused again. A feed keeps off an account's last requests.
        val askable = (pool - resting.toSet()).filter { heldUntil(it, path, now, feedRead) == null }
        if (askable.isEmpty()) throw XRateLimitedException(earliestReset(pool, path, feedRead))
        val (probing, regular) = askable.partition { health.read(it.id).needsProbe(now) }
        var probe = probing.firstOrNull { probes.claim(it.id, now) }
        val sticky = if (feedRead) null else current
        val selector = XAccountSelector(
            regular,
            rateLimited = { limits.isLimited(it.id, path, now) },
            remaining = { limits.remaining(it.id, path, now) },
            inFlight = { load.of(it.id, path) },
            spare = { it.id in off },
            low = { limits.isLow(it.id, path, now) },
            preferred = sticky,
        )
        // Interactive reads stay with the current account while it is roomy; feed reads spread across the pool.
        val keeps = !feedRead && selector.keeps(sticky)
        val first = turn.getAndIncrement()
        val tried = HashSet<String>()
        // Held rather than blamed: only another account's answer proves them broken.
        val refused = ArrayList<Refusal>()
        var last: Kind? = null
        var lastStatus = 0
        var probeKind: Kind? = null
        var probeStatus = 0
        // Separate caps: 401/403/404 refusals stop after 2 (e.g. rotated query id);
        // 429 / daily-limit / locked accounts, and those whose refusal is their own sign-in's,
        // rotate further so healthy accounts in a larger pool still serve.
        var refusals = 0
        var rateLimits = 0
        while (refusals < MAX_REFUSALS && rateLimits < MAX_RATE_LIMIT_TRIES) {
            val probed = probe
            probe = null
            val account = probed ?: selector.pick(tried, first) ?: break
            tried += account.id
            val response = sendAgainOnServerError(account, url, path)
            val verdict = verdictOf(response)
            if (verdict.kind == Kind.ANSWER) {
                if (!feedRead && !keeps && probed == null) current = account.id
                return Outcome.Answer(answered(account, refused, path, response))
            }
            if (probed != null) {
                // Probing a resting account never fails a user read or trips the global pause.
                when (verdict.kind) {
                    Kind.REFUSED -> refusedAgain(account, response.code, verdict.code)
                    Kind.LOCKED -> lockedAccount(account, response.code, verdict.code ?: XErrorCodes.ACCOUNT_LOCKED)
                    Kind.AUTOMATION -> {
                        probes.settled(account.id)
                        health.update(account.id) { it.afterAutomation(clock(), response.code, verdict.code ?: XErrorCodes.AUTOMATION_SUSPECTED) }
                    }
                    Kind.DAILY_LIMITED -> flagDailyLimited(account, path, response)
                    Kind.LIMITED -> flagLimited(account, path, response)
                    Kind.OTHER, Kind.ANSWER -> Unit
                }
                probeKind = verdict.kind
                probeStatus = response.code
                continue
            }
            if (account.id == current) current = null
            when (verdict.kind) {
                Kind.AUTOMATION -> throw automated(account, response.code, verdict.code ?: XErrorCodes.AUTOMATION_SUSPECTED)
                Kind.LOCKED -> {
                    lockedAccount(account, response.code, verdict.code ?: XErrorCodes.ACCOUNT_LOCKED)
                    rateLimits++
                }
                Kind.DAILY_LIMITED -> {
                    flagDailyLimited(account, path, response)
                    rateLimits++
                }
                Kind.LIMITED -> {
                    flagLimited(account, path, response)
                    rateLimits++
                }
                Kind.REFUSED -> {
                    val own = isAccountsOwn(account, response.code, verdict.code)
                    refused += Refusal(account, response.code, verdict.code, own)
                    if (own) rateLimits++ else refusals++
                }
                Kind.OTHER -> throw XRequestException(response.code, "X answered $what with ${response.code}")
                Kind.ANSWER -> Unit
            }
            last = verdict.kind
            lastStatus = response.code
        }
        return when {
            last == Kind.LIMITED || last == Kind.DAILY_LIMITED -> throw XRateLimitedException(earliestReset(pool, path, feedRead))
            last == Kind.LOCKED -> {
                if (pool.any { !health.read(it.id).resting(clock()) && limits.isLimited(it.id, path, clock()) }) {
                    throw XRateLimitedException(earliestReset(pool, path, feedRead))
                }
                throw XNoWorkingAccountException()
            }
            last == null -> when (probeKind) {
                Kind.LIMITED, Kind.DAILY_LIMITED -> throw XRateLimitedException(earliestReset(pool, path, feedRead))
                Kind.OTHER -> throw XRequestException(probeStatus, "X answered $what with $probeStatus")
                else -> throw waitingOut(pool, tried, refused, path, feedRead) ?: XNoWorkingAccountException()
            }
            else -> {
                waitingOut(pool, tried, refused, path, feedRead)?.let { throw it }
                val status = if (lastStatus in 200..299) 401 else lastStatus
                if (status == 404) Outcome.Refused(refused.map { it.account }) else throw XRequestException(status, "X refused $what ($status)")
            }
        }
    }

    /**
     * The rate limit a read no account answered is really waiting out: the
     * accounts that could serve it (not resting, not due a probe, not among
     * those [tried]) were all left alone because X limited them here, and
     * only signed-out or probed ones were asked. The reader is then told
     * when the first of them is back, not to add an account or that X
     * refused. Null when no account is waiting, or one of them could still
     * be asked. A [refused] account whose refusal is plainly its own is held
     * to it, so it is flagged and left alone after a few such reads: the
     * limited accounts worked a moment ago, so it is not the endpoint that
     * turned it away.
     */
    private fun waitingOut(pool: List<XAccount>, tried: Set<String>, refused: List<Refusal>, path: String, feedRead: Boolean): XRateLimitedException? {
        val now = clock()
        val waiting = pool.filter { it.id !in tried && health.read(it.id).let { state -> !state.resting(now) && !state.needsProbe(now) } }
        val resets = waiting.map { heldUntil(it, path, now, feedRead) }
        if (resets.isEmpty() || resets.any { it == null }) return null
        refused.filter { it.own }.forEach { r -> health.update(r.account.id) { it.afterRefusal(now, r.status, r.code) } }
        return XRateLimitedException(resets.filterNotNull().min())
    }

    /**
     * Until when [account] gets no request on [path]: the reset X dated its
     * 429 with, or, for a feed's read ([feedRead]), the end of a window X
     * reported down to its last [XAccountPolicy.FEED_RESERVE] requests. A feed sends a
     * search per chunk and page by itself; what the reader asks for by hand
     * (a search, a profile, a post) still finds a request there. Null while
     * the account may be asked.
     */
    private fun heldUntil(account: XAccount, path: String, now: Long, feedRead: Boolean): Long? =
        limits.refusedUntil(account.id, path, now)
            ?: if (feedRead) limits.resetAt(account.id, path, now) ?: limits.reservedUntil(account.id, path, now, XAccountPolicy.FEED_RESERVE) else null

    /**
     * Whether a refusal with [status] and X's [code] says more of [account]
     * than of what was asked: X no longer takes its sign-in (401, a csrf
     * mismatch), which a rotated query id or a stale signature never
     * answers with, or another account already proved a refusal of its own.
     * Two signed-out accounts asked first would otherwise fail a read the
     * accounts after them serve.
     */
    private fun isAccountsOwn(account: XAccount, status: Int, code: Int?): Boolean =
        status == 401 || code == XErrorCodes.CSRF_MISMATCH || code in XErrorCodes.SESSION_ERRORS || health.read(account.id).consecutiveNotFound > 0

    /**
     * [send], and once more with the same account after [SERVER_RETRY_MILLIS]
     * when X failed on its side with a status [XHttp] did not already try
     * again (500, 505 and up) or an empty HTTP 200 transient server error
     * (130 Over capacity, 131 Internal error / Dependency: Unspecified), if
     * the read has the time. Never another account: X's failure is no
     * account's, and spreading it would only spend more of them.
     */
    private suspend fun sendAgainOnServerError(account: XAccount, url: HttpUrl, path: String): XResponse {
        val first = send(account, url, path)
        if (!triedAgainHere(first.code) && !XErrorCodes.isTransientServerError(first)) return first
        val left = currentCoroutineContext()[XRequestBudget]?.remainingMillis
        if (left != null && left < 2 * SERVER_RETRY_MILLIS) return first
        delay(SERVER_RETRY_MILLIS)
        return send(account, url, path)
    }

    private suspend fun send(account: XAccount, url: HttpUrl, path: String): XResponse {
        val signer = signers.forSession(account.cookie)
        val headers = BASE_HEADERS + account.headers + ("x-client-transaction-id" to signer.transactionId("GET", path))
        load.begin(account.id, path)
        try {
            pacer.await(account.id)
            return gate.withPermit {
                limits.consume(account.id, path, clock())
                http.get(url, headers, followRedirects = true)
            }
        } finally {
            load.end(account.id, path)
        }
    }

    private fun answered(account: XAccount, refused: List<Refusal>, path: String, response: XResponse): J {
        limits.record(account.id, path, response::header, clock())
        probes.settled(account.id)
        if (!health.read(account.id).isClean) health.update(account.id) { XAccountHealth() }
        refused.forEach { r -> health.update(r.account.id) { it.afterRefusal(clock(), r.status, r.code) } }
        return J.parse(response.body)
    }

    /** A probed account refused once more: its cooldown starts again, its count stays. */
    private fun refusedAgain(account: XAccount, status: Int, code: Int?) {
        val now = clock()
        probes.settled(account.id)
        health.update(account.id) { state ->
            if (state.lockedAt != null && state.consecutiveNotFound < XAccountPolicy.NOT_FOUND_THRESHOLD) {
                state.afterLocked(now, status, code ?: XErrorCodes.ACCOUNT_LOCKED)
            } else {
                state.afterRefusal(now, status, code)
            }
        }
    }

    /** An account X locked (326): parked for a long cooldown without tripping the global pause. */
    private fun lockedAccount(account: XAccount, status: Int, code: Int) {
        probes.settled(account.id)
        health.update(account.id) { it.afterLocked(clock(), status, code) }
    }

    /**
     * What [response] says of the account that asked: X's root-level error codes
     * before the HTTP status, since X sends some with a 200.
     */
    private fun verdictOf(response: XResponse): Verdict {
        val codes = XErrorCodes.ofAccount(response)
        val kind = when {
            codes.any { it in XErrorCodes.AUTOMATION } -> Kind.AUTOMATION
            XErrorCodes.ACCOUNT_LOCKED in codes -> Kind.LOCKED
            XErrorCodes.DAILY_LIMIT in codes -> Kind.DAILY_LIMITED
            XErrorCodes.RATE_LIMITED in codes || response.code == 429 -> Kind.LIMITED
            codes.any { it in XErrorCodes.SESSION_ERRORS } || XErrorCodes.CSRF_MISMATCH in codes || response.code in REFUSALS -> Kind.REFUSED
            response.isSuccessful -> Kind.ANSWER
            else -> Kind.OTHER
        }
        val code = when (kind) {
            Kind.AUTOMATION -> codes.first { it in XErrorCodes.AUTOMATION }
            Kind.LOCKED -> XErrorCodes.ACCOUNT_LOCKED
            Kind.DAILY_LIMITED -> XErrorCodes.DAILY_LIMIT
            Kind.LIMITED -> XErrorCodes.RATE_LIMITED.takeIf { it in codes } ?: codes.firstOrNull()
            Kind.REFUSED -> codes.firstOrNull { it in XErrorCodes.SESSION_ERRORS } ?: XErrorCodes.CSRF_MISMATCH.takeIf { it in codes } ?: codes.firstOrNull()
            else -> codes.firstOrNull()
        }
        return Verdict(kind, code)
    }

    /** [account] rests an hour; a second account within the window pauses every read. */
    private fun automated(account: XAccount, status: Int, code: Int): XRateLimitedException {
        val now = clock()
        probes.settled(account.id)
        health.update(account.id) { it.afterAutomation(now, status, code) }
        return pause.report(account.id, now)?.let(::XReadsPausedException) ?: XAutomationSuspectedException(code, null)
    }

    /** Why nothing was sent: every account in [resting] is paused, locked or flagged; a pause ends first, so it is named. */
    private fun restingError(resting: List<XAccount>, now: Long): XReadException {
        val paused = resting.map { health.read(it.id) }.filter { it.paused(now) }.minByOrNull { it.pausedUntil!! }
            ?: return XNoWorkingAccountException()
        return XAutomationSuspectedException(paused.lastCode ?: 0, paused.pausedUntil)
    }

    /** No account proved the endpoint works: the accounts are only blamed when each was flagged before. */
    private fun refusal(refused: List<XAccount>, what: String): XReadException {
        val now = clock()
        return if (refused.isNotEmpty() && refused.all { health.read(it.id).flagged(now) }) XNoWorkingAccountException() else XEndpointRefusedException(what)
    }

    /** [account]'s 429 on [path]: until the reset X named, or X's usual fifteen minutes when it named none. */
    private fun flagLimited(account: XAccount, path: String, response: XResponse) {
        val dated = XRateLimits.resetSeconds(response.header("x-rate-limit-reset"))?.times(1000)
        limits.flag(account.id, path, dated ?: (clock() + XAccountPolicy.RATE_LIMIT_FALLBACK_MILLIS), refused = dated != null)
    }

    /** [account]'s daily read cap (344) on [path]: set aside strictly until reset or the daily fallback. */
    private fun flagDailyLimited(account: XAccount, path: String, response: XResponse) {
        val dated = XRateLimits.resetSeconds(response.header("x-rate-limit-reset"))?.times(1000)
        limits.flag(account.id, path, dated ?: (clock() + XAccountPolicy.DAILY_LIMIT_FALLBACK_MILLIS), refused = true)
    }

    /**
     * When the first non-resting account frees up here; null while one of
     * them is not limited at all. An account whose sign-in looks broken (a
     * refusal proven its own, or due a probe) has no reset to wait for and
     * does not blank the others' out, unless no other is left.
     */
    private fun earliestReset(pool: List<XAccount>, path: String, feedRead: Boolean = false): Long? {
        val now = clock()
        val active = pool.filterNot { health.read(it.id).resting(now) }
        val serving = active.filterNot { health.read(it.id).let { state -> state.needsProbe(now) || state.consecutiveNotFound > 0 } }.ifEmpty { active }
        if (serving.isEmpty()) return null
        val resets = serving.map { heldUntil(it, path, now, feedRead) ?: limits.resetAt(it.id, path, now) }
        return if (resets.any { it == null }) null else resets.filterNotNull().minOrNull()
    }

    /**
     * The read as a guest, with what XTA's fetchUnauthenticated sends and no
     * more: X's logged-out bearer, a guest token, and no signature. A refused
     * token is replaced once; the quota X reports decides whether the token is
     * kept for the next read. Any answer but X's content, a 429 too, means an
     * account has to be added.
     */
    private suspend fun asGuest(what: String, url: HttpUrl): J {
        val guest = guest ?: throw XNoAccountException()
        suspend fun send(fresh: Boolean) = http.get(url, GUEST_HEADERS + ("x-guest-token" to guest.token(fresh)), followRedirects = true)
        val first = send(fresh = false)
        val response = if (first.code == 401 || first.code == 403) send(fresh = true) else first
        guest.observe(response::header)
        if (!response.isSuccessful) throw XNoAccountException("X did not answer $what for a guest (${response.code})")
        return J.parse(response.body)
    }

    companion object {
        private val REFUSALS = setOf(401, 403, 404)

        /** The pause before a server error is asked of the same account once more. */
        const val SERVER_RETRY_MILLIS = 1_000L

        /** X's own failures this transport tries once more: not 501, which no retry changes, nor 502–504, which [XHttp] already did. */
        internal fun triedAgainHere(code: Int): Boolean = code >= 500 && code != 501 && code !in 502..504

        /** A refusal (401, 403, 404) is tried on one more account; then it is surfaced. */
        private const val MAX_REFUSALS = 2

        /** Rate-limited / locked accounts, and those refused for their own sign-in, are rotated past up to this many times so a larger pool can still serve without walking every account on an IP-wide block. */
        private const val MAX_RATE_LIMIT_TRIES = 4

        /** X reads in flight at once: a refresh's searches queue here rather than reach X in one burst. */
        const val MAX_IN_FLIGHT = 4

        private const val BEARER =
            "Bearer AAAAAAAAAAAAAAAAAAAAANRILgAAAAAAnNwIzUejRCOuH5E6I8xnZz4puTs%3D1Zv7ttfk8LF81IUq16cHjhLTvJu4FA33AGWWjCpTnA"

        /**
         * The one browser every X request says it is, the signer's x.com
         * pages included: a desktop Chrome, as the web app's sign-in is.
         */
        const val USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/157.0.0.0 Safari/537.36"

        /**
         * What every signed-in request carries before the account's own
         * headers, as x.com's web app sends its GraphQL reads (same-origin
         * fetches from x.com, which name no Origin).
         */
        val BASE_HEADERS = mapOf(
            "accept" to "*/*",
            "accept-language" to "en-US,en;q=0.9",
            "authorization" to BEARER,
            "cache-control" to "no-cache",
            "content-type" to "application/json",
            "pragma" to "no-cache",
            "priority" to "u=1, i",
            "referer" to "https://x.com/",
            "sec-fetch-dest" to "empty",
            "sec-fetch-mode" to "cors",
            "sec-fetch-site" to "same-origin",
            "user-agent" to USER_AGENT,
            "x-twitter-active-user" to "yes",
            "x-twitter-auth-type" to "OAuth2Session",
            "x-twitter-client-language" to "en",
        )

        /** A POST goes from x.com to api.x.com: another origin of the same site. */
        private val POST_HEADERS = mapOf("origin" to "https://x.com", "sec-fetch-site" to "same-site")

        /** What a guest read carries beside its token (XTA's fetchUnauthenticated). */
        private val GUEST_HEADERS = mapOf(
            "authorization" to XGuest.BEARER,
            "x-twitter-active-user" to "yes",
            "user-agent" to USER_AGENT,
        )
    }
}

/**
 * Marks a read the Following feed or a group sends: it keeps to the accounts
 * the reader left on for the feeds, as the setting promises, where any other
 * read lets the accounts turned off stand in.
 */
internal object XFeedRead : AbstractCoroutineContextElement(XFeedRead.Key) {
    object Key : CoroutineContext.Key<XFeedRead>
}

/** [block] as a feed's read ([XFeedRead]). */
internal suspend fun <T> asFeedRead(block: suspend () -> T): T = withContext(XFeedRead) { block() }
