package com.aimdi.xtanative.core.repairs

import com.aimdi.xtanative.core.PublishedFiles
import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * XTA's published `repairs.json`, as the repository's root holds it and as a
 * broken or compromised host might serve it: each way [JsonMutants] changes
 * it, cut short, or something else in its place. Whatever comes, reading it
 * never throws, and what a network puts in force is only a value of its
 * slot's kind under a key it declared: a repair can change what a request
 * carries, never where it goes or which header it sends.
 */
class PublishedRepairsTest {
    private val published = PublishedFiles.text("repairs.json")

    /** The entries the root file publishes, read strictly beside [Repairs]: every string member of its `repairs` object. */
    private fun entriesIn(body: String): Map<String, String> {
        val repairs = (J.parse(body).raw as? JsonObject)?.get("repairs") as? JsonObject ?: return emptyMap()
        return repairs.mapNotNull { (key, value) -> (value as? JsonPrimitive)?.takeIf { it.isString }?.let { key to it.content } }.toMap()
    }

    /**
     * A slot for each key the root file publishes, of the narrowest kind its
     * value fits: the networks declare theirs beside their clients (each
     * plugin's RepairsTest holds the root file to them); any kinds will do
     * here, where what is checked is that nothing outside a slot's kind is
     * ever in force.
     */
    private val slots: List<RepairSlot> = entriesIn(published).map { (key, value) ->
        RepairSlot(key, value, listOf(RepairKind.DIGITS, RepairKind.VERSION, RepairKind.TOKEN, RepairKind.HEADER).first { it.fits(value) })
    }

    /** Why [value], in force for a slot of [kind], could steer a request or add a header; null when it cannot. */
    private fun unsafe(value: String, kind: RepairKind): String? = when {
        !kind.fits(value) -> "not of its kind"
        value.any { it !in ' '..'~' } -> "a character past printable ASCII"
        value.first() == ' ' || value.last() == ' ' -> "a space at an end"
        kind != RepairKind.HEADER && value.any { !it.isLetterOrDigit() && it !in "._-" } -> "a character that could build an address"
        kind != RepairKind.HEADER && ".." in value -> "a parent step"
        else -> null
    }

    private fun check(name: String, root: JsonElement) {
        val text = root.toString()
        val bodies = PublishedFiles.broken(text) + JsonMutants.of(root).map { it.toString() to it.apply(root).toString() }
        val byKey = slots.associateBy { it.key }
        val failures = ArrayList<String>()
        for ((change, body) in bodies) {
            try {
                val isDocument = Repairs.isDocument(body)
                val entries = Repairs.parse(body)
                if (entries != entriesIn(body)) failures += "$name: $change: read $entries"
                if (!isDocument && entries.isNotEmpty()) failures += "$name: $change: entries from what is no repairs file"
                val inForce = Repairs.inForce(entries, slots)
                inForce.forEach { (key, value) ->
                    val slot = byKey[key]
                    when {
                        slot == null -> failures += "$name: $change: $key is no slot"
                        else -> unsafe(value, slot.kind)?.let { failures += "$name: $change: $key = \"$value\": $it" }
                    }
                }
                slots.forEach { slot ->
                    val value = slot.valueIn(entries)
                    if (value != slot.shipped) unsafe(value, slot.kind)?.let { failures += "$name: $change: ${slot.key} = \"$value\": $it" }
                    if (value != (inForce[slot.key] ?: slot.shipped)) failures += "$name: $change: ${slot.key} = \"$value\", not what is in force"
                }
            } catch (t: Throwable) {
                failures += "$name: $change: threw $t at ${t.stackTrace.firstOrNull { it.className.startsWith("com.aimdi.xtanative.core") }}"
            }
        }
        println("$name: ${bodies.size} answers")
        assertTrue(failures.isEmpty(), "${failures.size} answers failed:\n" + failures.take(25).joinToString("\n"))
    }

    @Test
    fun theRootFileIsReadAsItIsWritten() {
        assertTrue(Repairs.isDocument(published))
        val entries = Repairs.parse(published)
        assertTrue(entries.size > 20, "the root file publishes its repairs: ${entries.size}")
        assertEquals(entriesIn(published), entries)
        assertEquals(entries, Repairs.inForce(entries, slots), "every value fits a kind")
        slots.forEach { slot -> assertEquals(null, unsafe(slot.shipped, slot.kind), slot.key) }
    }

    @Test
    fun noChangeToTheRootFileThrowsOrPutsAnythingButAValueOfItsKindInForce() = check("repairs.json", J.parse(published).raw!!)

    @Test
    fun aValueThatCouldNameAnotherPlaceOrAddAHeaderFitsNoKind() {
        val anywhere = listOf(
            "https://evil.example", "//evil.example", "evil.example:443", "../../x", "a/b", "a\\b", "a?b=1", "a#b", "a@b", "%2e%2e", "a b",
            "1\r\n2", "1\n", "\u0000", "١٢٣", "１２３", "1٫2", "ⅰ", "x".repeat(129),
        )
        val kinds = listOf(RepairKind.DIGITS, RepairKind.TOKEN, RepairKind.VERSION)
        anywhere.forEach { value -> kinds.forEach { kind -> assertFalse(kind.fits(value), "$kind took \"$value\"") } }
        assertFalse(RepairKind.DIGITS.fits("1".repeat(33)))
        listOf("1..2", ".1", "1.", "1.2.3.4.5.6.7", "1234567.1").forEach { assertFalse(RepairKind.VERSION.fits(it), it) }
        val headers = listOf(
            "XTA\r\nHost: evil.example", "XTA\nX-Evil: 1", "XTA\rX", "XTA\u0000", "XTA\tX", "XTA\u007F", "XTA\u0085X", "XTA\u2028X", "XTÄ", " XTA", "XTA ", "",
            "x".repeat(401),
        )
        headers.forEach { assertFalse(RepairKind.HEADER.fits(it), it.replace("\r", "\\r").replace("\n", "\\n")) }
    }

    @Test
    fun aKeyNoNetworkDeclaredChangesNothingWhateverItsCase() {
        val slot = RepairSlot("threads.app_id", "238260118697367", RepairKind.DIGITS)
        val body = """{"repairs": {"Threads.app_id": "1", " threads.app_id": "2", "threads.app_id ": "3", "threads.host": "evil.example", "threads": {"app_id": "4"}}}"""
        val entries = Repairs.parse(body)
        assertEquals(emptyMap(), Repairs.inForce(entries, listOf(slot)))
        assertEquals("238260118697367", slot.valueIn(entries))
    }
}
