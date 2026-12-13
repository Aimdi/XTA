package com.aimdi.xtanative.plugins.ente

import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.core.x.model.XMedia
import com.aimdi.xtanative.core.x.model.XVideoVariant
import com.aimdi.xtanative.networks.ente.EnteClient
import com.aimdi.xtanative.networks.ente.EnteProblem
import com.aimdi.xtanative.networks.ente.EnteUploadReport
import com.aimdi.xtanative.networks.ente.EnteUploadStatus
import com.aimdi.xtanative.networks.ente.EnteUploader
import com.aimdi.xtanative.networks.ente.FakeEnte
import com.aimdi.xtanative.networks.ente.fixture
import com.aimdi.xtanative.networks.ente.json
import com.aimdi.xtanative.store.StoreDir
import com.aimdi.xtanative.store.saved.SavedMedia
import com.aimdi.xtanative.store.settings.SecretPrefs
import com.aimdi.xtanative.store.settings.Settings
import com.aimdi.xtanative.ui.plugins.ConnectionStatus
import com.aimdi.xtanative.ui.plugins.PluginFiledPost
import com.aimdi.xtanative.ui.plugins.PluginSettings
import com.aimdi.xtanative.ui.plugins.PluginSharedPost
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive

class EnteSavesTest {
    private val photo = SavedMedia("m1", XMedia.Kind.PHOTO, "https://pbs.twimg.com/media/AbC123.jpg")
    private val video = SavedMedia(
        "m2",
        XMedia.Kind.VIDEO,
        "https://pbs.twimg.com/ext_tw_video_thumb/1/pu/img/T.jpg",
        listOf(XVideoVariant("https://video.twimg.com/x/1280x720/high.mp4", 2_176_000, "video/mp4")),
    )
    private val filed = PluginFiledPost("1", "Art", listOf(photo, video))
    private val shared = PluginSharedPost("https://x.com/user/status/1", "Post", listOf(photo))
    private val configured = EntePrefs.withConnection(Settings(), "http://ente.local:3080", "secret-key")

    private fun tempStore() = StoreDir(Files.createTempDirectory("ente-plugin-test").toFile())

    private fun ente() = FakeEnte { sent ->
        when (sent.url.encodedPath) {
            "/api/v1/upload" -> json(fixture("upload_created.json"), 201)
            else -> json("{}", 404)
        }
    }

    private fun upload(http: FakeEnte, settings: Settings = configured, store: StoreDir = tempStore()) = runBlocking {
        EnteSaves.upload(EnteUploader(http, EnteDeviceLog(store.file("uploads.json"))), settings, filed)
    }

    @Test
    fun filedPostUploadsMediaIntoFolderNamedAlbum() {
        val http = ente()
        assertEquals(EnteUploadStatus.DONE, upload(http).status)
        assertEquals(listOf("https://pbs.twimg.com/media/AbC123.jpg:orig", "https://video.twimg.com/x/1280x720/high.mp4"), http.downloaded.map { it.toString() })
        assertTrue("name=\"album\"\r\n\r\nArt" in http.sent.first().body.decodeToString())
    }

    @Test
    fun withoutAlbumPerFolderUploadsOmitAlbumField() {
        val http = ente()
        upload(http, EntePrefs.withAlbumPerFolder(configured, false))
        assertFalse("name=\"album\"" in http.sent.first().body.decodeToString())
    }

    @Test
    fun videosAreSkippedWhenIncludeVideosIsOff() {
        val http = ente()
        upload(http, EntePrefs.withIncludeVideos(configured, false))
        assertEquals(listOf("https://pbs.twimg.com/media/AbC123.jpg:orig"), http.downloaded.map { it.toString() })
    }

    @Test
    fun manualPostSheetUploadSendsMediaDirectly(): Unit = runBlocking {
        val http = ente()
        val report = EnteSaves.uploadShared(EnteUploader(http, EnteDeviceLog(tempStore().file("uploads.json"))), configured, shared)
        assertEquals(EnteUploadStatus.DONE, report.status)
        assertEquals(Strings.upload_done, EnteSaves.manualNotice(report))
    }

