package com.aimdi.xtanative.ui.post

/**
 * Where a post in a timeline puts its pieces, in dp (tweet_ink_layout.dart,
 * thread_rail.dart, docs/specs/feed-ink.md): the 40 dp avatar 16 dp in and
 * 12 dp down, in a column of its own; the author line, text, media and
 * footer in a second column from 68 dp; translate and ⋯ as 48 dp targets at
 * the end of the author line, the last one reaching the screen's edge; a
 * thread's rail through the avatars' centres.
 */
object PostGeometry {
    private const val COS_45 = 0.70710677f

    const val AVATAR_START = 16f
    const val AVATAR_TOP = 12f
    const val AVATAR_SIZE = 40f
    const val AVATAR_GAP = 12f
    const val COLUMN_START = AVATAR_START + AVATAR_SIZE + AVATAR_GAP
    const val COLUMN_TOP = 12f
    const val END_PADDING = 16f
    const val TEXT_GAP = 2f
    const val TOUCH_TARGET = 48f

    /** How far down its target a header glyph sits, so it is level with the author line. */
    const val GLYPH_TOP = 3f

    /** A header glyph's edge (translate, ⋯). */
    const val GLYPH_SIZE = 18f

    /** How far a header target centred on its glyph stands above the slot the glyph sits [GLYPH_TOP] down in. */
    const val GLYPH_LIFT = TOUCH_TARGET / 2 - GLYPH_TOP - GLYPH_SIZE / 2
    const val RAIL_WIDTH = 2f

    /** How far the avatar's 48 dp target reaches past the avatar on each side. */
    const val AVATAR_TARGET_INSET = (TOUCH_TARGET - AVATAR_SIZE) / 2

    /** Where the avatar's target starts and its top, so the avatar centred in it sits [AVATAR_START] in and [AVATAR_TOP] down. */
    const val AVATAR_TARGET_START = AVATAR_START - AVATAR_TARGET_INSET
    const val AVATAR_TARGET_TOP = AVATAR_TOP - AVATAR_TARGET_INSET

    /** The rail's centre, through the avatars'. */
    const val RAIL_CENTER = AVATAR_START + AVATAR_SIZE / 2

    /** The author's picture in a collapsed reply branch's row, centred on the rail. */
    const val COLLAPSED_AVATAR = 24f

    /** The rail's centre from the left of a post [width] wide: from its right where the text runs right to left ([rtl]). */
    fun railX(width: Float, rtl: Boolean): Float = if (rtl) width - RAIL_CENTER else RAIL_CENTER

    /** Whether [x], from the left of a post [width] wide, is on the rail's touch target: [TOUCH_TARGET] wide about its centre. */
    fun onRail(x: Float, width: Float, rtl: Boolean): Boolean = kotlin.math.abs(x - railX(width, rtl)) <= TOUCH_TARGET / 2

    /** Where the end of a header's last target is, from the column's end: past the post's own padding, at the screen's edge. */
    const val TRAILING_BLEED = END_PADDING

    /** What the author line leaves at its end for [buttons] header targets, from the column's end. */
    fun authorLineEnd(buttons: Int): Float = if (buttons == 0) 0f else buttons * TOUCH_TARGET - TRAILING_BLEED

    /** Where the right edge of the last header target is on a screen [width] wide. */
    fun trailingRight(width: Float): Float = width - END_PADDING + TRAILING_BLEED

    /** The follow badge's diameter on an avatar [avatar] wide, ring included (avatar_follow_badge.dart). */
    fun followBadgeSize(avatar: Float): Float = (avatar * 0.42f).coerceIn(14f, 20f)

    /** The page-coloured ring around a follow badge [badge] wide. */
    fun followBadgeRing(badge: Float): Float = if (badge >= 18f) 2f else 1.5f

    /** The badge's centre from the avatar's top-left, on both axes: on the rim, where it crosses the lower-right 45° diagonal. */
    fun followBadgeCenter(avatar: Float): Float = avatar / 2 * (1 + COS_45)

    /** How far past the badge's disc a pointer's click still reaches it: a hair, so the face beside it opens the profile. */
    const val FOLLOW_BADGE_POINTER_SLACK = 4f

    /**
     * The square the badge's disc [disc] wide answers in, above the avatar:
     * the disc and a hair round it for a pointer; the disc alone for a touch,
     * whose 48 dp target ([followBadgeTouchTarget]) lies under the avatar.
     */
    fun followBadgeDiscHit(disc: Float, pointer: Boolean): Float = if (pointer) disc + FOLLOW_BADGE_POINTER_SLACK else disc

    /**
     * The 48 dp target a touch reaches the badge in, under the avatar, so a
     * tap on the face opens the profile and one just past the rim follows;
     * none for a pointer, which aims at the disc.
     */
    fun followBadgeTouchTarget(pointer: Boolean): Float? = if (pointer) null else TOUCH_TARGET

    /** The top of a touch's badge target [target] wide, from the avatar's top: centred on the badge. */
    fun followBadgeTouchTop(avatar: Float, target: Float): Float = followBadgeCenter(avatar) - target / 2

    /** Its left: centred on the badge, but drawn back so it ends where the text column starts and takes no tap on the text. */
    fun followBadgeTouchLeft(avatar: Float, target: Float): Float = minOf(followBadgeCenter(avatar) - target / 2, avatar + AVATAR_GAP - target)
}
