package com.aimdi.xtanative.ui.chrome

import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import kotlin.io.path.createTempFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class ApkUpdateTest {
    private val hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val url = "https://github.com/Aimdi/XTA/releases/download/v1.2.3/xta-native-1.2.3.apk"
    private val json = """[{"tag_name":"v1.2.3","prerelease":false,"assets":[
        {"name":"xta-native-1.2.3.apk","size":3,"digest":"sha256:$hash","browser_download_url":"$url"}
    ]}]"""

    private fun release(body: String = json) = NativeUpdates.releases(body).single()

    @Test
    fun onlyTheExactApkFromThisReleaseMayBeInstalled() {
        val apk = assertNotNull(release().apk)
        assertEquals(url, apk.url)
        assertEquals(3L, apk.size)
        assertEquals("1.2.3", apk.version)
        assertNotNull(release(json.replace("v1.2.3", "native-1.2.3")).apk)
        for (invalid in listOf(
            json.replace("https:", "http:"),
            json.replace("Aimdi", "someone"),
            json.replace("download/v1.2.3", "download/v1.2.4"),
            json.replace("xta-native-1.2.3.apk", "xta-native-2.apk"),
            json.replace("sha256:", "sha1:"),
            json.replace(hash, "abc"),
            json.replace("digest", "not_digest"),
            json.replace("size", "not_size"),
            json.replace(":3,", ":0,"),
            json.replace(":3,", ":134217729,"),
        )) {
            assertNull(release(invalid).apk, invalid)
        }
        // Older GitHub releases lacking digests still have the original browser download.
        assertEquals(url, release(json.replace("digest", "missing")).fileFor(UpdateFile.APK))
    }

    @Test
    fun onlyANewerBuildOfTheSameAppWithTheSameSignersIsAccepted() {
        val installed = ApkIdentity("com.aimdi.xtanative", "1.2.2", 100, setOf("A", "B"))
        val update = installed.copy(version = "1.2.3", code = 101, signers = setOf("B", "A"))
        assertTrue(installed.accepts(update, "1.2.3"))
        assertFalse(installed.accepts(update, "1.2.4"))
        assertFalse(installed.accepts(update.copy(id = "another"), "1.2.3"))
        assertFalse(installed.accepts(update.copy(code = 100), "1.2.3"))
        assertFalse(installed.accepts(update.copy(code = 99), "1.2.3"))
        assertFalse(installed.accepts(update.copy(signers = setOf("A")), "1.2.3"))
        assertFalse(installed.accepts(update.copy(signers = setOf("A", "C")), "1.2.3"))
        assertFalse(installed.copy(signers = emptySet()).accepts(update.copy(signers = emptySet()), "1.2.3"))
    }

    @Test
    fun aTruncatedOversizedOrChangedDownloadFailsVerification() {
        val asset = assertNotNull(release().apk)
        val file = createTempFile().toFile()
        try {
            for (bad in listOf("ab", "abcd", "abd", "")) {
                assertFailsWith<InvalidUpdate> { asset.writeVerified(bad.byteInputStream(), file) {} }
            }
            val progress = mutableListOf<Float>()
            asset.writeVerified("abc".byteInputStream(), file) { progress += it }
            assertEquals("abc", file.readText())
            assertEquals(1f, progress.last())
        } finally {
            file.delete()
        }
    }

    @Test
    fun explicitCheckDistinguishesAlreadyCurrentFromUnavailable(): Unit = runBlocking {
        val ok = XHttp { _, _, _ -> XResponse(200, json) }
        assertEquals("v1.2.3", NativeUpdates.latest(ok, UpdateFile.APK, "v1.2.3")?.tag)
        assertNull(NativeUpdates.check(ok, UpdateFile.APK, "v1.2.3", "1.2.3"))
        for (response in listOf(XResponse(429, ""), XResponse(200, "bad"), XResponse(200, "[]"))) {
            assertNull(NativeUpdates.latest({ _, _, _ -> response }, UpdateFile.APK, "v1.2.3"))
        }
    }
}
