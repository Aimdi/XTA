package com.aimdi.xtanative.store.crash

import com.aimdi.xtanative.store.Mutated
import com.aimdi.xtanative.store.settings.CrashReportPrefs
import com.aimdi.xtanative.store.settings.Settings
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.coroutines.runBlocking

/**
 * A crash report kept on the device is text a crash may have cut short and
 * a hand may have edited: every one with a line left out, doubled or
 * emptied, cut short after any line or character, or emptied whole is
 * listed, read as an issue or as none, and filed, without a crash.
 */
class CrashReportsMutantsTest {
    private val enabled = Settings().with(CrashReportPrefs.enabled, true).with(CrashReportPrefs.githubToken, "token")

    @Test
    fun everyDamagedReportIsListedAndFiledOrLeftOut() {
        val report = kept { _, reports -> reports.record(IllegalStateException("boom\nsecond line", RuntimeException("cause")), "main", "1.2.3")!!.readText() }
        val lines = report.lines()
        val mutants = buildList {
            add("emptied" to "")
            add("not a report" to "\u0000￿```")
            lines.indices.forEach { i ->
                add("without line $i" to (lines.take(i) + lines.drop(i + 1)).joinToString("\n"))
                add("line $i doubled" to (lines.take(i + 1) + lines.drop(i)).joinToString("\n"))
                add("line $i emptied" to (lines.take(i) + "" + lines.drop(i + 1)).joinToString("\n"))
                add("cut after line $i" to lines.take(i + 1).joinToString("\n"))
            }
            (0..report.length step maxOf(1, report.length / 60)).forEach { add("cut at $it" to report.take(it)) }
        }
        val crashes = mutants.mapNotNull { (label, text) -> Mutated.attempt(::read, text) { false }?.let { "$label -> $it" } }
        println("mutants: crash report ${mutants.size}")
        assertTrue(mutants.size > 100)
        if (crashes.isNotEmpty()) fail(crashes.take(25).joinToString("\n"))
    }

    /** [text] kept as an unsent report and as the last screen's crash, read as Settings lists them and filed as the next start files them. */
    private fun read(text: String) = kept { folder, reports ->
        File(folder, "crash-1000.txt").writeText(text)
        File(folder, "crash-1000.unsent").writeText("")
        File(folder, "last-crash.txt").writeText(text)
        reports.list().forEach { report -> CrashIssue.of(report.text)?.let { it.title; it.fingerprint } }
        reports.takeLastCrash()
        runBlocking { CrashReporter({ _, _, _ -> 201 }, { enabled }, reports, "1.2.3", clock = { 2_000 }).sendKept() }
    }

    private fun <T> kept(block: (File, CrashReports) -> T): T {
        val folder = Files.createTempDirectory("crashes").toFile()
        return try {
            block(folder, CrashReports(folder, clock = { 1_000 }))
        } finally {
            folder.deleteRecursively()
        }
    }
}
