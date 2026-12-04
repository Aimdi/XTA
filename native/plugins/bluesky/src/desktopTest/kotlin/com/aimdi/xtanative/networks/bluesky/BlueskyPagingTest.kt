package com.aimdi.xtanative.networks.bluesky

import com.aimdi.xtanative.networks.Page
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking

class BlueskyPagingTest {
    @Test
    fun walkStopsOnMultiStepCursorCycle() = runBlocking {
        val seenCursors = mutableListOf<String?>()
        val pages = mapOf(
            null to Page(listOf("item0"), "A"),
            "A" to Page(listOf("item1"), "B"),
            "B" to Page(listOf("item2"), "A"),
        )
        val emitted = BlueskyPaging.walk(pauseMillis = 0) { cursor ->
            seenCursors += cursor
            pages.getValue(cursor)
        }.toList()

        assertEquals(listOf(null, "A", "B"), seenCursors, "A -> B -> A cycle must not re-read A")
        assertEquals(listOf(listOf("item0"), listOf("item1"), listOf("item2")), emitted)
    }

    @Test
    fun walkStopsOnImmediateRepeatAndBlankCursor() = runBlocking {
        val seen = mutableListOf<String?>()
        val emitted = BlueskyPaging.walk(pauseMillis = 0) { cursor ->
            seen += cursor
            when (cursor) {
                null -> Page(listOf("first"), "A")
                "A" -> Page(listOf("second"), "A")
                else -> error("unexpected cursor $cursor")
            }
        }.toList()

        assertEquals(listOf(null, "A"), seen)
        assertEquals(listOf(listOf("first"), listOf("second")), emitted)
    }
}
