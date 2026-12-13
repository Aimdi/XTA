package com.aimdi.xtanative.ui.media

import com.aimdi.xtanative.core.x.model.PhotoSize
import com.aimdi.xtanative.core.x.model.XMedia
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PhotoFitTest {
    @Test
    fun aCroppedPhotoNeedsItsLongestSideToCoverTheBoxBothWays() {
        // A 4:3 photo in a 360 square: 360 down, so 480 across.
        assertEquals(480, PhotoFit.neededLongest(360, 360, 4f / 3f, fill = true))
        // A 3:4 one: 360 across, so 480 down.
        assertEquals(480, PhotoFit.neededLongest(360, 360, 3f / 4f, fill = true))
        // A 4:1 panorama in that square needs four times the square's height across.
        assertEquals(1440, PhotoFit.neededLongest(360, 360, 4f, fill = true))
        // Fitted inside, the same panorama only needs the box's width.
        assertEquals(360, PhotoFit.neededLongest(360, 360, 4f, fill = false))
    }

    @Test
    fun anUnknownBoxOrShapeNeedsNothingKnown() {
        assertNull(PhotoFit.neededLongest(0, 360, 1f, fill = true))
        assertNull(PhotoFit.neededLongest(360, 360, null, fill = true))
        assertNull(PhotoFit.neededLongest(360, 360, 0f, fill = true))
        assertNull(PhotoFit.neededLongest(360, 360, Float.POSITIVE_INFINITY, fill = true))
    }

    @Test
    fun theSmallestCoveringSizeIsChosenNeverPastTheMost() {
        assertEquals(PhotoSize.SMALL, PhotoFit.sizeFor(480, PhotoSize.MEDIUM))
        assertEquals(PhotoSize.SMALL, PhotoFit.sizeFor(680, PhotoSize.MEDIUM))
        assertEquals(PhotoSize.MEDIUM, PhotoFit.sizeFor(681, PhotoSize.MEDIUM))
        assertEquals(PhotoSize.MEDIUM, PhotoFit.sizeFor(1500, PhotoSize.MEDIUM), "capped at the most")
        assertEquals(PhotoSize.LARGE, PhotoFit.sizeFor(1500, PhotoSize.ORIGINAL))
        assertEquals(PhotoSize.ORIGINAL, PhotoFit.sizeFor(3000, PhotoSize.ORIGINAL))
        assertEquals(PhotoSize.MEDIUM, PhotoFit.sizeFor(null, PhotoSize.MEDIUM), "unknown: the most, as before")
    }

    @Test
    fun aGridTileAsksForNoMoreThanItShows() {
        // Three columns across a 1080-pixel phone: 360-pixel tiles want X's small size, not its medium.
        assertEquals(PhotoSize.SMALL, PhotoFit.gridTile(1080, 3, 4f / 3f, 4f / 3f))
        assertEquals(PhotoSize.SMALL, PhotoFit.gridTile(1080, 3, 1f, 3f / 4f))
        // One across the same phone: medium, as every tile asked for before.
        assertEquals(PhotoSize.MEDIUM, PhotoFit.gridTile(1080, 1, 4f / 3f, 4f / 3f))
        // A wide desktop window never asks for more than medium.
        assertEquals(PhotoSize.MEDIUM, PhotoFit.gridTile(3840, 1, 16f / 9f, 16f / 9f))
        // A panorama cropped into a square tile needs more across than the tile is wide.
        assertEquals(PhotoSize.MEDIUM, PhotoFit.gridTile(1080, 3, 1f, 3f))
        // A photo of unknown shape: medium, as before.
        assertEquals(PhotoSize.MEDIUM, PhotoFit.gridTile(1080, 3, 16f / 9f, null))
    }

    @Test
    fun theViewerLooksForEachSmallerSizeLargestFirst() {
        assertEquals(listOf(PhotoSize.SMALL), PhotoFit.held(PhotoSize.MEDIUM))
        assertEquals(listOf(PhotoSize.LARGE, PhotoSize.MEDIUM, PhotoSize.SMALL), PhotoFit.held(PhotoSize.ORIGINAL))
        assertEquals(emptyList(), PhotoFit.held(PhotoSize.SMALL))
        assertEquals(emptyList(), PhotoFit.held(PhotoSize.THUMB), "never the cropped square")
    }

    @Test
    fun aFailedPictureTriesOneSmallerSizeAndAnExplicitRetryStartsAtTheRequestedSize() {
        val load = PhotoLoad("medium")
        load.onError("small")
        assertEquals("small", load.url)
        assertFalse(load.failed)
        load.onError("thumb")
        assertTrue(load.failed)
        assertEquals("small", load.url)
        load.retry()
        assertEquals("medium", load.url)
        assertFalse(load.failed)
        assertEquals(1, load.attempt)
    }

    @Test
    fun aPictureWithNoSmallerRenditionNeverAutomaticallyRepeatsTheRequest() {
        for (alternate in listOf(null, "", "same")) {
            val load = PhotoLoad("same")
            load.onError(alternate)
            assertTrue(load.failed)
            assertEquals(0, load.attempt)
            load.retry()
            assertEquals(1, load.attempt)
            assertFalse(load.failed)
        }
    }

    @Test
    fun theViewersHeldAddressesAreTheTilesOwn() {
        val photo = XMedia(XMedia.Kind.PHOTO, "https://pbs.twimg.com/media/Fabc.jpg", null, null)
        assertEquals(listOf("https://pbs.twimg.com/media/Fabc?format=jpg&name=small"), ViewerMedia(emptyList()).heldUrls(photo, PhotoSize.MEDIUM))
        assertEquals(emptyList(), ViewerMedia(emptyList(), asIs = true).heldUrls(photo, PhotoSize.MEDIUM), "a picture shown as it is has no sizes")
    }
}
