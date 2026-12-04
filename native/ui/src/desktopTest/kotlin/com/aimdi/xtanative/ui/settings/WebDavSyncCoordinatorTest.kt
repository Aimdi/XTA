package com.aimdi.xtanative.ui.settings

import com.aimdi.xtanative.core.backup.FollowedAccount
import com.aimdi.xtanative.core.x.XAccount
import com.aimdi.xtanative.data.AppGraph
import com.aimdi.xtanative.store.backup.ExportChoice
import com.aimdi.xtanative.store.backup.LocalBackupKind
import com.aimdi.xtanative.store.backup.WebDavConfig
import com.aimdi.xtanative.store.backup.WebDavHttp
import com.aimdi.xtanative.store.backup.WebDavOutcome
import com.aimdi.xtanative.store.backup.WebDavResponse
import com.aimdi.xtanative.store.backup.WebDavResult
import com.aimdi.xtanative.store.backup.WebDavSync
import com.aimdi.xtanative.store.backup.WebDavSyncAction
import com.aimdi.xtanative.store.settings.DataPrefs
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl

private class InMemoryNextcloud : WebDavHttp {
    val files = HashMap<String, String>()
    val folders = HashSet<String>()
    val revisions = HashMap<String, Int>()
    var rev = 0
    var putCount = 0

    override suspend fun send(method: String, url: HttpUrl, headers: Map<String, String>, body: String?): WebDavResponse {
        val path = url.encodedPath
        return when (method) {
            "GET" -> files[path]?.let { WebDavResponse(200, it, "\"${revisions[path]}\"") } ?: WebDavResponse(404)
            "MKCOL" -> WebDavResponse(if (folders.add(path)) 201 else 405)
            "DELETE" -> WebDavResponse(if (files.remove(path) != null) 204 else 404)
            "PUT" -> {
                val parent = path.substringBeforeLast('/')
                if (parent.endsWith(".versions") && parent !in folders) return WebDavResponse(409)
                headers["if-none-match"]?.let { if (path in files) return WebDavResponse(412) }
                headers["if-match"]?.let { if ("\"${revisions[path]}\"" != it) return WebDavResponse(412) }
                files[path] = body.orEmpty()
                revisions[path] = ++rev
                if (!path.contains(".versions/")) putCount++
                WebDavResponse(201, etag = "\"${revisions[path]}\"")
            }
            else -> WebDavResponse(405)
        }
    }
}

class WebDavSyncCoordinatorTest {
    private val tempDirs = ArrayList<File>()
    private val config = WebDavConfig("https://cloud.example.com/remote.php/dav/files/alice/XTA/", "alice", "app-pass")

    @AfterTest
    fun cleanup() {
        tempDirs.forEach { it.deleteRecursively() }
    }

    private fun newGraph(online: Boolean = true): AppGraph {
        val dir = Files.createTempDirectory("xta-sync").toFile().also { tempDirs += it }
        return AppGraph(dir, flowOf(online), "1.0.28")
    }

    @Test
    fun smartSyncUploadsThenSkipsUnchangedNoOp(): Unit = runBlocking {
        val server = InMemoryNextcloud()
        var now = Instant.parse("2026-11-29T18:00:00Z")
        val graph = newGraph()
        graph.sessions.update { it.copy(following = listOf(FollowedAccount("1", "alice", "Alice", "", false, true, 1000L))) }
        val coordinator = WebDavSyncCoordinator(graph, WebDavSync(server, graph.webDavBaselines) { now }) { now }

        assertEquals(SmartSyncResult.Uploaded, coordinator.syncNow(config, includeAccounts = false))
        assertEquals(1, server.putCount)
        assertTrue(server.files.containsKey("/remote.php/dav/files/alice/XTA/xta-backup.json"))
        assertTrue(graph.settings.load()[DataPrefs.webDavLastSyncAt].isNotEmpty())

        // Second sync with nothing changed should not re-upload
        now = now.plusSeconds(600)
        assertEquals(SmartSyncResult.UpToDate, coordinator.syncNow(config, includeAccounts = false))
        assertEquals(1, server.putCount)
        val state = graph.webDavSyncState.load()
        assertEquals(WebDavSyncAction.UP_TO_DATE, state.lastAction)
        assertEquals(1, state.lastSubscriptions)
        assertEquals(0, state.lastGroups)
        assertEquals(0, state.lastSavedPosts)
        assertTrue((state.lastBytes ?: 0L) > 0L)
        assertEquals(listOf(WebDavSyncAction.UP_TO_DATE, WebDavSyncAction.UPLOADED), state.history.map { it.action })
    }

