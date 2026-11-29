package com.aimdi.xtanative.core.x.client

import com.aimdi.xtanative.core.x.XAccount
import com.aimdi.xtanative.core.x.XAccountHealth
import com.aimdi.xtanative.core.x.XAccountHealthStore
import com.aimdi.xtanative.core.x.XAccountPolicy
import com.aimdi.xtanative.core.feed.feedReads
import com.aimdi.xtanative.core.x.XClient
import com.aimdi.xtanative.core.x.XAutomationSuspectedException
import com.aimdi.xtanative.core.x.XEndpointRefusedException
import com.aimdi.xtanative.core.x.XNoWorkingAccountException
import com.aimdi.xtanative.core.x.XQuoteOrder
import com.aimdi.xtanative.core.x.XRateLimitedException
import com.aimdi.xtanative.core.x.XReadsPausedException
import com.aimdi.xtanative.core.x.XRequestException
import com.aimdi.xtanative.core.x.XSigners
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.core.x.signing.TransactionSigner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl

/**
 * XTA's account-rotating fetch, as test/x_request_recovery_test.dart pins it:
 * which account is asked next, and what is held against which account.
 */
class XTransportTest {
    private val profile = javaClass.getResource("/x/user_modern.json")!!.readText()
    private var now = 1_700_000_000_000L
    private val health = XAccountHealthStore.inMemory()

    private fun account(name: String) = XAccount("id-$name", name, mapOf("Cookie" to "auth_token=$name; ct0=$name", "x-test-account" to name))

