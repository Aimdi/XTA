package com.aimdi.xtanative.store

import com.aimdi.xtanative.core.json.J
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** The check the readers' mutant tests stand on finds a crash, and only a crash. */
class MutatedTest {
    private val seed = """{"v": 1, "rows": [{"id": "a", "n": 2}]}"""

    @Test
    fun aReaderThatTrustsAFieldIsCaughtWithTheMutantThatBrokeIt() {
        val run = Mutated.run("seed", seed) { text -> J.parse(text)["rows"][0]["n"].int!! }
        assertTrue(run.crashes.isNotEmpty())
        assertTrue(run.crashes.all { it.error is NullPointerException })
        assertTrue(run.crashes.any { "[rows, 0, n] deleted" in it.toString() }, run.crashes.joinToString("\n"))
        assertFailsWith<AssertionError> { Mutated.assertNoCrashes(run) }
    }

    @Test
    fun theFailureAReaderTellsADamagedFileByIsNoCrash() {
        val run = Mutated.run("seed", seed, typed = { it is IOException }) { text -> if (J.parse(text)["v"].int != 1) throw IOException("not ours") }
        assertEquals(emptyList(), run.crashes.map { it.toString() })
        Mutated.assertNoCrashes(run)
    }
}
