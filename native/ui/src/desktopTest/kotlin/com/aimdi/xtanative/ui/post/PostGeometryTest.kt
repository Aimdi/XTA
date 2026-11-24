package com.aimdi.xtanative.ui.post

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** feed_ink_test.dart and thread_rail_test.dart: where a post in a timeline puts its pieces. */
class PostGeometryTest {
    @Test
    fun aPostTakesTwoColumnsTheAvatarAt16AndEverythingElseAt68() {
        assertEquals(16f, PostGeometry.AVATAR_START)
        assertEquals(40f, PostGeometry.AVATAR_SIZE)
        assertEquals(68f, PostGeometry.COLUMN_START)
        // The avatar sits in a 48 dp target, 4 dp down from the target's top.
        assertEquals(12f, PostGeometry.AVATAR_TARGET_START)
        assertEquals(8f, PostGeometry.AVATAR_TARGET_TOP)
        assertEquals(PostGeometry.AVATAR_TARGET_TOP + 4f, PostGeometry.AVATAR_TOP)
    }

    @Test
    fun translateAndTheMenuAre48DpTargetsOnTheAuthorLineTheLastAtTheScreensEdge() {
        assertEquals(48f, PostGeometry.TOUCH_TARGET)
        assertEquals(390f, PostGeometry.trailingRight(390f))
        // The author line leaves room for each target, counted from the screen's edge.
        assertEquals(48f - 16f, PostGeometry.authorLineEnd(1))
        assertEquals(96f - 16f, PostGeometry.authorLineEnd(2))
        assertEquals(PostGeometry.COLUMN_TOP, PostGeometry.AVATAR_TOP)
    }

    @Test
    fun aSelfThreadsRailRunsThroughTheAvatarsCentres() {
        assertEquals(PostGeometry.AVATAR_START + PostGeometry.AVATAR_SIZE / 2, PostGeometry.RAIL_CENTER)
        assertEquals(2f, PostGeometry.RAIL_WIDTH)
    }
}

/** feed_ink_test.dart's author line (tweet_header.dart's TweetAuthorLine). */
class AuthorLineLayoutTest {
    @Test
    fun aFediverseHandlesInstanceIsFoundAndNoOtherHandleHasOne() {
        assertEquals(5, AuthorLineLayout.instanceAt("alice@example.social"))
        assertEquals(null, AuthorLineLayout.instanceAt("alice.bsky.social"))
        assertEquals(null, AuthorLineLayout.instanceAt("@alice"), "a handle written with its own @ has no instance")
    }

    @Test
    fun theNameHandleAndTimeShareOneLineWhenTheyFit() {
        val widths = AuthorLineLayout.widths(line = 300f, name = 90f, badge = 0f, handle = 80f, time = 30f)
        assertFalse(widths.twoLines)
        assertEquals(90f, widths.name)
        assertEquals(80f, widths.handle)
        assertEquals(30f, widths.time)
    }

    @Test
    fun theHandleGivesWayFirstThenTheNameAndTheTimeIsKept() {
        // A name that cannot fit: the handle goes, the name is cut, the time stays whole.
        val long = AuthorLineLayout.widths(line = 236f, name = 400f, badge = 17f, handle = 90f, time = 30f)
        assertEquals(0f, long.handle)
        assertEquals(30f, long.time)
        assertEquals(236f - 30f - 17f, long.name)
        // A handle with less than 40 dp left is left out rather than cut to an ellipsis alone.
        val tight = AuthorLineLayout.widths(line = 200f, name = 140f, badge = 0f, handle = 90f, time = 30f)
        assertEquals(0f, tight.handle)
        val cut = AuthorLineLayout.widths(line = 220f, name = 140f, badge = 0f, handle = 90f, time = 30f)
        assertEquals(50f, cut.handle)
    }

    @Test
    fun aLongTimeIsCutOnlyPastWhatTheNameLeavesAndNeverBelowItsShare() {
        val widths = AuthorLineLayout.widths(line = 200f, name = 190f, badge = 0f, handle = 50f, time = 150f)
        assertEquals(200f * AuthorLineLayout.TIME_SHARE, widths.time)
        assertEquals(200f - widths.time, widths.name)
    }

    @Test
    fun withLargeTextTheHandleAndTimeTakeASecondLine() {
        assertFalse(AuthorLineLayout.twoLines(1.29f))
        assertTrue(AuthorLineLayout.twoLines(1.3f))
        val widths = AuthorLineLayout.widths(line = 300f, name = 120f, badge = 17f, handle = 120f, time = 40f, fontScale = 1.3f)
        assertTrue(widths.twoLines)
        assertEquals(120f, widths.name)
        assertEquals(120f, widths.handle)
        assertEquals(40f, widths.time)
    }

