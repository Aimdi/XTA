package com.aimdi.xtanative.store

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import java.io.File
import java.nio.file.Files
import kotlin.test.assertTrue
import kotlin.test.fail
import kotlinx.serialization.json.JsonElement

/**
 * A reader of a file the store does not wholly control (a backup, a file a
 * crash or another build left), run over every [JsonMutants] mutant of a
 * seed: what it may answer is a value, or one of the failures it is meant to
 * tell a damaged file by ([Run.typed]); anything else it throws (a null
 * pointer, a cast, an index, a number, a `require` or `!!`, a stack
 * overflow) is a crash, gathered with the mutant that caused it.
 */
object Mutated {
    /** How many mutants of one seed a reader that works on the disk is run over, unless `XTA_MUTANTS` says otherwise. */
    val ON_DISK: Int get() = JsonMutants.cap(200)

    /** How many a whole restore into every store is run over: each one writes and reads a store directory a few times over. */
    val RESTORES: Int get() = JsonMutants.cap(100)

    /** One mutant a reader crashed on. */
    class Crash(val seed: String, val mutant: String, val error: Throwable) {
        override fun toString() = "$seed $mutant -> ${error::class.qualifiedName}: ${error.message?.take(160)} at ${where(error)}"
    }

    /** What [read] did with each mutant of [seed] it was given: how many, and the crashes. */
    class Run(val seed: String, val mutants: Int, val crashes: List<Crash>)

    /**
     * [read] over the text of each of [seed]'s mutants (at most [cap]), and
     * over the seed itself first: [typed] says which failures are the
     * reader's own word for a damaged file.
     */
    fun run(name: String, seed: JsonElement, cap: Int = JsonMutants.cap(), typed: (Throwable) -> Boolean = { false }, read: (String) -> Unit): Run {
        val mutants = JsonMutants.of(seed, cap)
        val crashes = (listOf("as it is" to seed.toString()) + mutants.map { it.toString() to it.apply(seed).toString() })
            .mapNotNull { (label, text) -> attempt(read, text, typed)?.let { Crash(name, label, it) } }
        return Run(name, mutants.size, crashes)
    }

    /** [run] over [seed] given as text. */
    fun run(name: String, seed: String, cap: Int = JsonMutants.cap(), typed: (Throwable) -> Boolean = { false }, read: (String) -> Unit): Run =
        run(name, checkNotNull(J.parse(seed).raw) { "$name is no JSON" }, cap, typed, read)

    /** What [read] threw on [text] that is not [typed]; null when it returned or failed as it should. */
    fun attempt(read: (String) -> Unit, text: String, typed: (Throwable) -> Boolean): Throwable? = try {
        read(text)
        null
    } catch (error: Throwable) {
        error.takeUnless(typed)
    }

    /** Fails with the first crashes of [runs], each with its mutant, the exception and where it was thrown. */
    fun assertNoCrashes(vararg runs: Run) {
        runs.forEach { assertTrue(it.mutants > 0, "${it.seed} gave no mutants") }
        println("mutants: " + runs.joinToString { "${it.seed} ${it.mutants}" })
        val crashes = runs.flatMap { it.crashes }
        if (crashes.isNotEmpty()) fail("${crashes.size} mutants crashed the reader:\n" + crashes.take(25).joinToString("\n"))
    }

    /** Runs [block] in a store directory of its own, gone afterwards. */
    fun <T> inFreshDir(block: (StoreDir) -> T): T {
        val root = Files.createTempDirectory("mutant").toFile()
        return try {
            block(StoreDir(root))
        } finally {
            root.deleteRecursively()
        }
    }

    /** [text] written as [name] under [dir], as a crash, a newer build or a copy by hand would leave it. */
    fun place(dir: StoreDir, name: String, text: String): File = File(dir.root, name).apply {
        parentFile.mkdirs()
        writeText(text)
    }

    /** The first frame of the app's own code, where a crash happened. */
    private fun where(error: Throwable): String =
        error.stackTrace.firstOrNull { it.className.startsWith("com.aimdi.xtanative") && !it.className.contains("Test") && !it.className.contains("Mutated") }
            ?.let { "${it.className.substringAfterLast('.')}.${it.methodName}(${it.fileName}:${it.lineNumber})" }
            ?: error.stackTrace.firstOrNull()?.toString().orEmpty()
}