    @Test
    fun twoDevicesConvergeViaSmartSyncWithoutLosingEitherSidesData(): Unit = runBlocking {
        val server = InMemoryNextcloud()
        var now = Instant.parse("2026-11-29T18:00:00Z")

        val graphA = newGraph()
        val graphB = newGraph()
        graphA.sessions.update { it.copy(following = listOf(FollowedAccount("1", "alice", "Alice", "", false, true, 1000L))) }
        graphB.sessions.update { it.copy(following = listOf(FollowedAccount("2", "bob", "Bob", "", false, true, 2000L))) }

        val syncA = WebDavSyncCoordinator(graphA, WebDavSync(server, graphA.webDavBaselines) { now }) { now }
        val syncB = WebDavSyncCoordinator(graphB, WebDavSync(server, graphB.webDavBaselines) { now }) { now }

        // Device A uploads first
        assertEquals(SmartSyncResult.Uploaded, syncA.syncNow(config, includeAccounts = false))

        // Device B syncs -> merges Alice + Bob, takes BEFORE_RESTORE snapshot, uploads merged state
        now = now.plusSeconds(120)
        assertEquals(SmartSyncResult.Merged, syncB.syncNow(config, includeAccounts = false))
        assertEquals(setOf("alice", "bob"), graphB.sessions.state.value!!.following.map { it.screenName }.toSet())
        assertTrue(graphB.localBackups.list().any { it.kind == LocalBackupKind.BEFORE_RESTORE })

        // Device A syncs -> pulls Bob and matches server without redundant upload
        now = now.plusSeconds(120)
        val putsBeforeA = server.putCount
        assertEquals(SmartSyncResult.Downloaded, syncA.syncNow(config, includeAccounts = false))
        assertEquals(setOf("alice", "bob"), graphA.sessions.state.value!!.following.map { it.screenName }.toSet())
        assertEquals(putsBeforeA, server.putCount, "Device A matched server after merge so no extra PUT needed")
    }

    @Test
    fun autoSyncHonorsToggleAndCooldownGap(): Unit = runBlocking {
        val server = InMemoryNextcloud()
        var now = Instant.parse("2026-11-29T18:00:00Z")
        val graph = newGraph(online = true)
        graph.settings.update {
            it.with(DataPrefs.webDavUrl, config.url)
                .with(DataPrefs.webDavUsername, config.username)
                .with(DataPrefs.webDavPassword, config.password)
        }
        val coordinator = WebDavSyncCoordinator(graph, WebDavSync(server, graph.webDavBaselines) { now }) { now }

        // Off by default
        assertNull(coordinator.runAutoSyncIfDue())

        // Turn on -> runs immediately
        coordinator.setAutoSync(true)
        assertEquals(SmartSyncResult.Uploaded, coordinator.runAutoSyncIfDue())

        // Within 5-minute cooldown -> skipped
        now = now.plusSeconds(60)
        assertNull(coordinator.runAutoSyncIfDue())

        // After cooldown -> runs and sees UpToDate
        now = now.plusSeconds(360)
        assertNotNull(coordinator.runAutoSyncIfDue())
        assertIs<SmartSyncResult.UpToDate>(graph.webDavSyncState.load().lastAction.let {
            if (it == WebDavSyncAction.UP_TO_DATE) SmartSyncResult.UpToDate else null
        })
    }

