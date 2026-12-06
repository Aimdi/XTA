package com.aimdi.xtanative.core

import java.io.File
import kotlin.test.assertNotNull

/**
 * The documents XTA's repository publishes at its root for installed apps to
 * read (`endpoints.json`, `repairs.json`), as the checkout holds them, and
 * what a host or a proxy might answer in their place.
 */
object PublishedFiles {
    /** The text of [name] at the repository's root, found from wherever the tests run (native/core under Gradle, native/ by hand). */
    fun text(name: String): String {
        val found = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, name) }
            .firstOrNull { it.isFile && File(it.parentFile, "native").isDirectory }
        return assertNotNull(found, "$name beside native/").readText()
    }

    /** [text] as a broken host answers in its place: cut short, empty, a web page, JSON of another kind, nested past any reader's depth. */
    fun broken(text: String): List<Pair<String, String>> =
        (1..9).map { text.length * it / 10 }.distinct().map { "cut at $it of ${text.length}" to text.take(it) } + listOf(
            "empty" to "",
            "a web page" to "<!DOCTYPE html><html><body>Rate limited</body></html>",
            "null" to "null",
            "a list" to "[]",
            "a string" to "\"x\"",
            "a number" to "1",
            "nested 100000 deep" to "[".repeat(100_000) + "]".repeat(100_000),
            "an object nested 100000 deep" to "{\"a\":".repeat(100_000) + "1" + "}".repeat(100_000),
        )
}
