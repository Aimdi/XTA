package com.aimdi.xtanative.ui.settings

import com.aimdi.xtanative.core.x.FileAccountHealthStore
import com.aimdi.xtanative.core.x.XAccount
import com.aimdi.xtanative.core.x.XAccountHealth
import com.aimdi.xtanative.core.x.XAccountHealthStore
import com.aimdi.xtanative.core.x.XAccountPolicy
import com.aimdi.xtanative.core.x.XClient
import com.aimdi.xtanative.core.x.XEndpoints
import com.aimdi.xtanative.core.x.XObservedHealthStore
import com.aimdi.xtanative.core.x.XRateLimits
import com.aimdi.xtanative.core.x.XSigners
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.core.x.signing.TransactionSigner
import com.aimdi.xtanative.store.StoreDir
import com.aimdi.xtanative.store.downloads.MediaHttp
import com.aimdi.xtanative.store.downloads.MediaResponse
import com.aimdi.xtanative.store.settings.AccountPrefs
import com.aimdi.xtanative.store.settings.Settings
import com.aimdi.xtanative.store.settings.SettingsStore
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** XTA's ChromeAvatarStore (test/chrome_avatar_test.dart): the picture in the upper left, kept on the device. */
class ChromeAvatarTest {
    private val dir: File = Files.createTempDirectory("avatar").toFile()
    private val settings = SettingsStore(StoreDir(File(dir, "store")))
    private val file = File(dir, "chrome_avatar")
    private val avatar = ChromeAvatar(file, settings, MediaHttp { _, _ -> error("no network in this test") })

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun eachPictureIsANewRevisionAndClearingShowsTheMonogram(): Unit = runBlocking {
        avatar.set(byteArrayOf(1, 2, 3))
        assertEquals(1, settings.get(AccountPrefs.avatarRevision))
        assertContentEquals(byteArrayOf(1, 2, 3), avatar.pictureAt(1)?.readBytes())
        avatar.set(byteArrayOf(4))
        assertEquals(2, settings.get(AccountPrefs.avatarRevision))
        avatar.clear()
        assertEquals(0, settings.get(AccountPrefs.avatarRevision))
        assertFalse(file.exists())
        assertNull(avatar.pictureAt(0))
    }

    @Test
    fun nothingChangesForAnEmptyPicture(): Unit = runBlocking {
        avatar.set(ByteArray(0))
        assertEquals(0, settings.get(AccountPrefs.avatarRevision))
        assertFalse(file.exists())
    }

    @Test
    fun aRevisionWithoutItsFileShowsTheMonogram() {
        assertNull(avatar.pictureAt(3), "a backup brought the revision, not the picture")
        file.writeBytes(byteArrayOf(1))
        assertEquals(file, avatar.pictureAt(3))
        assertNull(avatar.pictureAt(0))
    }

    @Test
    fun aPictureIsReadUpToItsLimit() {
        assertContentEquals(byteArrayOf(7, 8), ChromeAvatar.pictureOf(ByteArrayInputStream(byteArrayOf(7, 8))))
        assertNull(ChromeAvatar.pictureOf(ByteArrayInputStream(ByteArray(0))))
        assertNull(ChromeAvatar.pictureOf(ByteArrayInputStream(ByteArray(ChromeAvatar.MAX_BYTES + 1))))
        assertTrue(ChromeAvatar.isPictureName("Me.JPG"))
        assertFalse(ChromeAvatar.isPictureName("notes.txt"))
        assertFalse(ChromeAvatar.isPictureName("png"))
    }

    private val profile = """{"data":{"user":{"result":{"__typename":"User","rest_id":"1","core":{"screen_name":"reader","name":"Reader"},""" +
        """"avatar":{"image_url":"https://pbs.twimg.com/profile_images/1/me_normal.jpg"}}}}}"""

    private fun client() = XClient(
        http = XHttp { _, _, _ -> XResponse(200, profile) },
        accounts = { listOf(XAccount("made-up-ct0", "reader", mapOf("Cookie" to "ct0=made-up-ct0"))) },
        signers = XSigners({ TransactionSigner(IntArray(48) { it }, "animation") }),
    )

    @Test
    fun theXProfilePhotoIsTakenInItsLargerSize(): Unit = runBlocking {
        val asked = ArrayList<String>()
        val photos = ChromeAvatar(file, settings, MediaHttp { url, _ -> MediaResponse(200, emptyMap(), 3, ByteArrayInputStream(byteArrayOf(9, 9, 9))).also { asked += url } })
        photos.fromProfile(client(), "reader")
        assertEquals(listOf("https://pbs.twimg.com/profile_images/1/me_400x400.jpg"), asked)
        assertContentEquals(byteArrayOf(9, 9, 9), photos.pictureAt(settings.get(AccountPrefs.avatarRevision))?.readBytes())
    }

