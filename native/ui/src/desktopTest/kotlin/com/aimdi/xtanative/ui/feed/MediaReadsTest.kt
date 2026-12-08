package com.aimdi.xtanative.ui.feed

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MediaReadsTest {
    @Test
    fun aReadThatBroughtMediaCountsNothing() {
        val reads = MediaReads()
        reads.asked(tiles = 6)
        reads.idle(tiles = 9)
        assertEquals(0, reads.empty)
        assertFalse(reads.rests)
    }

    @Test
    fun readsWithoutMediaAddUpUntilTheGridRests() {
        val reads = MediaReads()
        repeat(MediaReads.RESTS_AFTER - 1) {
            reads.asked(tiles = 6)
            reads.idle(tiles = 6)
        }
        assertFalse(reads.rests, "it reads on by itself past a few pages of words")
        reads.asked(tiles = 6)
        reads.idle(tiles = 6)
        assertTrue(reads.rests)
    }

    @Test
    fun mediaStartsTheCountAgainAndSoDoesTheReader() {
        val reads = MediaReads()
        repeat(MediaReads.RESTS_AFTER) {
            reads.asked(tiles = 6)
            reads.idle(tiles = 6)
        }
        reads.goOn()
        assertFalse(reads.rests)
        reads.asked(tiles = 6)
        reads.idle(tiles = 6)
        reads.asked(tiles = 6)
        reads.idle(tiles = 8)
        assertEquals(0, reads.empty)
    }

    @Test
    fun nothingIsCountedWhileNoReadWasAskedFor() {
        val reads = MediaReads()
        reads.idle(tiles = 0)
        reads.idle(tiles = 0)
        assertEquals(0, reads.empty, "the grid's first look, and a look again, are not reads")
        reads.asked(tiles = 3)
        reads.idle(tiles = 3)
        reads.idle(tiles = 3)
        assertEquals(1, reads.empty, "one read ends once")
    }

    /** Reads the grid asks for by itself, each bringing one more tile, until it rests; how many it made. */
    private fun readsUntilRest(reads: MediaReads, from: Int = 0): Int {
        var tiles = from
        var made = 0
        while (reads.readsOn(nearEnd = true, canLoadMore = true)) {
            reads.asked(tiles)
            reads.idle(++tiles)
            made++
        }
        return made
    }

    @Test
    fun aGridThatNeverFillsIsNotReadPageAfterPageUnasked() {
        val reads = MediaReads()
        assertEquals(MediaReads.UNASKED_READS, readsUntilRest(reads), "a picture a page kept it reading for as long as its end was in sight")
        assertTrue(reads.rests)
        assertEquals(0, reads.empty, "it rests though every read brought media")
    }

    @Test
    fun theReaderScrollingOrAskingLetsTheGridReadOnAgain() {
        val reads = MediaReads()
        readsUntilRest(reads)
        reads.moved()
        assertFalse(reads.rests)
        assertEquals(MediaReads.UNASKED_READS, readsUntilRest(reads, from = 10))
        reads.goOn()
        reads.asked(tiles = 20, byReader = true)
        reads.idle(tiles = 21)
        assertEquals(0, reads.unasked, "the read the button asks for is the reader's own")
        assertEquals(MediaReads.UNASKED_READS, readsUntilRest(reads, from = 21))
    }

    @Test
    fun scrollingDoesNotReadOnPastPagesWithoutMedia() {
        val reads = MediaReads()
        repeat(MediaReads.RESTS_AFTER) {
            reads.asked(tiles = 6)
            reads.idle(tiles = 6)
        }
        reads.moved()
        assertTrue(reads.rests, "only the button reads on through a feed of words")
        assertFalse(reads.readsOn(nearEnd = true, canLoadMore = true))
    }

    @Test
    fun nothingIsReadAwayFromTheEndOrWithNothingMore() {
        val reads = MediaReads()
        assertFalse(reads.readsOn(nearEnd = false, canLoadMore = true))
        assertFalse(reads.readsOn(nearEnd = true, canLoadMore = false))
        assertTrue(reads.readsOn(nearEnd = true, canLoadMore = true))
    }
}
