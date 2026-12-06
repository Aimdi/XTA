package com.aimdi.xtanative.desktop

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import com.aimdi.xtanative.ui.StartSteps
import java.lang.management.ManagementFactory
import javax.swing.SwingUtilities

/**
 * Where a desktop start's time goes, for native/PERF.md, as the Android
 * app's StartMarks: with `--verbose`, each step is marked as it is reached
 * (the screens' own through [StartSteps]), and two lines go to the log, in
 * milliseconds after Java began: the steps up to the main window's first
 * frame, once it is drawn, then Home's first post and the end of the frame
 * that drew it. Without `--verbose` nothing is marked, and the window draws
 * as it always does.
 */
internal object StartMarks {
    private val marks = ArrayList<Pair<String, Long>>(32)

    @Volatile
    private var on = false

    // The three below are read and written on the toolkit's thread only.
    private var drawn = false
    private var framed = false
    private var postsWaiting = false

    /** Marks this start from now on, [main] (System.nanoTime as main began) its first step. */
    fun begin(main: Long) {
        synchronized(marks) { marks += "main" to main }
        on = true
        StartSteps.listener = ::step
    }

    /** [step] is reached now, on any thread; only its first time counts. */
    fun mark(step: String) {
        if (!on) return
        val now = System.nanoTime()
        synchronized(marks) { if (marks.none { it.first == step }) marks += step to now }
    }

    /** The main window's whole content, whose first draw is the first frame's; nothing while no start is timed. */
    fun watch(): Modifier = if (!on) Modifier else Modifier.drawWithContent {
        drawContent()
        if (!drawn) {
            drawn = true
            mark("drawn")
            // Once the frame is shown: the toolkit's thread draws it, and comes to this after.
            SwingUtilities.invokeLater(::firstFrame)
        }
    }

    private fun step(name: String) {
        mark(name)
        // A post is composed in the frame that draws it, on the toolkit's thread: that frame is over by the time this runs.
        if (name == FIRST_POST) SwingUtilities.invokeLater { if (framed) postsDrawn() else postsWaiting = true }
    }

    private fun firstFrame() {
        mark("first frame")
        framed = true
        val frame = taken().first { it.first == "first frame" }.second
        write("start", taken().filter { it.second <= frame })
        if (postsWaiting) postsDrawn()
    }

    private fun postsDrawn() {
        if (!on) return
        mark("posts drawn")
        on = false
        StartSteps.listener = null
        write("start posts", taken().filter { it.first == FIRST_POST || it.first == "posts drawn" })
    }

    private fun taken(): List<Pair<String, Long>> = synchronized(marks) { marks.sortedBy { it.second } }

    /** [from] in one line, on a thread of its own: reading when Java began loads its management classes. */
    private fun write(label: String, from: List<Pair<String, Long>>) {
        Thread({
            val sinceJava = System.currentTimeMillis() - ManagementFactory.getRuntimeMXBean().startTime
            val now = System.nanoTime()
            println("XTA Native: $label: " + from.joinToString(", ") { (step, at) -> "$step ${sinceJava - (now - at) / 1_000_000} ms" })
        }, "start-marks").apply { isDaemon = true }.start()
    }

    private const val FIRST_POST = "first post"
}
