package com.aimdi.xtanative.core.mutants

import com.aimdi.xtanative.core.json.J
import kotlin.random.Random
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * A JSON answer as the network that sent it might change it without notice,
 * for the tests that hold its readers to "a missing field is null or empty,
 * never a crash": every member deleted in turn, every value set to null or
 * swapped for one of each other kind (string, number, object, array, flag)
 * and for numbers a reader trips on, every list emptied or cut short, and
 * the same inside the JSON a string wraps (X's unified cards).
 *
 * [of] keeps every change of a small answer; of a large one, the changes
 * nearest the root first (where a reader decides what the answer is) up to
 * half of its cap, then a seeded sample of the rest: the same mutants on
 * every run, and a check that stays in seconds. `XTA_MUTANTS=all` (or a
 * number) in the environment widens the cap for a run by hand.
 * [assertReads] runs a reader over them, and over the answer swapped whole.
 *
 * Every module's tests compile this one file (core/src/sharedTest, which
 * :core, :networks, :store, :services, :plugin-host and every plugin's
 * desktopTest add as a source folder; tool/jvmcheck.sh does the same).
 */
object JsonMutants {
    /** A change at [path] (keys and indices from the root), described by [label]; [apply] makes it in a document. */
    class Mutant(val path: List<Any>, val label: String, val apply: (JsonElement) -> JsonElement) {
        override fun toString() = "$path $label"
    }

    /** How many mutants of one answer a check keeps: [usual], unless `XTA_MUTANTS` says otherwise. */
    fun cap(usual: Int = 1_500): Int = when (val wanted = System.getenv("XTA_MUTANTS")) {
        "all" -> Int.MAX_VALUE
        else -> wanted?.toIntOrNull() ?: usual
    }

    /** At most [cap] of [all]'s mutants of [root], chosen as the object's KDoc says; [seed] picks the sample. */
    fun of(root: JsonElement, cap: Int = cap(), seed: Long = 1): List<Mutant> {
        val every = all(root).toList()
        if (every.size <= cap) return every
        val byDepth = every.indices.sortedBy { every[it].path.size }
        val nearest = byDepth.take(cap / 2)
        val sampled = byDepth.drop(cap / 2).shuffled(Random(seed)).take(cap - nearest.size)
        return (nearest + sampled).sorted().map(every::get)
    }

    /** Every mutant of [root], in document order; the root itself is never replaced ([whole] does that). */
    fun all(root: JsonElement): Sequence<Mutant> = nodes(root).flatMap { (path, node) ->
        changesOf(node).map { (label, change) -> Mutant(path, label) { rewrite(it, path, change) } }
    }

    /** [root] itself swapped for each other kind, and as a list emptied or cut short: an answer reshaped as a whole. */
    fun whole(root: JsonElement): List<Mutant> = replacementsOf(root).map { (label, change) -> Mutant(emptyList(), label, change) }.toList()

    /**
     * [read] run on every mutant of [json], an answer as the network sent it
     * ([whole]'s and [of]'s): it may answer anything, or fail as [typed]
     * allows (the reader's deliberate failure, such as a network's
     * `NetworkRequestException`), never otherwise. [json] itself must read
     * without failing, or no mutant would reach the reader. Fails naming
     * each mutant that crashed it, and where; answers how many mutants were
     * read.
     */
    fun assertReads(json: String, typed: (Throwable) -> Boolean, read: (String) -> Unit): Int {
        assertNull(runCatching { read(json) }.exceptionOrNull(), "the answer as sent reads, so its mutants reach the reader")
        val root = Json.parseToJsonElement(json)
        val mutants = whole(root) + of(root)
        val crashes = mutants.mapNotNull { mutant ->
            runCatching { read(mutant.apply(root).toString()) }.exceptionOrNull()?.takeUnless(typed)?.let { "$mutant: $it at ${origin(it)}" }
        }
        assertTrue(crashes.isEmpty(), "${crashes.size} of ${mutants.size} mutants crashed the reader:\n" + crashes.take(20).joinToString("\n"))
        return mutants.size
    }

    /** Every node under [root] with its path, the root left out. */
    fun nodes(root: JsonElement, path: List<Any> = emptyList()): Sequence<Pair<List<Any>, JsonElement>> = sequence {
        val children: List<Pair<Any, JsonElement>> = when (root) {
            is JsonObject -> root.entries.map { it.key to it.value }
            is JsonArray -> root.mapIndexed { index, child -> index to child }
            else -> emptyList()
        }
        for ((step, child) in children) {
            yield(path + step to child)
            yieldAll(nodes(child, path + step))
        }
    }