    @Test
    fun partialRestoreAbortsAcknowledgeAndUpload(): Unit = runBlocking {
        val server = InMemoryNextcloud()
        var now = Instant.parse("2026-11-29T18:00:00Z")

        val graphA = newGraph()
        graphA.saved.file("99", "u99", Json.parseToJsonElement("""{"id_str":"99","full_text":"hello"}"""))
        val syncA = WebDavSyncCoordinator(graphA, WebDavSync(server, graphA.webDavBaselines) { now }) { now }
        assertEquals(SmartSyncResult.Uploaded, syncA.syncNow(config, includeAccounts = false))
        assertEquals(1, server.putCount)

        val dirB = Files.createTempDirectory("xta-sync-partial").toFile().also { tempDirs += it }
        val graphB = AppGraph(dirB, flowOf(true), "1.0.28")
        graphB.sessions.update { it.copy(following = listOf(FollowedAccount("2", "bob", "Bob", "", false, true, 2000L))) }
        // Block writing store/saved/library/99.json during restore so BackupCategory.SAVED_POSTS is skipped.
        File(dirB, "store/saved/library/99.json/blocker").apply {
            parentFile.mkdirs()
            writeText("keep")
        }

        val davB = WebDavSync(server, graphB.webDavBaselines) { now }
        val syncB = WebDavSyncCoordinator(graphB, davB) { now }
        now = now.plusSeconds(120)
        val result = syncB.syncNow(config, includeAccounts = false)
        val failed = assertIs<SmartSyncResult.Failed>(result)
        assertEquals(WebDavOutcome.SERVER_ERROR, failed.result.outcome)
        assertTrue(failed.result.detail?.contains("saved_posts") == true, "detail should report skipped category")
        assertNull(davB.baseline(config), "partial restore must not acknowledge remote ETag")
        assertEquals(1, server.putCount, "partial restore must not upload merged backup")
        assertEquals(WebDavSyncAction.FAILED, graphB.webDavSyncState.load().lastAction)
    }

    @Test
    fun recordRestoreReadsRestoredIncludeAccountsSettingAndAcknowledgesEtag(): Unit = runBlocking {
        val server = InMemoryNextcloud()
        val now = Instant.parse("2026-11-29T18:00:00Z")
        val graph = newGraph()
        graph.sessions.update { it.copy(accounts = listOf(XAccount("acc1", "alice", mapOf("cookie" to "auth_token=tok")))) }
        graph.settings.set(DataPrefs.webDavIncludeAccounts, true)
        val dav = WebDavSync(server, graph.webDavBaselines) { now }
        val coordinator = WebDavSyncCoordinator(graph, dav) { now }

        val downloaded = WebDavResult(WebDavOutcome.SUCCESS, body = "{}", etag = "\"7\"")
        // Even if caller passes stale pre-restore includeAccounts=false, recordRestore reads restored setting (true)
        coordinator.recordRestore(config, downloaded, includeAccounts = false)

        val expectedWithAccounts = WebDavSync.contentFingerprint(
            DeviceBackup(graph) { now }.export(ExportChoice.everything(includeAccounts = true)),
        )
        val expectedWithoutAccounts = WebDavSync.contentFingerprint(
            DeviceBackup(graph) { now }.export(ExportChoice.everything(includeAccounts = false)),
        )
        assertNotEquals(expectedWithAccounts, expectedWithoutAccounts)
        assertEquals("\"7\"", dav.baseline(config))
        val state = graph.webDavSyncState.load()
        assertEquals(WebDavSyncAction.DOWNLOADED, state.lastAction)
        assertEquals(expectedWithAccounts, state.lastSyncedHash)
    }

    @Test
    fun concurrentAutoSyncCallsDeduplicateUnderLock(): Unit = runBlocking {
        val delegate = InMemoryNextcloud()
        val firstStarted = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        val gatedOnce = AtomicBoolean(false)
        val gatedHttp = WebDavHttp { method, url, headers, body ->
            if (method == "GET" && gatedOnce.compareAndSet(false, true)) {
                firstStarted.complete(Unit)
                releaseFirst.await()
            }
            delegate.send(method, url, headers, body)
        }
        val now = Instant.parse("2026-11-29T18:00:00Z")
        val graph = newGraph(online = true)
        graph.settings.update {
            it.with(DataPrefs.webDavUrl, config.url)
                .with(DataPrefs.webDavUsername, config.username)
                .with(DataPrefs.webDavPassword, config.password)
        }
        val coordinator = WebDavSyncCoordinator(graph, WebDavSync(gatedHttp, graph.webDavBaselines) { now }) { now }
        coordinator.setAutoSync(true)

        val first = async(Dispatchers.Default) { coordinator.runAutoSyncIfDue() }
        firstStarted.await()
        val second = async(Dispatchers.Default) { coordinator.runAutoSyncIfDue() }
        val third = async(Dispatchers.Default) { coordinator.runAutoSyncIfDue() }
        delay(50)
        releaseFirst.complete(Unit)

        val results = listOf(first.await(), second.await(), third.await())
        assertEquals(listOf(SmartSyncResult.Uploaded), results.filterNotNull())
        assertEquals(1, delegate.putCount, "concurrent auto-sync triggers must execute only once")
    }
}