    @Test
    fun aProfilePhotoThatCannotBeLoadedChangesNothing(): Unit = runBlocking {
        val missing = ChromeAvatar(file, settings, MediaHttp { _, _ -> MediaResponse(404, emptyMap(), null, ByteArrayInputStream(ByteArray(0))) })
        assertTrue(runCatching { missing.fromProfile(client(), "reader") }.isFailure)
        assertEquals(0, settings.get(AccountPrefs.avatarRevision))
        assertFalse(file.exists())
    }
}

/** XTA's trimImageDiskCache: pictures cached longer ago than the age go at launch, the cache's journal never. */
class ImageCacheAgeTest {
    private val dir: File = Files.createTempDirectory("image-cache").toFile()
    private val now = 1_784_548_800_000L
    private val day = 24 * 60 * 60 * 1000L

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    private fun written(name: String, daysAgo: Int) = File(dir, name).apply {
        writeText(name)
        setLastModified(now - daysAgo * day)
    }

    @Test
    fun picturesOlderThanThirtyDaysGo() {
        val old = written("aaaa.1", daysAgo = 31)
        val fresh = written("bbbb.1", daysAgo = 29)
        val journal = written("journal", daysAgo = 90)
        val backup = written("journal.bkp", daysAgo = 90)
        assertEquals(1, ImageCacheAge.trim(dir, now))
        assertFalse(old.exists())
        assertTrue(fresh.exists())
        assertTrue(journal.exists() && backup.exists())
        assertEquals(30, ImageCacheAge.MAX_AGE_DAYS)
    }

    @Test
    fun aFolderThatIsNotThereIsLeftAlone(): Unit = assertEquals(0, ImageCacheAge.trim(File(dir, "missing"), now))
}

/** XTA's diagnostics_model.dart: an account whose sign-in looks broken rests, and the report says until when. */
class DiagnosticsHealthTest {
    private val dir: File = Files.createTempDirectory("health").toFile()

    @AfterTest
    fun cleanUp() {
        dir.deleteRecursively()
    }

    @Test
    fun aFlaggedAccountRestsUntilItsCooldownEnds() {
        val now = Instant.parse("2026-11-03T10:00:00Z")
        val health = FileAccountHealthStore(File(dir, "account-health.json"))
        val flaggedAt = now.toEpochMilli() - 60_000
        health.write("made-up-ct0", XAccountHealth(XAccountPolicy.NOT_FOUND_THRESHOLD, flaggedAt))
        health.write("stale-ct0", XAccountHealth(XAccountPolicy.NOT_FOUND_THRESHOLD, now.toEpochMilli() - XAccountPolicy.NOT_FOUND_COOLDOWN_MILLIS - 1))
        val pausedUntil = now.toEpochMilli() + 600_000
        health.write("paused-ct0", XAccountHealth(lastStatus = 403, lastCode = 226, pausedUntil = pausedUntil))
        val lockedAt = now.toEpochMilli() - 60_000
        health.write("locked-ct0", XAccountHealth(lastStatus = 403, lastCode = 326, lockedAt = lockedAt))
        val report = DiagnosticsReport.of(
            appVersion = "1.0",
            accounts = listOf(
                XAccount("made-up-ct0", "reader", emptyMap()),
                XAccount("stale-ct0", "rested", emptyMap()),
                XAccount("paused-ct0", "paused", emptyMap()),
                XAccount("locked-ct0", "locked", emptyMap()),
            ),
            endpoints = XEndpoints(),
            limits = XRateLimits(),
            settings = Settings(),
            crashReports = 0,
            now = now,
            health = health,
            operations = listOf("2026-11-03T09:59:00Z UserTweets failed (unavailable 404) 120ms"),
        )
        val (broken, rested, paused, locked) = report.accounts
        assertEquals(Instant.ofEpochMilli(pausedUntil), paused.pausedUntil)
        assertFalse(paused.isHealthy)
        assertEquals(Instant.ofEpochMilli(lockedAt + XAccountPolicy.LOCKED_COOLDOWN_MILLIS), locked.lockedUntil)
        assertFalse(locked.isHealthy)
        assertEquals(Instant.ofEpochMilli(flaggedAt + XAccountPolicy.NOT_FOUND_COOLDOWN_MILLIS), broken.signInBrokenUntil)
        assertFalse(broken.isHealthy)
        assertNull(rested.signInBrokenUntil, "its rest is over")
        assertTrue(rested.isHealthy)
        val text = report.toPlainText()
        assertTrue("@reader: auth broken until ${broken.signInBrokenUntil}" in text, text)
        assertTrue("@paused: paused (automation) until ${paused.pausedUntil}; last refusal HTTP 403, X code 226" in text, text)
        assertTrue("@locked: locked until ${locked.lockedUntil}; last refusal HTTP 403, X code 326" in text, text)
        assertTrue(text.endsWith("recent reads (local timing, no request content):\n2026-11-03T09:59:00Z UserTweets failed (unavailable 404) 120ms"), text)
        assertFalse("made-up-ct0" in text)
    }