    /** [root] with the node at [path] replaced by [change]'s answer, or removed when it answers null. */
    fun rewrite(root: JsonElement, path: List<Any>, change: (JsonElement) -> JsonElement?): JsonElement {
        val step = path.first()
        val rest = path.drop(1)
        fun next(child: JsonElement) = if (rest.isEmpty()) change(child) else rewrite(child, rest, change)
        return when (root) {
            is JsonObject -> next(root.getValue(step as String)).let { JsonObject(if (it == null) root - step else root + (step to it)) }
            is JsonArray -> {
                val list = root.toMutableList()
                val changed = next(list[step as Int])
                if (changed == null) list.removeAt(step) else list[step] = changed
                JsonArray(list)
            }
            else -> error("no step $step into $root")
        }
    }

    private val aString = "a string" to JsonPrimitive("x")
    private val aNumber = "-1" to JsonPrimitive(-1)
    private val anObject = "an object" to JsonObject(emptyMap())
    private val anArray = "an array" to JsonArray(emptyList())
    private val aFlag = "a flag" to JsonPrimitive(true)
    private val aNull = "null" to JsonNull

    /** Numbers as strings, which [J] reads as the numbers they hold, as X sends ids and counts. */
    private val numbersAsStrings = listOf(
        "-1 as a string" to JsonPrimitive("-1"),
        "a number past Int as a string" to JsonPrimitive("2147483648"),
        "NaN as a string" to JsonPrimitive("NaN"),
    )

    /**
     * What [node] is swapped for: each of the other kinds, and for a value
     * the ones a reader trips on: an empty string, a negative number, one
     * past `Int`, a fraction, a number that is none, and a flag or a number
     * sent as a string.
     */
    private fun swapsOf(node: JsonElement): List<Pair<String, JsonElement>> = when {
        node is JsonObject -> listOf(aString, aNumber, anArray, aFlag, aNull)
        node is JsonArray -> listOf(aString, aNumber, anObject, aFlag, aNull)
        node is JsonNull -> listOf(aString, aNumber, anObject, anArray, aFlag)
        node is JsonPrimitive && node.isString -> listOf("an empty string" to JsonPrimitive(""), aNumber, anObject, anArray, aFlag, aNull) + numbersAsStrings
        node is JsonPrimitive && node.booleanOrNull != null ->
            listOf("the flag as a string" to JsonPrimitive(node.content), aString, aNumber, anObject, anArray, aNull)
        else -> (
            listOf(aString, aNumber, "a number past Int" to JsonPrimitive(2_147_483_648L), "a fraction" to JsonPrimitive(1.5), anObject, anArray, aFlag, aNull) +
                numbersAsStrings
            ).filter { it.second != node }
    }

    /** Every change of [node] where it stands: deleted, or replaced as [replacementsOf] says. */
    private fun changesOf(node: JsonElement): Sequence<Pair<String, (JsonElement) -> JsonElement?>> =
        sequenceOf<Pair<String, (JsonElement) -> JsonElement?>>("deleted" to { _ -> null }) + replacementsOf(node)

    /** What [node] is replaced by: [swapsOf]'s, a list emptied or cut short, and the changes inside the JSON a string holds. */
    private fun replacementsOf(node: JsonElement): Sequence<Pair<String, (JsonElement) -> JsonElement>> = sequence {
        swapsOf(node).forEach { (label, value) -> yield("swapped for $label" to { _: JsonElement -> value }) }
        if (node is JsonArray && node.isNotEmpty()) {
            yield("emptied" to { _: JsonElement -> JsonArray(emptyList()) })
            yield("cut to its first" to { _: JsonElement -> JsonArray(node.take(1)) })
            yield("without its first" to { _: JsonElement -> JsonArray(node.drop(1)) })
        }
        embedded(node)?.let { inner ->
            all(inner).forEach { m -> yield("inside its JSON, ${m.label} at ${m.path}" to { _: JsonElement -> JsonPrimitive(m.apply(inner).toString()) }) }
        }
    }

    /** The JSON object a string holds, as X wraps a unified card. */
    private fun embedded(node: JsonElement): JsonElement? {
        val text = (node as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        return if (text.startsWith("{")) J.parse(text).raw as? JsonObject else null
    }

    /** The first line of the app's code [error] was thrown from. */
    private fun origin(error: Throwable): String =
        error.stackTrace.firstOrNull { it.className.startsWith("com.aimdi") && !it.className.contains("Mutants") }?.toString() ?: "?"
}
