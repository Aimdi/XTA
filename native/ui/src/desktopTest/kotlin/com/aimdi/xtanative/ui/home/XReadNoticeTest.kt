package com.aimdi.xtanative.ui.home

import com.aimdi.xtanative.core.x.XAccount
import com.aimdi.xtanative.core.x.XAccountHealth
import com.aimdi.xtanative.core.x.XAccountHealthStore
import com.aimdi.xtanative.core.x.XAccountPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class XReadNoticeTest {
    private val now = 1_800_000_000_000L
    private val accounts = listOf(XAccount("a", "amy", emptyMap()), XAccount("b", "bo", emptyMap()), XAccount("c", null, emptyMap()))

    @Test
    fun itStandsOverThePagesThatReadX() {
        assertEquals(
            listOf(true, true, true, true, false, false),
            listOf(BarPage.Feed, BarPage.Subscriptions, BarPage.Trending, BarPage.Group("g"), BarPage.Saved, BarPage.Network("reddit")).map(XReadNotice::shownOver),
        )
    }

    @Test
    fun nothingToSayWhileEveryAccountReads() {
        assertNull(XReadNotice.of(accounts, { XAccountHealth(2) }, null, now))
        assertNull(XReadNotice.of(accounts, { XAccountHealth() }, now - 1, now), "a pause that ended says nothing")
    }

    @Test
    fun aPauseOfEveryReadComesFirst() {
        val notice = XReadNotice.of(accounts, { XAccountHealth(3, now) }, now + 60_000, now)
        assertEquals(XReadNotice.Paused(now + 60_000), notice)
        assertEquals(now + 60_000, XReadNotice.endsAt(notice))
    }

    @Test
    fun flaggedAccountsAndOnesAwaitingTheirProbeLookSignedOut() {
        val health = mapOf(
            "a" to XAccountHealth(3, now - 60_000),
            "b" to XAccountHealth(1),
            "c" to XAccountHealth(3, now - XAccountPolicy.NOT_FOUND_COOLDOWN_MILLIS - 1),
        )
        assertEquals(XReadNotice.SignedOut(listOf("@amy", "@?"), listOf("a", "c")), XReadNotice.of(accounts, { health.getValue(it) }, null, now))
        assertNull(XReadNotice.endsAt(XReadNotice.SignedOut(listOf("@amy"), listOf("a"))))
    }

    @Test
    fun anAccountPausedOnItsOwnIsShownInSettingsNotHere() {
        assertNull(XReadNotice.of(accounts, { XAccountHealth(pausedUntil = now + 1) }, null, now))
    }

    @Test
    fun aLockedAccountGetsALockedNoticeRatherThanSignedOut() {
        val health = mapOf(
            "a" to XAccountHealth(lockedAt = now - 60_000, lastCode = 326),
            "b" to XAccountHealth(),
            "c" to XAccountHealth(lockedAt = now - XAccountPolicy.LOCKED_COOLDOWN_MILLIS - 1, lastCode = 326),
        )
        assertEquals(XReadNotice.Locked(listOf("@amy", "@?"), listOf("a", "c")), XReadNotice.of(accounts, { health.getValue(it) }, null, now))
        assertNull(XReadNotice.endsAt(XReadNotice.Locked(listOf("@amy"), listOf("a"))))
    }

    @Test
    fun signedOutTakesPriorityOverLocked() {
        val health = mapOf(
            "a" to XAccountHealth(lockedAt = now - 60_000, lastCode = 326),
            "b" to XAccountHealth(3, now - 60_000),
            "c" to XAccountHealth(),
        )
        assertEquals(XReadNotice.SignedOut(listOf("@bo"), listOf("b")), XReadNotice.of(accounts, { health.getValue(it) }, null, now))
    }

    @Test
    fun dismissedSignedOutStaysHiddenAcrossProbesAndPartialRecoveryUntilANewFailure() {
        val store = XAccountHealthStore.inMemory()
        store.write("a", XAccountHealth(3, now - 60_000))
        store.write("c", XAccountHealth(3, now - 60_000))

        val initial = XReadNotice.of(accounts, store::read, null, now)
        assertEquals(XReadNotice.SignedOut(listOf("@amy", "@?"), listOf("a", "c")), initial)

        XReadNotice.dismiss(initial!!, store) {}
        assertNull(XReadNotice.of(accounts, store::read, null, now))

        // A later probe refusal on the same unbroken outage does not re-open the notice.
        store.write("a", store.read("a").afterRefusal(now + XAccountPolicy.NOT_FOUND_COOLDOWN_MILLIS, 404))
        assertNull(XReadNotice.of(accounts, store::read, null, now + XAccountPolicy.NOT_FOUND_COOLDOWN_MILLIS))

        // One dismissed account recovering does not re-open the notice for the remaining dismissed account.
        store.write("a", XAccountHealth())
        assertNull(XReadNotice.of(accounts, store::read, null, now))

        // A newly failing account surfaces on its own, without nagging again about @?.
        store.write("b", XAccountHealth(3, now))
        assertEquals(XReadNotice.SignedOut(listOf("@bo"), listOf("b")), XReadNotice.of(accounts, store::read, null, now))
    }

    @Test
    fun dismissedLockedStaysHiddenAcrossProbesAndClearsOnRecovery() {
        val store = XAccountHealthStore.inMemory()
        store.write("a", XAccountHealth(lockedAt = now - 60_000, lastCode = 326))

        val initial = XReadNotice.of(accounts, store::read, null, now)
        assertEquals(XReadNotice.Locked(listOf("@amy"), listOf("a")), initial)

        XReadNotice.dismiss(initial!!, store) {}
        assertNull(XReadNotice.of(accounts, store::read, null, now))

        // A later probe still returning 326 keeps the lock dismissed.
        store.write("a", store.read("a").afterLocked(now + XAccountPolicy.LOCKED_COOLDOWN_MILLIS, 403))
        assertNull(XReadNotice.of(accounts, store::read, null, now + XAccountPolicy.LOCKED_COOLDOWN_MILLIS))

        // After recovery, a fresh lock notifies once again.
        store.write("a", XAccountHealth())
        store.write("a", XAccountHealth(lockedAt = now + 10_000, lastCode = 326))
        assertEquals(XReadNotice.Locked(listOf("@amy"), listOf("a")), XReadNotice.of(accounts, store::read, null, now + 10_000))
    }

    @Test
    fun dismissedPauseStaysHiddenUntilANewerPause() {
        val store = XAccountHealthStore.inMemory()
        var dismissedUntil: Long? = null
        val first = XReadNotice.of(accounts, store::read, now + 60_000, now, dismissedUntil)
        assertEquals(XReadNotice.Paused(now + 60_000), first)

        XReadNotice.dismiss(first!!, store) { dismissedUntil = it }
        assertNull(XReadNotice.of(accounts, store::read, now + 60_000, now, dismissedUntil))

        val second = XReadNotice.of(accounts, store::read, now + 120_000, now, dismissedUntil)
        assertEquals(XReadNotice.Paused(now + 120_000), second)
    }
}
