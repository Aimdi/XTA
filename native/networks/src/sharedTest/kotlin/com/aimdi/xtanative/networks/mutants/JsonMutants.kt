package com.aimdi.xtanative.networks.mutants

import com.aimdi.xtanative.networks.NetworkRequestException
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * The one-step mutants of a JSON answer, to show that a reader takes an
 * answer the network reshaped without crashing ("a missing field is null or
 * empty, never a crash"): each object member removed, set to null and given
 * another JSON type, each array emptied and each element nulled. An array
 * is entered through its first [PER_ARRAY] elements and the first element
 * of every other shape (a tuple's parts, a list's odd row), and at most
 * [LIMIT] mutants come out, spread evenly over the answer, so a plugin's
 * tests stay fast. The same answer always gives the same mutants. Every
 * plugin's tests compile this one file (networks/src/sharedTest).
 */
internal object JsonMutants {
    /** One mutant: what was changed and where, and the whole answer with it. */
    data class Mutant(val change: String, val json: String)

    private const val PER_ARRAY = 2
    private const val LIMIT = 1_500

    private enum class Change { REMOVED, NULLED, RETYPED, EMPTIED }

    /** The mutants of [json], an answer as the network sent it. */
    fun of(json: String): List<Mutant> {
        val root = Json.parseToJsonElement(json)
        val edits = edits(root, emptyList(), member = false)
        val picked = if (edits.size <= LIMIT) edits else List(LIMIT) { edits[it * edits.size / LIMIT] }
        return picked.map { (path, change) -> Mutant("${where(path)} ${change.name.lowercase()}", edit(root, path, change).toString()) }
    }

    /**
     * [read] run on every mutant of [json]: it may answer anything, or fail
     * as [typed] allows (the plugin's deliberate failure, a
     * [NetworkRequestException] unless it says otherwise), never otherwise.
     * [json] itself must read without failing, or no mutant would reach the
     * reader. Fails naming each mutant that crashed it, and where; answers
     * how many mutants were read.
     */
    fun assertReads(json: String, typed: (Throwable) -> Boolean = { it is NetworkRequestException }, read: (String) -> Unit): Int {
        assertNull(runCatching { read(json) }.exceptionOrNull(), "the answer as sent reads, so its mutants reach the reader")
        val mutants = of(json)
        val crashes = mutants.mapNotNull { mutant ->
            runCatching { read(mutant.json) }.exceptionOrNull()?.takeUnless(typed)?.let { "${mutant.change}: $it at ${origin(it)}" }
        }
        assertTrue(crashes.isEmpty(), "${crashes.size} of ${mutants.size} mutants crashed the reader:\n" + crashes.take(20).joinToString("\n"))
        return mutants.size
    }

    private fun edits(json: JsonElement, path: List<Any>, member: Boolean): List<Pair<List<Any>, Change>> {
        val own = listOfNotNull(
            Change.REMOVED.takeIf { member },
            Change.NULLED.takeIf { json !is JsonNull },
            Change.RETYPED,
            Change.EMPTIED.takeIf { json is JsonArray && json.isNotEmpty() },
        ).map { path to it }
        val inner = when (json) {
            is JsonObject -> json.entries.flatMap { (key, value) -> edits(value, path + key, member = true) }
            is JsonArray -> entered(json).flatMap { index -> edits(json[index], path + index, member = false) }
            else -> emptyList()
        }
        return own + inner
    }

    /** The indices of [array] worth entering: the first [PER_ARRAY], and the first of every other shape. */
    private fun entered(array: JsonArray): List<Int> {
        val firsts = array.indices.distinctBy { shape(array[it]) }
        return (array.indices.take(PER_ARRAY) + firsts).distinct().sorted()
    }

    /** What an element looks like from outside: an object's keys, whether a list is empty, a primitive's kind. */
    private fun shape(json: JsonElement): Any = when (json) {
        is JsonObject -> json.keys
        is JsonArray -> json.isEmpty()
        is JsonNull -> "null"
        is JsonPrimitive -> json.isString
    }

    private fun edit(json: JsonElement, path: List<Any>, change: Change): JsonElement {
        val step = path.firstOrNull() ?: return changed(json, change)
        val rest = path.drop(1)
        return when {
            json is JsonObject && step is String && rest.isEmpty() && change == Change.REMOVED -> JsonObject(json - step)
            json is JsonObject && step is String -> JsonObject(json + (step to edit(json.getValue(step), rest, change)))
            json is JsonArray && step is Int -> JsonArray(json.mapIndexed { index, value -> if (index == step) edit(value, rest, change) else value })
            else -> json
        }
    }

    /** [json] changed: an object becomes a list, a list an object, a string an object, a number or a boolean a word. */
    private fun changed(json: JsonElement, change: Change): JsonElement = when (change) {
        Change.REMOVED, Change.NULLED -> JsonNull
        Change.EMPTIED -> JsonArray(emptyList())
        Change.RETYPED -> when {
            json is JsonObject -> JsonArray(emptyList())
            json is JsonArray || json is JsonNull -> JsonObject(emptyMap())
            json is JsonPrimitive && json.isString -> JsonObject(emptyMap())
            else -> JsonPrimitive("x")
        }
    }

    private fun where(path: List<Any>): String = "$" + path.joinToString("") { if (it is Int) "[$it]" else ".$it" }

    private fun origin(error: Throwable): String =
        error.stackTrace.firstOrNull { it.className.startsWith("com.aimdi") && !it.className.contains("JsonMutants") }?.toString() ?: "?"
}
