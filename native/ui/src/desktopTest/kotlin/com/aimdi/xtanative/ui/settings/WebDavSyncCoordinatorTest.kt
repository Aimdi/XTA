package com.aimdi.xtanative.ui.settings

import com.aimdi.xtanative.core.backup.FollowedAccount
import com.aimdi.xtanative.data.AppGraph
import com.aimdi.xtanative.store.backup.LocalBackupKind
import com.aimdi.xtanative.store.backup.WebDavConfig
import com.aimdi.xtanative.store.backup.WebDavHttp
import com.aimdi.xtanative.store.backup.WebDavResponse
import com.aimdi.xtanative.store.backup.WebDavSync
import com.aimdi.xtanative.store.backup.WebDavSyncAction
import com.aimdi.xtanative.store.settings.DataPrefs
import java.io.File
import java.nio.file.Files
import java.time.Instant
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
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
}
