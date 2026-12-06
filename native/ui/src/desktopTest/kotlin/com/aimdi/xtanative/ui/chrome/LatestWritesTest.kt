package com.aimdi.xtanative.ui.chrome

import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LatestWritesTest {
    /** A background that runs what it is handed only when the test says. */
    private class Held : Executor {
        val waiting = mutableListOf<Runnable>()
        override fun execute(command: Runnable) {
            waiting += command
        }

        fun runAll() = waiting.toList().also { waiting.clear() }.forEach(Runnable::run)
    }

    @Test
    fun aLaterWriteRunsOnTheBackground() {
        val held = Held()
        val written = mutableListOf<String>()
        val writes = LatestWrites<String>(held) { written += it }
        writes.later("a")
        assertEquals(emptyList(), written)
        held.runAll()
        assertEquals(listOf("a"), written)
    }

    @Test
    fun theQuitsWriteWinsOverOneStillWaiting() {
        val held = Held()
        val written = mutableListOf<String>()
        val writes = LatestWrites<String>(held) { written += it }
        writes.later("moved")
        writes.now("at quit")
        held.runAll()
        assertEquals(listOf("at quit"), written)
    }

    @Test
    fun onlyTheNewestOfTheWaitingWritesIsWritten() {
        val held = Held()
        val written = mutableListOf<String>()
        val writes = LatestWrites<String>(held) { written += it }
        writes.later("a")
        writes.later("b")
        writes.later("c")
        held.runAll()
        assertEquals(listOf("c"), written)
        writes.now("d")
        assertEquals(listOf("c", "d"), written)
    }

    @Test
    fun aFailingWriteDoesNotStopTheNext() {
        val held = Held()
        val written = mutableListOf<String>()
        val writes = LatestWrites<String>(held) { if (it == "bad") error("disk full") else written += it }
        writes.now("bad")
        writes.later("good")
        held.runAll()
        assertEquals(listOf("good"), written)
    }

    @Test
    fun theQuitWaitsForTheWriteUnderWayAndIsWrittenLast() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val written = Collections.synchronizedList(mutableListOf<String>())
        val writes = LatestWrites<String>({ thread { it.run() } }) { value ->
            if (value == "slow") {
                started.countDown()
                release.await(5, TimeUnit.SECONDS)
            }
            written += value
        }
        writes.later("slow")
        assertTrue(started.await(5, TimeUnit.SECONDS))
        val quit = thread { writes.now("at quit") }
        Thread.sleep(100)
        assertEquals(emptyList(), written.toList(), "the quit waits for the write under way")
        release.countDown()
        quit.join(5_000)
        assertEquals(listOf("slow", "at quit"), written.toList())
    }
}
