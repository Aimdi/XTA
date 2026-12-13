package com.aimdi.xtanative.networks.ente

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EnteServerTest {
    @Test
    fun guessesHttpForBareIpAndHttpsForHostnames() {
        assertEquals("http://192.168.1.10:3080/", enteBaseUrl("192.168.1.10:3080").toString())
        assertEquals("https://ente-mcp.example.org/", enteBaseUrl("ente-mcp.example.org").toString())
        assertEquals("https://ente-mcp.example.org/", enteBaseUrl("https://ente-mcp.example.org/").toString())
    }

    @Test
    fun stripsTrailingMcpOrApiSuffixesWhileKeepingReverseProxyPrefix() {
        assertEquals("https://home.example.org/ente", enteBaseUrl("https://home.example.org/ente/mcp").toString())
        assertEquals("https://home.example.org/ente", enteBaseUrl("https://home.example.org/ente/api/v1").toString())
        assertEquals("https://home.example.org/ente", enteBaseUrl("https://home.example.org/ente/api").toString())
        assertEquals(
            "https://home.example.org/ente/api/v1/upload",
            EnteServer.of("https://home.example.org/ente/mcp", "key")!!.endpoint("upload").toString(),
        )
    }

    @Test
    fun rejectsBlankOrInvalidAddressesAndBlankKeys() {
        assertNull(EnteServer.of("", "key"))
        assertNull(EnteServer.of("   ", "key"))
        assertNull(EnteServer.of("https://ente.example.org", ""))
        assertNull(EnteServer.of("https://ente.example.org", "   "))
        assertNull(enteBaseUrl("not a host!"))
    }
}
