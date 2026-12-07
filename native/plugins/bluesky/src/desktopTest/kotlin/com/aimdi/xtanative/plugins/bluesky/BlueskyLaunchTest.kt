package com.aimdi.xtanative.plugins.bluesky

import com.aimdi.xtanative.core.x.http.XResponse
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

class BlueskyLaunchTest {
    @Test
    fun aFailureInWorkBeyondTheScreenEndsQuietlyAndTheNextStillRuns() = runBlocking {
        val uncaught = CopyOnWriteArrayList<Throwable>()
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, error -> uncaught += error }
        val app = BlueskyApp(FakeHost { XResponse(500, "fail") })
        try {
            val failed = CompletableDeferred<Unit>()
            app.launch {
                try {
                    error("disk full")
                } finally {
                    failed.complete(Unit)
                }
            }
            withTimeout(10_000) { failed.await() }
            val ran = CompletableDeferred<Unit>()
            app.launch { ran.complete(Unit) }
            withTimeout(10_000) { ran.await() }
            assertTrue(ran.isCompleted)
            assertEquals(emptyList(), uncaught.toList())
        } finally {
            app.close()
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
    }
}
