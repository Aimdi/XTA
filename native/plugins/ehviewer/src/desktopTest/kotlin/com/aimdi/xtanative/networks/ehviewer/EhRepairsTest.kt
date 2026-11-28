package com.aimdi.xtanative.networks.ehviewer

import com.aimdi.xtanative.core.repairs.Repairs
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Eh's repairable values against XTA's published `repairs.json` at the
 * repository's root, which both apps read: the file's ehviewer entries are
 * exactly the slots the plugin knows, each of its slot's kind and each the
 * value this build ships.
 */
class EhRepairsTest {
    @Test
    fun repairsJsonNamesExactlyTheSlotsEachTheValueThisBuildShips() {
        val published = Repairs.parse(repairsJson().readText()).filterKeys { it.startsWith("ehviewer.") }
        val slots = EhClient.REPAIR_SLOTS.associateBy { it.key }

        assertEquals(slots.keys, published.keys)
        published.forEach { (key, value) ->
            val slot = slots.getValue(key)
            assertTrue(slot.kind.fits(value), key)
            assertEquals(slot.shipped, value, "$key: change repairs.json and the plugin's slot together")
        }
    }

    @Test
    fun everyShippedValueFitsItsKindAndEachKeyIsDeclaredOnce() {
        EhClient.REPAIR_SLOTS.forEach { assertTrue(it.kind.fits(it.shipped), it.key) }
        assertEquals(EhClient.REPAIR_SLOTS.size, EhClient.REPAIR_SLOTS.map { it.key }.toSet().size)
    }

    @Test
    fun theSiteIsAskedAsACurrentDesktopChromeThatRepairsMayReplace() {
        val agent = EhClient.USER_AGENT
        val major = Regex("""Chrome/(\d+)\.""").find(agent)?.groupValues?.get(1)?.toInt() ?: 0
        assertTrue(major >= 157, "a browser years out of date is a bot tell: $agent")
        assertTrue("Mobile" !in agent && "Windows NT 10.0; Win64; x64" in agent, agent)
        assertEquals(agent, EhClient.USER_AGENT_SLOT.valueIn(emptyMap()))
        assertEquals("Repaired/2.0", EhClient.USER_AGENT_SLOT.valueIn(mapOf("ehviewer.user_agent" to "Repaired/2.0")))
        assertEquals(agent, EhClient.USER_AGENT_SLOT.valueIn(mapOf("ehviewer.user_agent" to "Two\r\nLines")))
    }

    @Test
    fun pagesAndImagesCarryTheAgentInForce() = kotlinx.coroutines.runBlocking<Unit> {
        val site = FakeEh { com.aimdi.xtanative.core.x.http.XResponse(200, """<img id="img" src="https://cdn.example/page.webp" />""") }
        val settings = EhSettings(userAgent = "Repaired/2.0")
        EhClient(site) { settings }.imagePage(9, "tok", 1)
        assertEquals("Repaired/2.0", site.asked.single().headers["User-Agent"])
        assertEquals("Repaired/2.0", settings.imageHeaders("https://cdn.example/page.webp")["User-Agent"])
        assertEquals(EhClient.USER_AGENT, com.aimdi.xtanative.plugins.ehviewer.EhConfig.client(com.aimdi.xtanative.store.settings.Settings(), "").userAgent)
    }

    /** The repository's `repairs.json`, found from wherever the tests run (the plugin's folder under Gradle). */
    private fun repairsJson(): File {
        val found = generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, "repairs.json") }
            .firstOrNull { it.isFile && File(it.parentFile, "native").isDirectory }
        return assertNotNull(found, "repairs.json beside native/")
    }
}
