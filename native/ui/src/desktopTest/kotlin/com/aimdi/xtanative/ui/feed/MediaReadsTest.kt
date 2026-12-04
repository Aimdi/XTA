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
}
