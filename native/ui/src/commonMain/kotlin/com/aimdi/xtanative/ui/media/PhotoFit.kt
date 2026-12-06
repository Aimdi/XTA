package com.aimdi.xtanative.ui.media

import com.aimdi.xtanative.core.x.model.PhotoSize
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Which of X's sizes of a photo (pbs.twimg.com's `name=`) a box on screen
 * needs: the smallest that still gives it a pixel of photo per pixel of
 * screen, so a grid of tiles a few hundred pixels across does not download
 * photos twelve hundred across. And which sizes of a photo the viewer may
 * already hold in memory, to show while its own size loads.
 */
internal object PhotoFit {
    /** The longest side X fits a photo into at each size, smallest first; [PhotoSize.THUMB], a cropped 150 square, is none of them. */
    val LONGEST: Map<PhotoSize, Int> = linkedMapOf(PhotoSize.SMALL to 680, PhotoSize.MEDIUM to 1200, PhotoSize.LARGE to 2048)

    /**
     * The longest side a photo of [aspect] (its width over its height) must
     * have to cover a [width] by [height] pixel box, cropped to it ([fill])
     * or fitted inside it; null when the box or the photo's shape is unknown.
     */
    fun neededLongest(width: Int, height: Int, aspect: Float?, fill: Boolean): Int? {
        if (width <= 0 || height <= 0 || aspect == null || !(aspect > 0f) || aspect.isInfinite()) return null
        val across = width * max(1f, 1f / aspect)
        val down = height * max(1f, aspect)
        return ceil(if (fill) max(across, down) else min(across, down)).toInt()
    }

    /** The smallest size whose longest side is at least [needed], never larger than [most]; [most] when the need is unknown. */
    fun sizeFor(needed: Int?, most: PhotoSize): PhotoSize {
        needed ?: return most
        val covering = LONGEST.entries.firstOrNull { it.value >= needed }?.key ?: PhotoSize.ORIGINAL
        return minOf(covering, most)
    }

    /**
     * The size of a photo of [aspect] for a grid tile of [tileAspect] in
     * one of [columns] across [widthPx]: the window's width stands for the
     * grid's, so the tile is never thought smaller than it is. No larger than
     * [PhotoSize.MEDIUM], the size every tile asked for before.
     */
    fun gridTile(widthPx: Int, columns: Int, tileAspect: Float, aspect: Float?): PhotoSize {
        val width = widthPx / columns.coerceAtLeast(1)
        val height = if (tileAspect > 0f) (width / tileAspect).toInt() else 0
        return sizeFor(neededLongest(width, height, aspect, fill = true), PhotoSize.MEDIUM)
    }

    /**
     * The smaller sizes of a photo the viewer shows at [shown] that a feed
     * or a grid may have left in memory, largest first: what the viewer
     * shows until its own has loaded.
     */
    fun held(shown: PhotoSize): List<PhotoSize> = LONGEST.keys.filter { it < shown }.reversed()
}