    @Test
    fun directHealthResetNotifiesClientObservers() {
        val observed = XObservedHealthStore(XAccountHealthStore.inMemory())
        val client = XClient(
            http = XHttp { _, _, _ -> XResponse(200, "{}") },
            accounts = { emptyList() },
            signers = XSigners({ TransactionSigner(IntArray(48) { it }, "animation") }),
            health = observed,
        )
        val before = client.accountHealthChanges.value
        observed.write("a", XAccountHealth(lockedAt = 1_000L, lastCode = 326))
        assertEquals(before + 1, client.accountHealthChanges.value)
        observed.write("a", XAccountHealth())
        assertEquals(before + 2, client.accountHealthChanges.value)
    }

    @Test
    fun accountHubSummarisesFiltersAndRetriesRestingAccounts() {
        val now = 1_800_000_000_000L
        val accounts = listOf(
            XAccount("id-1", "alice", emptyMap()),
            XAccount("id-2", "bob", emptyMap()),
            XAccount("id-3", "carol", emptyMap()),
            XAccount("id-4", "dave", emptyMap()),
        )
        val health = XAccountHealthStore.inMemory()
        health.write("id-2", XAccountHealth(3, now - 60_000, lastStatus = 401, lastCode = 32))
        health.write("id-3", XAccountHealth(lockedAt = now - 60_000, lastCode = 326))
        val limits = XRateLimits(clock = { now })
        limits.flag("id-1", "/SearchTimeline", now + 300_000, refused = true)
        limits.flag("id-1", "/HomeTimeline", now + 120_000, refused = true)

        val (summary, items) = AccountHub.inspect(accounts, disabledIds = listOf("id-4"), healthStore = health, limits = limits, now = now)
        assertEquals(AccountHealthSummary(total = 4, healthy = 2, attention = 2, rateLimited = 1, hidden = 1), summary)
        assertEquals(now + 120_000, items.first().nextLimitResetAt)
        assertTrue(items[1].looksSignedOut)
        assertFalse(items[2].looksSignedOut)

        assertEquals(listOf("bob", "carol"), AccountHub.filter(items, AccountFilter.ATTENTION, "").map { it.account.screenName })
        assertEquals(listOf("dave"), AccountHub.filter(items, AccountFilter.HIDDEN, "").map { it.account.screenName })
        assertEquals(listOf("alice", "bob", "carol"), AccountHub.filter(items, AccountFilter.IN_FEEDS, "").map { it.account.screenName })
        assertEquals(listOf("carol"), AccountHub.filter(items, AccountFilter.ALL, "@CAR").map { it.account.screenName })

        val retried = AccountHub.retryAll(items, health)
        assertEquals(2, retried)
        assertTrue(health.read("id-2").isClean)
        assertTrue(health.read("id-3").isClean)
    }

