package com.aimdi.xtanative.core.mutants

import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.test.assertTrue

/**
 * Hostile inputs run through a reader one case at a time, for the mutation
 * tests that hold the readers of :services and the plugins to "whatever a
 * server or the reader hands it, a read returns": each case runs on a
 * thread of its own and has [millis] to finish. A case survives when it
 * returns, or throws what [deliberate] accepts (the reader's own typed
 * failure, such as a `TranslationException` or a network's
 * `NetworkRequestException`). It fails when it throws anything else (a
 * NullPointerException, an IndexOutOfBounds from a cut, a
 * NumberFormatException, an IllegalArgument from a `require`, a
 * StackOverflowError) or is still running when its time is up, as a regular
 * expression that backtracks without end would be.
 *
 * [check] fails with every case that did not survive, each with the line of
 * the app's code it failed in.
 */
class Survival(private val name: String, private val millis: Long = 5_000, private val deliberate: (Throwable) -> Boolean = { false }) {
    private val failures = ArrayList<String>()

    /** How many cases were run. */
    var cases = 0
        private set

    /** Runs [read] as the case [label] names. */
    fun case(label: String, read: () -> Unit) {
        cases++
        val running = pool.submit(read)
        try {
            running.get(millis, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            running.cancel(true)
            failures += "${short(label)}: still running after $millis ms"
        } catch (e: ExecutionException) {
            val thrown = e.cause ?: e
            if (!deliberate(thrown)) failures += "${short(label)}: threw $thrown at ${origin(thrown)}"
        }
    }

    /** Fails with every case that threw or ran out of time. */
    fun check() {
        println("$name: $cases cases")
        assertTrue(failures.isEmpty(), "${failures.size} of $cases cases of $name failed:\n" + failures.take(25).joinToString("\n"))
    }

    private fun origin(thrown: Throwable): StackTraceElement? =
        thrown.stackTrace.firstOrNull { it.className.startsWith("com.aimdi.xtanative") && !it.className.contains("Test") && !it.className.contains("Survival") }
            ?: thrown.stackTrace.firstOrNull()

    companion object {
        /** Daemon threads, so a case still running when its time is up does not keep the tests from ending. */
        private val pool = Executors.newCachedThreadPool { task -> Thread(task, "survival").apply { isDaemon = true } }

        /** [text] cut for a failure's line: hostile inputs run to megabytes. */
        fun short(text: String, max: Int = 160): String =
            if (text.length <= max) text else text.take(max) + "… (${text.length} chars)"
    }
}
