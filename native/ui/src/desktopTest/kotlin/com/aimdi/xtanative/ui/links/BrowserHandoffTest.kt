package com.aimdi.xtanative.ui.links

import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class BrowserHandoffTest {
    @Test
    fun aLinkIsOpenedOffTheThreadThatClickedIt() {
        val release = CountDownLatch(1)
        val opened = LinkedBlockingQueue<Pair<String, String>>()
        val browser = BrowserHandoff { url ->
            release.await(5, TimeUnit.SECONDS)
            opened.add(url to Thread.currentThread().name)
        }
        // A browser that takes its time does not hold up the caller.
        assertTrue(browser.send("https://example.com/a"))
        assertTrue(opened.isEmpty())
        release.countDown()
        browser.settle()
        val (url, thread) = opened.poll(5, TimeUnit.SECONDS)!!
        assertEquals("https://example.com/a", url)
        assertNotEquals(Thread.currentThread().name, thread)
    }

    @Test
    fun onlyWebLinksLeaveAndAFailingBrowserThrowsNothing() {
        val opened = mutableListOf<String>()
        val browser = BrowserHandoff { url -> synchronized(opened) { opened += url }; error("no browser") }
        assertFalse(browser.send("file:///etc/passwd"))
        assertFalse(browser.send("javascript:alert(1)"))
        assertTrue(browser.send("http://example.com/b"))
        assertTrue(browser.send("https://example.com/c"))
        browser.settle()
        assertEquals(listOf("http://example.com/b", "https://example.com/c"), synchronized(opened) { opened.toList() })
    }

    @Test
    fun aLinkLeavesAsOneLineOfOneAddressInAscii() {
        val opened = mutableListOf<String>()
        val browser = BrowserHandoff { url -> synchronized(opened) { opened += url } }
        val sent = mapOf(
            // xdg-open reads a second line starting with file:// as a file of its own.
            "https://example.com/x\nfile:///etc/passwd" to "https://example.com/xfile:///etc/passwd",
            " HTTPS://Example.COM/a b?q=\"x\" " to "https://example.com/a%20b?q=%22x%22",
            "https://bücher.de/Köln" to "https://xn--bcher-kva.de/K%C3%B6ln",
            "https://example.com/a\u0000b\u202Egpj.exe" to "https://example.com/a%00b%E2%80%AEgpj.exe",
            "https://example.com/#a b\r\nc" to "https://example.com/#a%20bc",
        )
        sent.keys.forEach { assertTrue(browser.send(it), it) }
        listOf(
            "https://exa mple.com/", "https://exa\nmple.com/", "javascript:alert(1)", "JAVASCRIPT://example.com/%0Aalert(1)", "file:///etc/passwd",
            "intent://x.com/#Intent;end", "data:text/html,x", "content://media/1", "-https://example.com", "https://", "ftp://example.com/a",
        ).forEach { assertFalse(browser.send(it), it) }
        browser.settle()
        val handed = synchronized(opened) { opened.toList() }
        assertEquals(sent.values.toList(), handed)
        handed.forEach { url -> assertTrue(url.all { it in '!'..'~' }, url) }
        handed.forEach { url -> assertEquals(url, BrowserHandoff.webAddress(url), "read again, an address stays as it is") }
    }
}
