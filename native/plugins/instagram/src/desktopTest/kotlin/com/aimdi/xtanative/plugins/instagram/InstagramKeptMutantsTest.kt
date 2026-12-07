package com.aimdi.xtanative.plugins.instagram

import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.networks.instagram.InstagramGuardKept
import com.aimdi.xtanative.networks.instagram.InstagramReadGuard
import com.aimdi.xtanative.store.backup.InstagramSubscriptionRow
import com.aimdi.xtanative.store.settings.InstagramPrefs
import com.aimdi.xtanative.store.settings.Settings
import kotlin.test.Test

/**
 * What the plugin keeps on the device as JSON (the follows, the likes, the
 * read guard's rests and budget) reshaped one field at a time
 * ([JsonMutants]): a field removed, null or of another type reads as what is
 * left, never a throw. Instagram's own answers are
 * [com.aimdi.xtanative.networks.instagram.InstagramMutantsTest]'s.
 */
class InstagramKeptMutantsTest {
    private val never: (Throwable) -> Boolean = { false }
    private val now = 1_790_000_000_000L

    @Test
    fun theFollowsReshapedNeverCrash() {
        val rows = InstagramFollows.encode(
            listOf(
                InstagramSubscriptionRow("instagram", "25025320", "Instagram", "https://scontent.example/a.jpg", "Bio", "2026-11-01 10:00:00"),
                InstagramSubscriptionRow("nasa", "528817151", "NASA"),
            ),
        )
        JsonMutants.assertReads(rows, never) { text ->
            val kept = InstagramFollows.newestFirst(InstagramFollows.decode(text))
            InstagramFollows.follows(kept, "NASA")
        }
    }

    @Test
    fun theLikesReshapedNeverCrash() {
        JsonMutants.assertReads("""["3456789012345678901","123"]""", never) { text ->
            InstagramLikes.toggled(Settings().with(InstagramPrefs.likedPosts, text), "123")
        }
    }

    @Test
    fun theGuardsKeptStateReshapedNeverCrashes() {
        val kept = InstagramGuardKept(sent = listOf(now - 60_000, now - 1_000), rung = 2, restEnd = now + 5_000, sessionRestUntil = now + 10_000, guestRestUntil = now - 1)
        JsonMutants.assertReads(kept.encode(), never) { text ->
            val guard = InstagramReadGuard(InstagramGuardKept.decode(text), clock = { now })
            guard.depart(session = true)
            guard.depart(session = false)
            guard.limited(session = true, retryAfterMillis = null)
        }
    }
}