    private class FakeX(val answer: (call: Int, account: String) -> XResponse) : XHttp {
        val asked = ArrayList<String>()
        override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean): XResponse {
            asked += headers.getValue("x-test-account")
            return answer(asked.size, asked.last())
        }
    }

    private fun client(x: XHttp, accounts: List<XAccount>, disabled: Set<String> = emptySet()) = XClient(
        http = x,
        accounts = { accounts },
        signers = XSigners({ TransactionSigner(IntArray(48) { it }, "animation") }, clock = { now }),
        clock = { now },
        health = health,
        disabledAccounts = { disabled },
    )

    private fun read(client: XClient) = runBlocking { client.profile("quax_tests") }

    private fun ok() = XResponse(200, profile)

    private val resetIn5Minutes get() = mapOf("x-rate-limit-reset" to listOf("${(now + 300_000) / 1000}"))

    @Test
    fun a429RotatesToAnotherAccountAndRemembersTheLimitedOne() {
        val x = FakeX { call, _ -> if (call == 1) XResponse(429, "", resetIn5Minutes) else ok() }
        val reader = client(x, listOf(account("a"), account("b")))
        read(reader)
        assertEquals(2, x.asked.toSet().size)
        assertTrue(reader.rateLimits.isLimited("id-${x.asked.first()}", "/i/api/graphql/AMIBMjtxEEATh4z8V9GtRg/UserByScreenName", now))
    }

    @Test
    fun a404IsBlamedOnAnAccountOnlyAfterAnotherAccountIsAnswered() {
        val x = FakeX { call, _ -> if (call == 1) XResponse(404, "") else ok() }
        read(client(x, listOf(account("a"), account("b"))))
        assertEquals(1, health.read("id-${x.asked.first()}").consecutiveNotFound, "the second account proves the first 404 was its own")
        assertEquals(0, health.read("id-${x.asked.last()}").consecutiveNotFound)
    }

    @Test
    fun a401FromASignedOutAccountMovesOnToAnother() {
        val x = FakeX { call, _ -> if (call == 1) XResponse(401, """{"errors":[{"message":"Could not authenticate you","code":32}]}""") else ok() }
        read(client(x, listOf(account("a"), account("b"))))
        assertEquals(2, x.asked.toSet().size)
        assertEquals(1, health.read("id-${x.asked.first()}").consecutiveNotFound)
    }

    @Test
    fun a403FromALockedAccountMovesOnToAnother() {
        val x = FakeX { call, _ -> if (call == 1) XResponse(403, "") else ok() }
        read(client(x, listOf(account("a"), account("b"))))
        assertEquals(2, x.asked.toSet().size)
        assertEquals(1, health.read("id-${x.asked.first()}").consecutiveNotFound)
        assertEquals(0, health.read("id-${x.asked.last()}").consecutiveNotFound)
    }

    @Test
    fun a401FromEveryAccountIsSurfacedWithoutBlamingAnyone() {
        val x = FakeX { _, _ -> XResponse(401, "") }
        val error = assertFailsWith<XRequestException> { read(client(x, listOf(account("a"), account("b")))) }
        assertEquals(401, error.code)
        assertTrue(listOf("id-a", "id-b").all { health.read(it).isClean })
    }

    @Test
    fun a403FromEveryAccountIsTriedOnOneMoreAccountOnly() {
        val x = FakeX { _, _ -> XResponse(403, "") }
        val error = assertFailsWith<XRequestException> { read(client(x, listOf(account("a"), account("b"), account("c")))) }
        assertEquals(403, error.code)
        assertEquals(2, x.asked.size, "a refusal is retried on one more account, as a 404 is")
        assertTrue(listOf("id-a", "id-b", "id-c").all { health.read(it).isClean })
    }

    @Test
    fun a404FromEveryAccountIsTheEndpointsRefusalNotTheAccounts() {
        val x = FakeX { _, _ -> XResponse(404, "") }
        val error = assertFailsWith<XEndpointRefusedException> { read(client(x, listOf(account("a"), account("b")))) }
        assertEquals(404, error.code)
        assertEquals(2, x.asked.size, "surfaced once each account was asked, as XTA's transport does")
        assertTrue(listOf("id-a", "id-b").all { health.read(it).isClean })
    }

    @Test
    fun a404FromAccountsEachFlaggedBeforeSaysTheirSignInsAreBroken() {
        listOf("id-a", "id-b").forEach { health.write(it, XAccountHealth(3, now - 60_000)) }
        val x = FakeX { _, _ -> XResponse(404, "") }
        assertFailsWith<XNoWorkingAccountException> { read(client(x, listOf(account("a"), account("b")))) }
    }

    @Test
    fun aRefusalProvenThreeTimesFlagsTheAccountWhichIsThenAskedLast() {
        // b turned off for the feeds, so every read asks a first.
        val reader = client(FakeX { _, account -> if (account == "a") XResponse(404, "") else ok() }, listOf(account("a"), account("b")), disabled = setOf("id-b"))
        repeat(3) { read(reader) }
        assertTrue(health.read("id-a").flagged(now))
        val x = FakeX { _, account -> if (account == "a") XResponse(404, "") else ok() }
        val later = client(x, listOf(account("a"), account("b")))
        repeat(4) { read(later) }
        assertEquals(listOf("b", "b", "b", "b"), x.asked, "a flagged account is no longer asked first")
    }

    private val cooldown = XAccountPolicy.NOT_FOUND_COOLDOWN_MILLIS

    @Test
    fun aFlaggedAccountGetsNoRequestAtAll() {
        health.write("id-a", XAccountHealth(3, now - 60_000))
        val x = FakeX { _, account -> if (account == "a") XResponse(404, "") else ok() }
        val reader = client(x, listOf(account("a"), account("b")))
        repeat(3) { read(reader) }
        val limited = FakeX { _, _ -> XResponse(429, "", resetIn5Minutes) }
        assertFailsWith<XRateLimitedException> { read(client(limited, listOf(account("a"), account("b")))) }
        assertEquals(listOf("b", "b", "b"), x.asked)
        assertEquals(listOf("b"), limited.asked, "not even once every other account is limited")
    }

    @Test
    fun withEveryAccountFlaggedNothingIsSent() {
        listOf("id-a", "id-b").forEach { health.write(it, XAccountHealth(3, now - 60_000)) }
        val x = FakeX { _, _ -> ok() }
        assertFailsWith<XNoWorkingAccountException> { read(client(x, listOf(account("a"), account("b")))) }
        assertTrue(x.asked.isEmpty())
    }

    @Test
    fun aFlaggedAccountsOwnHomeTimelineIsNotAskedEither() {
        health.write("id-b", XAccountHealth(3, now - 60_000))
        val x = FakeX { _, _ -> ok() }
        assertFailsWith<XNoWorkingAccountException> { runBlocking { client(x, listOf(account("a"), account("b"))).homeTimeline(account("b")) } }
        assertTrue(x.asked.isEmpty())
    }

    @Test
    fun aFlaggedAccountsRefusalsStopCountingAndItsLastStatusIsKept() {
        health.write("id-a", XAccountHealth(2))
        val x = FakeX { _, account -> if (account == "a") XResponse(401, "") else ok() }
        val reader = client(x, listOf(account("a"), account("b")), disabled = setOf("id-b"))
        read(reader)
        assertEquals(XAccountHealth(3, now, 401), health.read("id-a"))
        now += cooldown
        read(reader)
        assertEquals(3, health.read("id-a").consecutiveNotFound, "a refused probe flags it again without counting on")
    }

    @Test
    fun pastItsCooldownAFlaggedAccountGetsOneProbe() {
        health.write("id-a", XAccountHealth(3, now - cooldown))
        val x = FakeX { _, account -> if (account == "a") XResponse(401, "") else ok() }
        val reader = client(x, listOf(account("a"), account("b")))
        read(reader)
        assertEquals(listOf("a", "b"), x.asked, "the probe is refused; the read goes on and is answered")
        assertTrue(health.read("id-a").flagged(now), "resting again for a whole cooldown")
        repeat(3) { read(reader) }
        assertEquals(listOf("a", "b", "b", "b", "b"), x.asked)
    }

    @Test
    fun aProbeAnsweredBringsTheAccountBack() {
        health.write("id-a", XAccountHealth(3, now - cooldown, 401))
        val x = FakeX { _, _ -> ok() }
        read(client(x, listOf(account("a"), account("b"))))
        assertEquals(listOf("a"), x.asked)
        assertTrue(health.read("id-a").isClean)
    }

    @Test
    fun aRefusedProbeSpendsNoneOfTheReadsTries() {
        health.write("id-a", XAccountHealth(3, now - cooldown))
        val x = FakeX { _, account -> if (account == "a") XResponse(401, "") else XResponse(403, "") }
        assertFailsWith<XRequestException> { read(client(x, listOf(account("a"), account("b"), account("c")))) }
        assertEquals(3, x.asked.size, "the probe, then the two tries any read has")
    }

    private fun xError(code: Int) = """{"errors":[{"message":"made up","code":$code}]}"""

    @Test
    fun anAccountXCallsAutomatedRestsAnHourAndNoOtherAccountIsAsked() {
        val x = FakeX { call, _ -> if (call == 1) XResponse(403, xError(226)) else ok() }
        val reader = client(x, listOf(account("a"), account("b")))
        val error = assertFailsWith<XAutomationSuspectedException> { read(reader) }
        assertEquals(226, error.errorCode)
        assertEquals(1, x.asked.size, "a read X calls automated is not tried again elsewhere")
        val first = x.asked.single()
        assertEquals(now + 60 * 60_000, health.read("id-$first").pausedUntil)
        assertEquals(226, health.read("id-$first").lastCode)
        repeat(2) { read(reader) }
        assertTrue(first !in x.asked.drop(1), "the paused account gets no request")
        now += 60 * 60_000
        assertFalse(health.read("id-$first").paused(now), "back after its hour")
    }

    @Test
    fun aCodeInA200CountsToo() {
        val x = FakeX { _, account -> if (account == "a") XResponse(200, xError(326)) else ok() }
        val reader = client(x, listOf(account("a"), account("b")))
        repeat(3) { read(reader) }
        assertTrue(health.read("id-a").locked(now), "326 locks the account and rotates cleanly to b")
        assertFalse(health.read("id-a").paused(now))
        assertEquals(1, x.asked.count { it == "a" })
    }

    @Test
    fun aPartialErrorBesideDataIsAboutTheContentNotTheAccount() {
        // A timeline with data and GraphQL's partial errors (a quoted post's locked author): 326 there is no lock of ours.
        val partial = """{"data":{"user":{"result":{"rest_id":"1"}}},"errors":[{"message":"Authorization: locked","code":326}]}"""
        val x = FakeX { _, _ -> XResponse(200, partial) }
        val reader = client(x, listOf(account("a"), account("b")))
        repeat(3) { runCatching { read(reader) } }
        assertFalse(health.read("id-a").resting(now), "a")
        assertFalse(health.read("id-b").resting(now), "b")
        assertEquals(null, reader.readsPausedUntil.value, "no pause on every read")
    }

    @Test
    fun aCodeInA200WithEmptyDataStillCounts() {
        val x = FakeX { _, account -> if (account == "a") XResponse(200, """{"data":{},"errors":[{"message":"locked","code":326}]}""") else ok() }
        val reader = client(x, listOf(account("a"), account("b")))
        repeat(3) { read(reader) }
        assertTrue(health.read("id-a").locked(now))
        assertEquals(null, reader.readsPausedUntil.value)
    }

    @Test
    fun aGraphQlErrorWithAPathNeverBlamesTheAccount() {
        val targetLocked = """{"data":{},"errors":[{"message":"locked","code":326,"path":["user"]}]}"""
        val x = FakeX { _, _ -> XResponse(200, targetLocked) }
        val reader = client(x, listOf(account("a"), account("b")))
        repeat(3) { runCatching { read(reader) } }
        assertFalse(health.read("id-a").resting(now))
        assertFalse(health.read("id-b").resting(now))
        assertEquals(null, reader.readsPausedUntil.value)
    }

    @Test
    fun code344IsADailyRateLimitThatRotatesAndNeverPausesEveryRead() {
        val x = FakeX { _, account -> if (account == "c") ok() else XResponse(403, xError(344)) }
        val reader = client(x, listOf(account("a"), account("b"), account("c")))
        read(reader)
        assertEquals(null, reader.readsPausedUntil.value, "344 is a daily quota cap, never a global automation pause")
        val path = "/i/api/graphql/AMIBMjtxEEATh4z8V9GtRg/UserByScreenName"
        assertTrue(reader.rateLimits.isRefused("id-a", path, now))
        assertTrue(reader.rateLimits.isRefused("id-b", path, now))
        assertFalse(health.read("id-a").paused(now))
        assertFalse(health.read("id-b").paused(now))
    }

    @Test
    fun code326LocksTheAccountLongerRotatesAndNeverPausesEveryRead() {
        val x = FakeX { _, account -> if (account == "c") ok() else XResponse(403, xError(326)) }
        val reader = client(x, listOf(account("a"), account("b"), account("c")))
        read(reader)
        assertEquals(null, reader.readsPausedUntil.value, "locked accounts must not trigger a global blackout")
        assertTrue(health.read("id-a").locked(now))
        assertTrue(health.read("id-b").locked(now))
        now += 6 * 60 * 60_000L
        assertTrue(health.read("id-a").locked(now), "still resting after 6h")
        now += 6 * 60 * 60_000L
        assertFalse(health.read("id-a").locked(now), "ready for one probe after 12h")
        assertTrue(health.read("id-a").needsProbe(now))
    }

    @Test
    fun aProbeFailureNeverFailsTheReadOrTripsGlobalPause() {
        health.write("id-a", XAccountHealth(3, now - cooldown))
        val serverErr = FakeX { _, account -> if (account == "a") XResponse(500, "") else ok() }
        read(client(serverErr, listOf(account("a"), account("b"))))
        assertEquals(listOf("a", "a", "b"), serverErr.asked, "500 on probe retries once then falls through to healthy b")

        health.write("id-c", XAccountHealth(lockedAt = now - XAccountPolicy.LOCKED_COOLDOWN_MILLIS))
        val automatedProbe = FakeX { _, account -> if (account == "c") XResponse(403, xError(226)) else ok() }
        val reader = client(automatedProbe, listOf(account("c"), account("b")))
        read(reader)
        assertTrue(health.read("id-c").paused(now), "the probed account rests")
        assertEquals(null, reader.readsPausedUntil.value, "a probe never trips the global pause")
        assertEquals("b", automatedProbe.asked.last())
    }

    @Test
    fun twoAccountsCalledAutomatedWithinTenMinutesPauseEveryRead() {
        val x = FakeX { _, account -> if (account == "c") ok() else XResponse(403, xError(226)) }
        val reader = client(x, listOf(account("a"), account("b"), account("c")))
        health.write("id-c", XAccountHealth(pausedUntil = now + 20 * 60_000))
        assertFailsWith<XAutomationSuspectedException> { read(reader) }
        now += 5 * 60_000
        val paused = assertFailsWith<XReadsPausedException> { read(reader) }
        assertEquals(now + 30 * 60_000, paused.resetsAt)
        assertEquals(now + 30 * 60_000, reader.readsPausedUntil.value)
        val sent = x.asked.size
        assertFailsWith<XReadsPausedException> { read(reader) }
        assertFailsWith<XReadsPausedException> { runBlocking { reader.homeTimeline(account("c")) } }
        assertEquals(sent, x.asked.size, "nothing goes to X while every read is paused")
        now += 30 * 60_000
        read(reader)
        assertEquals("c", x.asked.last(), "after the pause only the account X did not call automated is asked")
    }

    @Test
    fun accountsCalledAutomatedFarApartDoNotPauseEveryRead() {
        val x = FakeX { _, account -> if (account == "c") ok() else XResponse(403, xError(226)) }
        val reader = client(x, listOf(account("a"), account("b"), account("c")))
        health.write("id-c", XAccountHealth(pausedUntil = now + 15 * 60_000))
        assertFailsWith<XAutomationSuspectedException> { read(reader) }
        now += 11 * 60_000
        assertFailsWith<XAutomationSuspectedException> { read(reader) }
        now += 5 * 60_000
        read(reader)
        assertEquals("c", x.asked.last())
    }

    @Test
    fun withEveryAccountPausedTheReadSaysWhenTheFirstPauseEnds() {
        health.write("id-a", XAccountHealth(pausedUntil = now + 120_000, lastCode = 226))
        health.write("id-b", XAccountHealth(pausedUntil = now + 60_000, lastCode = 326))
        val x = FakeX { _, _ -> ok() }
        val error = assertFailsWith<XAutomationSuspectedException> { read(client(x, listOf(account("a"), account("b")))) }
        assertEquals(now + 60_000, error.resetsAt)
        assertEquals(326, error.errorCode)
        assertTrue(x.asked.isEmpty())
    }

    @Test
    fun code88IsARateLimitWhateverTheStatus() {
        val x = FakeX { call, _ -> if (call == 1) XResponse(200, xError(88), resetIn5Minutes) else ok() }
        val reader = client(x, listOf(account("a"), account("b")))
        read(reader)
        assertEquals(2, x.asked.toSet().size)
        assertTrue(reader.rateLimits.isLimited("id-${x.asked.first()}", "/i/api/graphql/AMIBMjtxEEATh4z8V9GtRg/UserByScreenName", now))
    }

    @Test
    fun aCsrfMismatchIsARefusalKeptWithItsCode() {
        val x = FakeX { call, _ -> if (call == 1) XResponse(403, xError(353)) else ok() }
        read(client(x, listOf(account("a"), account("b"))))
        val blamed = health.read("id-${x.asked.first()}")
        assertEquals(1, blamed.consecutiveNotFound)
        assertEquals(403, blamed.lastStatus)
        assertEquals(353, blamed.lastCode)
    }

    private fun quota(remaining: Int, limit: Int = 150) = mapOf(
        "x-rate-limit-remaining" to listOf("$remaining"),
        "x-rate-limit-limit" to listOf("$limit"),
        "x-rate-limit-reset" to listOf("${(now + 900_000) / 1000}"),
    )

    @Test
    fun oneUserActionsReadsStayWithOneAccountWhileItHasQuota() {
        val x = FakeX { _, _ -> XResponse(200, profile, quota(100)) }
        val reader = client(x, listOf(account("a"), account("b"), account("c")))
        repeat(6) { read(reader) }
        assertEquals(1, x.asked.toSet().size, "no rotation on every read: ${x.asked}")
    }

    @Test
    fun theReadsMoveOnOnceAnAccountIsIntoItsLastFifthOfQuota() {
        val left = mutableMapOf("a" to 32, "b" to 100, "c" to 100)
        val x = FakeX { _, account -> XResponse(200, profile, quota(left.getValue(account).also { left[account] = it - 1 })) }
        val reader = client(x, listOf(account("a"), account("b"), account("c")))
        repeat(6) { read(reader) }
        val first = x.asked.first()
        val switched = x.asked.indexOfFirst { it != first }
        assertTrue(switched > 0, "${x.asked}")
        assertEquals(1, x.asked.drop(switched).toSet().size, "and stay with the next one: ${x.asked}")
        assertTrue(left.getValue(first) >= 150 * 0.2 - 1, "the first kept its headroom: ${left.getValue(first)}")
    }

    @Test
    fun aRefusingAccountLosesTheReads() {
        val x = FakeX { _, account -> if (account == "a") XResponse(403, "") else XResponse(200, profile, quota(100)) }
        val reader = client(x, listOf(account("a"), account("b")))
        repeat(4) { read(reader) }
        assertTrue(x.asked.count { it == "a" } <= 1, "${x.asked}")
    }

    @Test
    fun noMoreThanFourXReadsAreInFlightAtOnce() = runBlocking {
        var inFlight = 0
        var most = 0
        val x = XHttp { _, _, _ ->
            synchronized(this@XTransportTest) { inFlight++; most = maxOf(most, inFlight) }
            kotlinx.coroutines.delay(50)
            synchronized(this@XTransportTest) { inFlight-- }
            ok()
        }
        val reader = client(x, (1..8).map { account("$it") })
        kotlinx.coroutines.coroutineScope { repeat(12) { launch(kotlinx.coroutines.Dispatchers.Default) { reader.profile("quax_tests") } } }
        assertEquals(4, most)
    }

    @Test
    fun aSuccessClearsAnAccountsRefusals() {
        health.write("id-a", XAccountHealth(2))
        read(client(FakeX { _, _ -> ok() }, listOf(account("a"))))
        assertTrue(health.read("id-a").isClean)
    }

    @Test
    fun a400IsSurfacedWithoutAskingAnotherAccount() {
        val x = FakeX { _, _ -> XResponse(400, "") }
        assertEquals(400, assertFailsWith<XRequestException> { read(client(x, listOf(account("a"), account("b")))) }.code)
        assertEquals(1, x.asked.size)
    }

    @Test
    fun a429FromEveryAccountIsARateLimitWithTheFirstReset() {
        val x = FakeX { call, _ -> XResponse(429, "", mapOf("x-rate-limit-reset" to listOf("${(now + call * 60_000) / 1000}"))) }
        val error = assertFailsWith<XRateLimitedException> { read(client(x, listOf(account("a"), account("b")))) }
        assertEquals(now + 60_000, error.resetsAt, "the first account to free up")
    }

    @Test
    fun a429RotatesPastUpToFourAccountsBeforeGivingUp() {
        val x = FakeX { _, _ -> XResponse(429, "", resetIn5Minutes) }
        val reader = client(x, listOf(account("a"), account("b"), account("c"), account("d"), account("e"), account("f")))
        val error = assertFailsWith<XRateLimitedException> { read(reader) }
        assertEquals(4, x.asked.size, "rotates past up to 4 limited accounts without walking an entire large pool")
        assertEquals(null, error.resetsAt, "two accounts are still free here")

        // When a third account is healthy, the read succeeds instead of failing after two 429s.
        val recovers = FakeX { call, _ -> if (call <= 2) XResponse(429, "", resetIn5Minutes) else ok() }
        read(client(recovers, listOf(account("a"), account("b"), account("c"), account("d"))))
        assertEquals(3, recovers.asked.size)
    }

    @Test
    fun a429ThenARefusalStillReachesAHealthyAccountAndBlamesTheBrokenOne() {
        val x = FakeX { call, _ ->
            when (call) {
                1 -> XResponse(429, "", resetIn5Minutes)
                2 -> XResponse(403, "")
                else -> ok()
            }
        }
        read(client(x, listOf(account("a"), account("b"), account("c"))))
        assertEquals(3, x.asked.size)
        assertEquals(1, health.read("id-${x.asked[1]}").consecutiveNotFound, "the answering account proves the 403 account was broken")
    }

    @Test
    fun earliestResetIgnoresRestingAccounts() {
        health.write("id-a", XAccountHealth(3, now - 60_000))
        val x = FakeX { _, _ -> XResponse(429, "", resetIn5Minutes) }
        val error = assertFailsWith<XRateLimitedException> { read(client(x, listOf(account("a"), account("b")))) }
        assertEquals((now + 300_000) / 1000 * 1000, error.resetsAt, "resting account a does not blank out b's reset countdown")
    }

    @Test
    fun aSuccessLiftsAnOldRateLimitFlag() {
        val reader = client(FakeX { _, _ -> ok() }, listOf(account("a")))
        val path = "/i/api/graphql/AMIBMjtxEEATh4z8V9GtRg/UserByScreenName"
        reader.rateLimits.flag("id-a", path, now + 300_000)
        read(reader)
        assertFalse(reader.rateLimits.isLimited("id-a", path, now))
    }

    // Ported from QuaX commit 6dca796: X reports the quota left with every answer.
    @Test
    fun anAccountWhoseQuotaXReportsSpentIsSetAsideForTheNextRead() {
        val spent = mapOf("x-rate-limit-remaining" to listOf("0"), "x-rate-limit-reset" to listOf("${(now + 300_000) / 1000}"))
        val x = FakeX { _, _ -> XResponse(200, profile, spent) }
        val reader = client(x, listOf(account("a"), account("b")))
        read(reader)
        read(reader)
        assertEquals(2, x.asked.size, "a spent quota is no failure: no retry, no extra request")
        assertEquals(2, x.asked.toSet().size, "the second read goes to the account with quota left")
    }

    @Test
    fun aSpentQuotaOnEveryAccountStillSendsTheRead() {
        val spent = mapOf("x-rate-limit-remaining" to listOf("0"), "x-rate-limit-reset" to listOf("${(now + 300_000) / 1000}"))
        val x = FakeX { _, _ -> XResponse(200, profile, spent) }
        val reader = client(x, listOf(account("a")))
        read(reader)
        read(reader)
        assertEquals(2, x.asked.size, "flags only order accounts; X decides whether the quota is spent")
    }

    @Test
    fun accountsTurnedOffForFeedsAreAskedAfterTheOthers() {
        val x = FakeX { _, _ -> ok() }
        val reader = client(x, listOf(account("a"), account("b")), disabled = setOf("id-a"))
        repeat(3) { read(reader) }
        assertEquals(listOf("b", "b", "b"), x.asked)
        read(client(x, listOf(account("a")), disabled = setOf("id-a")))
        assertEquals("a", x.asked.last(), "with every account off, the reads still need someone")
    }

    @Test
    fun aChosenAccountsHomeTimelineIsReadWithThatAccountAlone() {
        val x = FakeX { _, _ -> XResponse(429, "", mapOf("x-rate-limit-reset" to listOf("invalid"))) }
        val reader = client(x, listOf(account("a"), account("b")))
        val error = assertFailsWith<XRateLimitedException> { runBlocking { reader.homeTimeline(account("b")) } }
        assertEquals(listOf("b"), x.asked, "no other account stands in")
        val path = "/i/api/graphql/-SBRQaLiRjWvTFD5SI403A/HomeTimeline"
        assertTrue(reader.rateLimits.isLimited("id-b", path, now), "a malformed reset still sets the account aside")
        assertEquals(now + 15 * 60_000, error.resetsAt, "for X's usual fifteen minutes")
    }

    private val noQuotes = """{"data":{"search_by_raw_query":{"search_timeline":{"timeline":{"instructions":[]}}}}}"""

    private val searchPath = "/i/api/graphql/BYppgupFFS2yqVmmRNjlsw/SearchTimeline"

    private fun quotes(client: XClient) = runBlocking { client.quotes("1", order = XQuoteOrder.LATEST) }

    @Test
    fun anAccountXRefusedWithADated429IsNotAskedAgainBeforeTheReset() {
        val x = FakeX { _, _ -> XResponse(429, "", resetIn5Minutes) }
        val reader = client(x, listOf(account("a")))
        assertFailsWith<XRateLimitedException> { quotes(reader) }
        val again = assertFailsWith<XRateLimitedException> { quotes(reader) }
        assertEquals(listOf("a"), x.asked, "the second read spends no request X would refuse")
        assertEquals((now + 300_000) / 1000 * 1000, again.resetsAt, "and still counts down to X's reset")
        now += 301_000
        assertFailsWith<XRateLimitedException> { quotes(reader) }
        assertEquals(listOf("a", "a"), x.asked, "asked again once the reset passed")
    }

    @Test
    fun a429WithoutAResetStillLetsTheAccountBeAskedLast() {
        val x = FakeX { call, _ -> if (call == 1) XResponse(429, "") else XResponse(200, noQuotes) }
        val reader = client(x, listOf(account("a")))
        assertFailsWith<XRateLimitedException> { quotes(reader) }
        quotes(reader)
        assertEquals(listOf("a", "a"), x.asked, "a guessed fifteen minutes only orders the account")
    }

    @Test
    fun aRateLimitOnTheSearchLeavesOtherReadsAlone() {
        val x = FakeX { _, _ -> XResponse(429, "", resetIn5Minutes) }
        val reader = client(x, listOf(account("a")))
        assertFailsWith<XRateLimitedException> { quotes(reader) }
        assertTrue(reader.rateLimits.isLimited("id-a", searchPath, now))
        assertFalse(reader.rateLimits.isLimited("id-a", "/i/api/graphql/AMIBMjtxEEATh4z8V9GtRg/UserByScreenName", now))
    }

    @Test
    fun accountsTurnedOffForFeedsStandInOnceTheOthersAreLimited() {
        val x = FakeX { _, account -> if (account == "a") XResponse(429, "", resetIn5Minutes) else XResponse(200, noQuotes) }
        val reader = client(x, listOf(account("a"), account("b")), disabled = setOf("id-b"))
        quotes(reader)
        assertEquals(listOf("a", "b"), x.asked, "the quotes are read with the spare account, not shown as throttled")
        quotes(reader)
        assertEquals(listOf("a", "b", "b"), x.asked, "and the limited account is left alone until X's reset")
    }

    @Test
    fun theFeedsPreferEnabledAccountsAndFallBackToSparesWhenLimited() {
        val x = FakeX { _, account -> if (account == "a") XResponse(429, "", resetIn5Minutes) else XResponse(200, noQuotes) }
        val reader = client(x, listOf(account("a"), account("b")), disabled = setOf("id-b"))
        runBlocking { reader.feedReads().search("from:a", null, includeReplies = true) }
        assertEquals(listOf("a", "b"), x.asked, "spare account stands in once every enabled account is rate-limited")
    }

    @Test
    fun feedReadsSpreadAcrossHealthyAccountsInsteadOfHammeringOne() {
        val x = FakeX { _, _ -> XResponse(200, noQuotes, quota(49, limit = 50)) }
        val reader = client(x, listOf(account("a"), account("b"), account("c"), account("d")))
        runBlocking {
            repeat(4) { reader.feedReads().search("from:user$it", null, includeReplies = true) }
        }
        assertEquals(4, x.asked.toSet().size, "bulk feed searches spread evenly across accounts: ${x.asked}")
    }
}
