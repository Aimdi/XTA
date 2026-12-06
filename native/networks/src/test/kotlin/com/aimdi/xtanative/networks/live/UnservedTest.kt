package com.aimdi.xtanative.networks.live

import com.aimdi.xtanative.networks.NetworkRequestException
import java.io.IOException
import java.net.SocketTimeoutException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.SerializationException
import org.opentest4j.TestAbortedException

class UnservedTest {
    private fun refused(code: Int, message: String = "answered $code") = NetworkRequestException("Example", code, message)

    @Test
    fun aRateLimitAnOutageAndNoAnswerAreTheNetworkNotServingTheRead() {
        assertEquals("rate limited (429)", Unserved.reason(refused(429)))
        assertEquals("down or in maintenance (503)", Unserved.reason(refused(503)))
        assertEquals("down or in maintenance (522)", Unserved.reason(refused(522)), "Cloudflare could not reach the site")
        val timeout = Unserved.reason(SocketTimeoutException("https://example.com/@zuck: no answer in 12 s"))
        assertTrue(timeout!!.startsWith("no answer (SocketTimeoutException"), timeout)
    }

    @Test
    fun aCauseIsLookedThroughAsAReadingLayerWrapsIt() {
        val wrapped = IllegalStateException("No source could price BTC", refused(429))
        assertEquals("rate limited (429)", Unserved.reason(wrapped))
        assertTrue(Unserved.reason(RuntimeException("read failed", IOException("connection reset")))!!.startsWith("no answer"))
    }

    @Test
    fun aChallengePageIsAnUnservedReadButAPlainRefusalIsNot() {
        assertEquals("behind a challenge page (403)", Unserved.reason(refused(403, "on.substack.com/api/v1/posts: HTTP 403 \"Just a moment...\"")))
        assertNull(Unserved.reason(refused(403, "forbidden")), "a 403 without a challenge may be the network asking for an account now")
    }

    @Test
    fun anAnswerThatCannotBeReadStillFails() {
        assertNull(Unserved.reason(refused(200, "answered with something it cannot read")))
        assertNull(Unserved.reason(refused(404, "No such user")))
        assertNull(Unserved.reason(refused(500)))
        assertNull(Unserved.reason(SerializationException("Unexpected JSON token")))
        assertNull(Unserved.reason(IllegalStateException("the page carried no posts")))
    }

    @Test
    fun aNetworksOwnSignalIsHeard() {
        val banned = IllegalStateException("Banned for too many page loads")
        assertEquals("banned", Unserved.reason(banned) { failure -> "banned".takeIf { failure === banned } })
        assertNull(Unserved.reason(banned))
    }

    @Test
    fun aStatusAloneSaysTheSame() {
        assertEquals("rate limited (429)", Unserved.status(429))
        assertEquals("down or in maintenance (502)", Unserved.status(502))
        assertNull(Unserved.status(200))
        assertNull(Unserved.status(404))
    }

    @Test
    fun aServedReadIsAnsweredAndAnUnservedOneEndsTheProbeAsInconclusive(): Unit = runBlocking {
        assertEquals(3, served("Example", "a page") { 3 })

        val skipped = assertFailsWith<TestAbortedException> { served("Example", "the front page") { throw refused(429) } }
        assertEquals("Assumption failed: Example did not serve the front page: rate limited (429)", skipped.message)

        val changed = refused(200, "answered with something it cannot read")
        assertSame(changed, assertFailsWith<NetworkRequestException> { served("Example", "the front page") { throw changed } })
    }

    @Test
    fun anInconclusiveProbeInsideAnotherStaysInconclusive(): Unit = runBlocking {
        val skipped = assertFailsWith<TestAbortedException> {
            served("Example", "everything") { served("Example", "a part") { throw SocketTimeoutException("timeout") } }
        }
        assertTrue(skipped.message!!.startsWith("Assumption failed: Example did not serve a part: no answer"), skipped.message)
    }
}
