package com.aimdi.xtanative.store

import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Runs [change] and cancels it while its write is on its way to the disk, as
 * a screen that closes while it saves cancels its change. [change] runs on
 * this thread, one step at a time; the step that comes back from the disk
 * once [landed] says the disk holds the write is run only after the change
 * is cancelled, so it can only come back to a cancelled caller. Returns once
 * [change] has ended, however it ended.
 */
fun cancelWhileWriting(landed: () -> Boolean, change: suspend () -> Unit) {
    val steps = Steps()
    val job = CoroutineScope(steps).launch { change() }
    val until = System.currentTimeMillis() + 10_000
    var cancelled = false
    while (!job.isCompleted) {
        check(System.currentTimeMillis() < until) { "The change never ended" }
        val step = steps.next() ?: continue
        if (!cancelled && landed()) {
            job.cancel()
            cancelled = true
        }
        step.run()
    }
    check(cancelled) { "The change ended before its write reached the disk" }
}

/** A dispatcher whose steps run only when the test takes them. */
private class Steps : CoroutineDispatcher() {
    private val queue = LinkedBlockingQueue<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) = queue.put(block)

    fun next(): Runnable? = queue.poll(10, TimeUnit.MILLISECONDS)
}
