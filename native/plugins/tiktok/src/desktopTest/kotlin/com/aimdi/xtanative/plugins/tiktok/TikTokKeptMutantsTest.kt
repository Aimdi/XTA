package com.aimdi.xtanative.plugins.tiktok

import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.networks.tiktok.TikTokProfile
import com.aimdi.xtanative.networks.tiktok.TikTokSession
import com.aimdi.xtanative.store.StoreFile
import com.aimdi.xtanative.store.settings.Settings
import com.aimdi.xtanative.store.settings.TikTokPrefs
import java.nio.file.Files
import java.time.Instant
import kotlin.test.Test
import kotlinx.coroutines.runBlocking

/**
 * What the plugin keeps on the device as JSON (the accounts followed, the
 * guest session and the hearts) reshaped one field at a time
 * ([JsonMutants]): a file damaged, written by another version or restored
 * from a backup reads as what is left or as nothing kept, never a throw.
 * Every fixture is what the plugin's own writer keeps.
 */
class TikTokKeptMutantsTest {
    private val never: (Throwable) -> Boolean = { false }
    private val at = Instant.parse("2026-11-01T10:00:00Z")

    private val profile = TikTokProfile(
        id = "6812345", secUid = "MS4wLjABAAAA-sec", uniqueId = "Ada.Dances", nickname = "Ada", signature = "Dancing most days",
        avatarUrl = "https://p16.tiktokcdn.example/avatar.jpeg", verified = true, followerCount = 1200,
    )

    @Test
    fun theAccountsFollowedReshapedNeverCrash() {
        val file = StoreFile(Files.createTempDirectory("tiktok-follow-mutants").resolve("follows.json").toFile())
        val kept = runBlocking {
            TikTokFollows(file) { at }.apply { follow(profile) }
            TikTokFollows(file) { at.plusSeconds(60) }.apply { follow(TikTokProfile(id = "7", secUid = "", uniqueId = "bob", nickname = "")) }.export()
        }
        JsonMutants.assertReads(kept, never) { text ->
            runBlocking {
                file.write(text)
                TikTokFollows(file) { at }.apply { reload() }.apply { isFollowed("ADA.dances") }.unfollow("bob")
                TikTokFollows(file) { at }.import(text)
            }
        }
    }

    @Test
    fun theGuestSessionAndTheHeartsReshapedNeverCrash() {
        val session = TikTokSessionFile.encode(TikTokSession("ttwid=1%7Cabc; tt_csrf_token=def", "7412345678901234567"))
        JsonMutants.assertReads(session, never) { TikTokSessionFile.decode(it) }
        val hearts = TikTokMarks.withLikeToggled(TikTokMarks.withLikeToggled(Settings(), "7301"), "7302")
        JsonMutants.assertReads(hearts[TikTokPrefs.likedPosts], never) { text ->
            val kept = hearts.with(TikTokPrefs.likedPosts, text)
            TikTokMarks.withLikeToggled(TikTokMarks.withLikeToggled(kept, "7301"), "7303")
        }
    }
}