    @Test
    fun theFollowBadgeSitsOnTheAvatarsRimInsideItsTargetAsXtasDid() {
        val avatar = PostGeometry.AVATAR_SIZE
        val badge = PostGeometry.followBadgeSize(avatar)
        assertEquals(16.8f, badge, 0.001f)
        assertEquals(1.5f, PostGeometry.followBadgeRing(badge))
        assertEquals(2f, PostGeometry.followBadgeRing(PostGeometry.followBadgeSize(48f)))
        assertEquals(14f, PostGeometry.followBadgeSize(20f))
        assertEquals(20f, PostGeometry.followBadgeSize(64f))
        // Centred where the rim crosses the lower-right diagonal, in from the avatar's corner.
        val center = PostGeometry.followBadgeCenter(avatar)
        assertEquals(34.14f, center, 0.01f)
        // The disc overlaps the corner, yet stays inside the avatar's 48 dp target: nothing around the avatar clips it.
        val inset = PostGeometry.AVATAR_TARGET_INSET
        assertTrue(center + badge / 2 > avatar)
        assertTrue(center + badge / 2 <= avatar + inset)
    }

    @Test
    fun aHeaderTargetCentredOnItsGlyphStandsAboveTheGlyphsSlot() {
        // The glyph's centre, 3 dp down its slot, is the lifted target's centre.
        assertEquals(12f, PostGeometry.GLYPH_LIFT)
        assertEquals(PostGeometry.GLYPH_TOP + PostGeometry.GLYPH_SIZE / 2, PostGeometry.TOUCH_TARGET / 2 - PostGeometry.GLYPH_LIFT)
        // It reaches no higher than the post's own top padding.
        assertTrue(PostGeometry.GLYPH_LIFT <= PostGeometry.COLUMN_TOP)
    }

    @Test
    fun theFollowBadgeLeavesTheFaceToTheProfile() {
        val disc = PostGeometry.followBadgeSize(PostGeometry.AVATAR_SIZE)
        val center = PostGeometry.followBadgeCenter(PostGeometry.AVATAR_SIZE)
        // A pointer reaches the badge on its disc and a hair round it: the face's centre opens the profile.
        val pointer = PostGeometry.followBadgeDiscHit(disc, pointer = true)
        assertTrue(pointer < disc + 8f)
        assertTrue(center - pointer / 2 > PostGeometry.AVATAR_SIZE / 2)
        assertEquals(null, PostGeometry.followBadgeTouchTarget(pointer = true))
        // A touch has its 48 dp target, under the avatar, and the disc alone above it.
        assertEquals(disc, PostGeometry.followBadgeDiscHit(disc, pointer = false))
        assertEquals(PostGeometry.TOUCH_TARGET, PostGeometry.followBadgeTouchTarget(pointer = false))
    }

    @Test
    fun aTouchsBadgeTargetIsAWhole48DpRoundTheDiscAndOffTheText() {
        val avatar = PostGeometry.AVATAR_SIZE
        val target = PostGeometry.followBadgeTouchTarget(pointer = false)!!
        val left = PostGeometry.followBadgeTouchLeft(avatar, target)
        val top = PostGeometry.followBadgeTouchTop(avatar, target)
        val center = PostGeometry.followBadgeCenter(avatar)
        val radius = PostGeometry.followBadgeSize(avatar) / 2
        // The whole disc lies in it.
        assertTrue(left <= center - radius && center + radius <= left + target)
        assertTrue(top <= center - radius && center + radius <= top + target)
        // It reaches past the avatar's box, so that box must not bound it (it would squeeze it to 40 dp).
        assertTrue(left + target > avatar && top + target > avatar)
        assertTrue(target > avatar)
        // It ends where the text column starts: a tap on the text is never a follow.
        assertEquals(PostGeometry.COLUMN_START, PostGeometry.AVATAR_START + left + target)
        // The face's centre is under it, where the avatar above takes the tap; its top-left stays clear of it.
        assertTrue(left > 0f && top > 0f)
    }


    @Test
    fun theRailsTouchTargetIs48WideAboutTheAvatarsCentreOnEitherSide() {
        val width = 360f
        assertEquals(36f, PostGeometry.railX(width, rtl = false))
        assertEquals(324f, PostGeometry.railX(width, rtl = true))
        assertTrue(PostGeometry.onRail(12f, width, rtl = false))
        assertTrue(PostGeometry.onRail(60f, width, rtl = false))
        assertFalse(PostGeometry.onRail(11f, width, rtl = false))
        // The text column, from 68 dp, keeps its presses: they open the post.
        assertFalse(PostGeometry.onRail(PostGeometry.COLUMN_START, width, rtl = false))
        assertTrue(PostGeometry.onRail(width - 36f, width, rtl = true))
        assertFalse(PostGeometry.onRail(36f, width, rtl = true))
        // A collapsed branch's small picture sits inside the avatar's own width, centred on the rail.
        assertTrue(PostGeometry.COLLAPSED_AVATAR < PostGeometry.AVATAR_SIZE)
    }
}