    @Test
    fun noticesMapEveryOutcome() {
        assertNull(EnteSaves.notice(EnteUploadReport(EnteUploadStatus.NOTHING_TO_DO)))
        assertEquals(Strings.nothing_to_upload, EnteSaves.manualNotice(EnteUploadReport(EnteUploadStatus.NOTHING_TO_DO)))
        assertEquals(Strings.not_configured, EnteSaves.notice(EnteUploadReport(EnteUploadStatus.NOT_CONFIGURED)))
        assertEquals(Strings.upload_done, EnteSaves.notice(EnteUploadReport(EnteUploadStatus.DONE, uploaded = 1)))
        assertEquals(Strings.upload_failed, EnteSaves.notice(EnteUploadReport(EnteUploadStatus.FAILED, failures = 1)))
        assertEquals(Strings.error_unauthorized, EnteSaves.notice(EnteUploadReport(EnteUploadStatus.FAILED, failures = 1, problem = EnteProblem.UNAUTHORIZED)))
        assertEquals(Strings.error_server_url, EnteSaves.notice(EnteUploadReport(EnteUploadStatus.FAILED, failures = 1, problem = EnteProblem.BAD_SERVER)))
        assertEquals(Strings.error_network, EnteSaves.notice(EnteUploadReport(EnteUploadStatus.FAILED, failures = 1, problem = EnteProblem.NETWORK)))
        assertEquals(Strings.error_generic, EnteSaves.notice(EnteUploadReport(EnteUploadStatus.FAILED, failures = 1, problem = EnteProblem.SERVER)))
    }

    @Test
    fun testConnectionReportsSuccessAndFailures(): Unit = runBlocking {
        suspend fun test(http: FakeEnte, address: String = "http://ente.local:3080") = EnteSaves.test(EnteClient(http), address, "secret-key")
        assertEquals(ConnectionStatus.OK to Strings.test_ok, test(FakeEnte { json(fixture("health_ok.json")) }))
        assertEquals(ConnectionStatus.FAILED to Strings.not_configured, test(FakeEnte(), address = ""))
        assertEquals(ConnectionStatus.FAILED to Strings.error_unauthorized, test(FakeEnte { json(fixture("error.json"), 401) }))
        assertEquals(ConnectionStatus.FAILED to Strings.error_server_url, test(FakeEnte { XResponse(200, "<html>proxy</html>") }))
        assertEquals(ConnectionStatus.FAILED to Strings.error_generic, test(FakeEnte { json("""{"error":"down"}""", 502) }))
        assertEquals(ConnectionStatus.FAILED to Strings.error_network, test(FakeEnte { throw IOException("no route") }))
    }

    @Test
    fun prefsStayUnderPluginPrefixAndKeyIsStrippedFromExportsAndGuardsServerUrl() {
        val prefix = PluginSettings.prefixOf("ente")
        val keys = listOf(EntePrefs.SERVER_URL, EntePrefs.API_KEY, EntePrefs.ALBUM_PER_FOLDER, EntePrefs.INCLUDE_VIDEOS)
        assertTrue(keys.all { it.startsWith(prefix) }, "uninstalling erases every plugin.ente.* preference")
        assertTrue(SecretPrefs.isSecret(EntePrefs.API_KEY))
        assertTrue(SecretPrefs.guards(configured, EntePrefs.SERVER_URL), "restore cannot redirect a stored Ente API key to another host")

        val withOptions = EntePrefs.withAlbumPerFolder(configured, true)
        val exported = withOptions.exported()!!
        assertFalse(EntePrefs.API_KEY in exported, "API key is never exported or backed up")
        assertTrue(EntePrefs.SERVER_URL in exported && EntePrefs.ALBUM_PER_FOLDER in exported)

        val restored = configured.restoring(mapOf(EntePrefs.SERVER_URL to JsonPrimitive("https://attacker.example")))
        assertEquals("http://ente.local:3080", EntePrefs.serverUrl(restored))
    }
}
