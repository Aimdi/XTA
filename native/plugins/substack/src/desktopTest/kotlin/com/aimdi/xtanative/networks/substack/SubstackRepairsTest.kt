package com.aimdi.xtanative.networks.substack

import com.aimdi.xtanative.core.repairs.Repairs
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Substack's repairable values against XTA's published `repairs.json` at the
 * repository's root, which both apps read: the file's substack entries are
 * exactly the slots the plugin knows, each of its slot's kind and each the
 * value this build ships.
 */
class SubstackRepairsTest {
    @Test
    fun repairsJsonNamesExactlyTheSlotsEachTheValueThisBuildShips() {
        val published = Repairs.parse(repairsJson().readText()).filterKeys { it.startsWith("substack.") }
        val slots = SubstackClient.REPAIR_SLOTS.associateBy { it.key }

        assertEquals(slots.keys, published.keys)
        published.forEach { (key, value) ->
            val slot = slots.getValue(key)
            assertTrue(slot.kind.fits(value), key)
            assertEquals(slot.shipped, value, "$key: change repairs.json and the plugin's slot together")
        }
    }

    @Test
    fun everyShippedValueFitsItsKindAndEachKeyIsDeclaredOnce() {
        SubstackClient.REPAIR_SLOTS.forEach { assertTrue(it.kind.fits(it.shipped), it.key) }
        assertEquals(SubstackClient.REPAIR_SLOTS.size, SubstackClient.REPAIR_SLOTS.map { it.key }.toSet().size)
    }

    @Test
    fun theSiteIsAskedAsACurrentDesktopChromeThatRepairsMayReplace() {
        val agent = SubstackClient.USER_AGENT
        val major = Regex("""Chrome/(\d+)\.""").find(agent)?.groupValues?.get(1)?.toInt() ?: 0
        assertTrue(major >= 157, "a browser years out of date is a bot tell: $agent")
        assertTrue("Mobile" !in agent && "Windows NT 10.0; Win64; x64" in agent, agent)
        assertEquals(agent, SubstackClient.USER_AGENT_SLOT.valueIn(emptyMap()))
        assertEquals("Repaired/2.0", SubstackClient.USER_AGENT_SLOT.valueIn(mapOf("substack.user_agent" to "Repaired/2.0")))
        assertEquals(agent, SubstackClient.USER_AGENT_SLOT.valueIn(mapOf("substack.user_agent" to "Two\r\nLines")))
    }

    @Test
    fun everyReadCarriesTheAgentInForce() = kotlinx.coroutines.runBlocking<Unit> {
        var agent = "Repaired/2.0"
        val asked = java.util.concurrent.CopyOnWriteArrayList<String?>()
        val http = object : com.aimdi.xtanative.core.x.http.XHttp {
            override suspend fun get(url: okhttp3.HttpUrl, headers: Map<String, String>, followRedirects: Boolean) =
                com.aimdi.xtanative.core.x.http.XResponse(200, "[]").also { asked += headers["User-Agent"] }

            override suspend fun post(url: okhttp3.HttpUrl, headers: Map<String, String>, body: String, contentType: String) =
                com.aimdi.xtanative.core.x.http.XResponse(405, "")
        }
        val client = SubstackClient(http) { agent }
        runCatching { client.publication("https://example.substack.com") }
        agent = "Repaired/3.0"
        runCatching { client.publication("https://other.substack.com") }
        assertTrue("Repaired/2.0" in asked && "Repaired/3.0" in asked, asked.toString())
    }

    /** The repository's `repairs.json`, found from wherever the tests run (the plugin's folder under Gradle). */
    private fun repairsJson(): File {
        val found = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "repairs.json") }
            .firstOrNull { it.isFile && File(it.parentFile, "native").isDirectory }
        return assertNotNull(found, "repairs.json beside native/")
    }
}
