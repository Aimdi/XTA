package com.aimdi.xtanative.networks.bluesky

/**
 * One square of a profile's Media tab (bluesky_media_grid.dart): the post's
 * first picture or poster, covered when the post is labelled and the reader
 * hides sensitive media ([hidesSensitive]) or the label is a warning of the
 * post itself.
 */
data class BlueskyMediaTile(val post: BlueskyPost, val hidesSensitive: Boolean = true) {
    /** The first picture's or poster's address, at the thumbnail's size where that fills the square. */
    val imageUrl: String? get() = post.media.firstOrNull()?.tileUrl

    /** Labelled, so its picture stays covered here. */
    val covered: Boolean get() = post.covered(hidesSensitive)

    val isVideo: Boolean get() = post.media.firstOrNull()?.isVideo == true

    /** More than one picture or video. */
    val many: Boolean get() = post.media.size > 1

    /** The first picture's description, when it has one and is not covered. */
    val alt: String? get() = post.media.firstOrNull()?.alt?.trim()?.ifEmpty { null }?.takeUnless { covered }

    /** A tap opens the post itself, not the viewer: for a video, or for what is covered. */
    val opensPost: Boolean get() = covered || isVideo
}

object BlueskyMediaGrid {
    /** About 150 dp a tile, two to five across. */
    fun columns(widthDp: Float): Int = (widthDp / 150).toInt().coerceIn(2, 5)

    /** The posts with media, a tile each, in rows of [columns]; [hidesSensitive] as [BlueskyMediaTile] takes it. */
    fun rows(posts: List<BlueskyPost>, columns: Int, hidesSensitive: Boolean = true): List<List<BlueskyMediaTile>> =
        posts.filter { it.hasMedia }.map { BlueskyMediaTile(it, hidesSensitive) }.chunked(columns.coerceAtLeast(1))
}