    @Test
    fun expiredPausesAndTransientNotFoundsDoNotNeedAttention() {
        val now = 1_800_000_000_000L
        val accounts = listOf(
            XAccount("expired-pause", "paused-done", emptyMap()),
            XAccount("one-404", "transient-1", emptyMap()),
            XAccount("two-404", "transient-2", emptyMap()),
            XAccount("active-pause", "still-paused", emptyMap()),
            XAccount("probe-lock", "needs-probe", emptyMap()),
        )
        val health = XAccountHealthStore.inMemory()
        health.write("expired-pause", XAccountHealth(lastStatus = 403, lastCode = 226, pausedUntil = now - 1))
        health.write("one-404", XAccountHealth(consecutiveNotFound = 1, lastStatus = 404))
        health.write("two-404", XAccountHealth(consecutiveNotFound = 2, lastStatus = 404))
        health.write("active-pause", XAccountHealth(lastStatus = 403, lastCode = 226, pausedUntil = now + 60_000))
        health.write("probe-lock", XAccountHealth(lockedAt = now - XAccountPolicy.LOCKED_COOLDOWN_MILLIS - 1, lastCode = 326))

        val (summary, items) = AccountHub.inspect(accounts, disabledIds = emptyList(), healthStore = health, limits = XRateLimits(clock = { now }), now = now)
        assertEquals(AccountHealthSummary(total = 5, healthy = 3, attention = 2, rateLimited = 0, hidden = 0), summary)
        assertFalse(items[0].needsAttention, "expired automation pause is usable again")
        assertFalse(items[1].needsAttention, "1 transient 404 refusal is below threshold")
        assertFalse(items[2].needsAttention, "2 transient 404 refusals are below threshold")
        assertTrue(items[3].needsAttention, "active automation pause needs attention")
        assertTrue(items[4].needsAttention, "expired lock still awaiting probe needs attention")
        assertEquals(listOf("still-paused", "needs-probe"), AccountHub.filter(items, AccountFilter.ATTENTION, "").map { it.account.screenName })

        assertEquals(2, AccountHub.retryAll(items, health))
        assertFalse(health.read("expired-pause").isClean, "usable account history left untouched")
        assertFalse(health.read("one-404").isClean, "transient count left untouched")
        assertTrue(health.read("active-pause").isClean)
        assertTrue(health.read("probe-lock").isClean)
    }

    @Test
    fun nextExpiryAtPicksEarliestFutureLimitOrCooldown() {
        val now = 1_800_000_000_000L
        val accounts = listOf(
            XAccount("a", "alice", emptyMap()),
            XAccount("b", "bob", emptyMap()),
            XAccount("c", "carol", emptyMap()),
            XAccount("d", "dave", emptyMap()),
        )
        val health = XAccountHealthStore.inMemory()
        val limits = XRateLimits(clock = { now })

        // Nothing active -> null
        val (_, cleanItems) = AccountHub.inspect(accounts, emptyList(), health, limits, now)
        assertNull(AccountHub.nextExpiryAt(cleanItems, now))

        // Expired pause and expired lock/flag -> null
        health.write("a", XAccountHealth(pausedUntil = now - 10))
        health.write("b", XAccountHealth(lockedAt = now - XAccountPolicy.LOCKED_COOLDOWN_MILLIS))
        health.write("c", XAccountHealth(XAccountPolicy.NOT_FOUND_THRESHOLD, notFoundAt = now - XAccountPolicy.NOT_FOUND_COOLDOWN_MILLIS))
        val (_, expiredItems) = AccountHub.inspect(accounts, emptyList(), health, limits, now)
        assertNull(AccountHub.nextExpiryAt(expiredItems, now))

        // Active cooldowns across all four sources -> earliest future timestamp wins
        val lockExpiry = now + 500_000
        val flagExpiry = now + 400_000
        val pauseExpiry = now + 300_000
        val limitExpiry = now + 120_000
        health.write("a", XAccountHealth(pausedUntil = pauseExpiry))
        health.write("b", XAccountHealth(lockedAt = lockExpiry - XAccountPolicy.LOCKED_COOLDOWN_MILLIS))
        health.write("c", XAccountHealth(XAccountPolicy.NOT_FOUND_THRESHOLD, notFoundAt = flagExpiry - XAccountPolicy.NOT_FOUND_COOLDOWN_MILLIS))
        limits.flag("d", "/HomeTimeline", limitExpiry, refused = true)

        val (_, activeItems) = AccountHub.inspect(accounts, emptyList(), health, limits, now)
        assertEquals(limitExpiry, AccountHub.nextExpiryAt(activeItems, now))

        // Once limit expires, pause becomes the next earliest
        val (_, afterLimit) = AccountHub.inspect(accounts, emptyList(), health, limits, limitExpiry)
        assertEquals(pauseExpiry, AccountHub.nextExpiryAt(afterLimit, limitExpiry))

        // Once pause expires, flag cooldown becomes the next earliest
        val (_, afterPause) = AccountHub.inspect(accounts, emptyList(), health, limits, pauseExpiry)
        assertEquals(flagExpiry, AccountHub.nextExpiryAt(afterPause, pauseExpiry))

        // Once flag expires, lock cooldown is last
        val (_, afterFlag) = AccountHub.inspect(accounts, emptyList(), health, limits, flagExpiry)
        assertEquals(lockExpiry, AccountHub.nextExpiryAt(afterFlag, flagExpiry))

        // Once lock expires, no more future expiries remain
        val (_, afterAll) = AccountHub.inspect(accounts, emptyList(), health, limits, lockExpiry)
        assertNull(AccountHub.nextExpiryAt(afterAll, lockExpiry))
    }
}
