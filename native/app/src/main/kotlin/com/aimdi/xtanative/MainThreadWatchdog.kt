package com.aimdi.xtanative

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.aimdi.xtanative.ui.settings.MainThreadStalls
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Writes down where the main thread is stuck whenever it stops running posted
 * work, as XTA's MainThreadWatchdog: a launch where reads finish and every
 * screen still waits is the signature of a blocked main thread, and only its
 * stack at that moment names the blocker. The record lives in the app's files
 * (diagnostics/main-thread-stalls.txt), where Settings › Diagnostics reads it
 * back once the thread answers again.
 */
class MainThreadWatchdog(context: Context, private val stallAfterMs: Long = 5_000L) : Runnable {
    private val handler = Handler(Looper.getMainLooper())
    private val file = File(context.filesDir, MainThreadStalls.FILE)
    private val stamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS", Locale.US)

    /** Starts watching from a fresh record: the report is about this launch. The last launch's record is deleted on the watchdog's thread, not the start's. */
    fun start() {
        Thread(this, "xta-native-main-watchdog").apply { isDaemon = true }.start()
    }

    override fun run() {
        file.delete()
        var stalledSince = 0L
        var reported = false
        while (!Thread.currentThread().isInterrupted) {
            val ran = AtomicBoolean(false)
            handler.post { ran.set(true) }
            try {
                Thread.sleep(TICK_MS)
            } catch (_: InterruptedException) {
                return
            }
            val now = SystemClock.uptimeMillis()
            if (ran.get()) {
                if (stalledSince != 0L) append("${stamp.format(Date())} main thread resumed after ${(now - stalledSince) / 1000} s")
                stalledSince = 0L
                reported = false
                continue
            }
            if (stalledSince == 0L) stalledSince = now - TICK_MS
            if (!reported && now - stalledSince >= stallAfterMs) {
                reported = true
                report((now - stalledSince) / 1000)
            }
        }
    }

    private fun report(seconds: Long) {
        val frames = Looper.getMainLooper().thread.stackTrace.take(MAX_FRAMES).joinToString("\n") { "  at $it" }
        Log.w(TAG, "main thread blocked for $seconds s\n$frames")
        append("${stamp.format(Date())} main thread blocked for $seconds s\n$frames")
    }

    private fun append(text: String) {
        try {
            file.parentFile?.mkdirs()
            if (file.length() > MAX_BYTES) file.delete()
            file.appendText(text + "\n")
        } catch (e: Exception) {
            Log.w(TAG, "could not record the main thread stall", e)
        }
    }

    private companion object {
        const val TAG = "XtaNativeWatchdog"
        const val TICK_MS = 1_000L
        const val MAX_FRAMES = 40
        const val MAX_BYTES = 64 * 1024L
    }
}
