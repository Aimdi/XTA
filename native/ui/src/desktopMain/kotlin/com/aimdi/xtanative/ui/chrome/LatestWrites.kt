package com.aimdi.xtanative.ui.chrome

import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicLong

/**
 * The writes of a value whose newest alone matters (the window's size and
 * place), kept off the thread that asks for them: [later] hands one to
 * [background], [now] writes on the caller's thread once a write under way
 * is done (a quit's last one). Each write takes a turn as it is asked, and
 * none is written after a newer one, so what was asked last stays written
 * however the threads run; a later write still waiting when a newer one is
 * asked is dropped.
 */
class LatestWrites<T>(private val background: Executor, private val write: (T) -> Unit) {
    private val asked = AtomicLong()
    private val lock = Any()
    private var written = 0L

    /** Writes [value] on [background], unless a newer write is asked before it runs. */
    fun later(value: T) {
        val turn = asked.incrementAndGet()
        runCatching { background.execute { writeInTurn(turn, value, skipsWhenOvertaken = true) } }
    }

    /** Writes [value] here and now, after the write under way, if any. */
    fun now(value: T) {
        writeInTurn(asked.incrementAndGet(), value, skipsWhenOvertaken = false)
    }

    private fun writeInTurn(turn: Long, value: T, skipsWhenOvertaken: Boolean) {
        synchronized(lock) {
            val stale = turn <= written || (skipsWhenOvertaken && turn < asked.get())
            if (stale) return
            written = turn
            runCatching { write(value) }
        }
    }
}
