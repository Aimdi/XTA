package com.aimdi.xtanative.plugins.threads

import com.aimdi.xtanative.core.session.Session
import com.aimdi.xtanative.core.x.XClient
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.threads.ThreadsException
import com.aimdi.xtanative.networks.threads.ThreadsFailure
import com.aimdi.xtanative.networks.threads.ThreadsGuardLimits
import com.aimdi.xtanative.networks.threads.ThreadsPacing
import com.aimdi.xtanative.store.StoreDir
import com.aimdi.xtanative.store.offline.OfflineStore
import com.aimdi.xtanative.store.reading.ReadingAppearanceStore
import com.aimdi.xtanative.store.reading.ReadingJournal
import com.aimdi.xtanative.store.settings.Settings
import com.aimdi.xtanative.store.settings.ThreadsPrefs
import com.aimdi.xtanative.ui.plugins.MediaItem
import com.aimdi.xtanative.ui.plugins.PluginHost
import com.aimdi.xtanative.ui.plugins.PluginPostArchive
import com.aimdi.xtanative.ui.plugins.PluginPostMenu
import com.aimdi.xtanative.ui.plugins.PluginSettings
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl

/** Importing follows from the signed-in reader's Threads account into local follows. */
class ThreadsImportFollowsTest {
    private class FakeHost(
        initial: Settings,
        private val answer: suspend (HttpUrl) -> XResponse,
    ) : PluginHost {
        // Read while the app may still be asking in the background: a copy-on-write list is safe to walk.
        val asked: MutableList<HttpUrl> = CopyOnWriteArrayList()
        val values = MutableStateFlow<Settings?>(initial)

        override val http: XHttp = XHttp { url, _, _ ->
            asked += url
            answer(url)
        }
        override val store = StoreDir(Files.createTempDirectory("threads-import-host").toFile().apply { deleteOnExit() })
        override val settings = PluginSettings("threads", values) { change -> synchronized(values) { values.value = change(values.value ?: Settings()) } }
        override val language = "en"
        override val online: Flow<Boolean> = flowOf(true)
        override val x: XClient get() = error("no X in these tests")
        override val session: StateFlow<Session?> = MutableStateFlow(null)
        override val repairs: StateFlow<Map<String, String>> = MutableStateFlow(emptyMap())
        override val readingJournal: ReadingJournal get() = error("not read")
        override val readingAppearance: ReadingAppearanceStore get() = error("not read")
        override val offline: OfflineStore get() = error("not read")
        override val saved: StateFlow<Set<String>> = MutableStateFlow(emptySet())

        override fun open(route: String) = Unit
        override fun back() = Unit
        override fun openLink(url: String) = Unit
        override fun openPost(id: String) = Unit
        override fun openProfile(screenName: String) = Unit
        override fun openMedia(media: List<MediaItem>, start: Int) = Unit
        override fun openSearch(query: String?) = Unit
        override fun openSettings() = Unit
        override fun toggleSaved(post: PluginPostArchive) = Unit
        override fun chooseFolder(post: PluginPostArchive) = Unit
        override fun editNote(post: PluginPostArchive) = Unit
        override fun setLiked(post: PluginPostArchive, liked: Boolean) = Unit
        override fun addToGroup(account: String, follow: suspend () -> Unit) = Unit
        override fun openPostMenu(menu: PluginPostMenu) = Unit
        override fun download(media: MediaItem, fileName: String?, subfolder: String?) = Unit
        override fun saveFile(bytes: ByteArray, fileName: String, mimeType: String, subfolder: String?) = Unit
        override fun shareFile(bytes: ByteArray, fileName: String, mimeType: String) = Unit
        override fun openDownloads() = Unit
    }

    private fun cookiesSettings(dsUserId: String = "424242"): Settings =
        Settings().with(ThreadsPrefs.directCookies, "sessionid=s; csrftoken=c; ds_user_id=$dsUserId; mid=m; ig_did=g")

    private fun followingPage(users: List<Pair<String, String>>, nextMaxId: String? = null): XResponse {
        val entries = users.joinToString(",") { (handle, name) -> """{"username":"$handle","full_name":"$name"}""" }
        val next = nextMaxId?.let { ""","next_max_id":"$it","has_more":true""" } ?: ""","has_more":false"""
        return XResponse(200, """{"users":[$entries]$next}""")
    }

    @Test
    fun usesNumericDsUserIdAndSkipsDuplicates() = runBlocking {
        val host = FakeHost(cookiesSettings("424242")) { url ->
            when (url.encodedPath) {
                "/api/v1/friendships/424242/following/" -> when (url.queryParameter("max_id")) {
                    null -> followingPage(listOf("existing_user" to "Existing", "Alice" to "Alice One", "bob" to "Bob"), nextMaxId = "c1")
                    "c1" -> followingPage(listOf("alice" to "Alice Dup", "carol" to "Carol"), nextMaxId = null)
                    else -> XResponse(404, "{}")
                }
                else -> XResponse(404, "{}")
            }
        }
        val app = ThreadsApp(host, pacing = ThreadsPacing.NONE)
        try {
            app.accounts.add(ThreadsAccount("existing_user", "Existing"))
            val added = app.importFollows()

            assertEquals(3, added)
            val friendshipCalls = host.asked.filter { "/friendships/" in it.encodedPath }
            assertEquals(listOf("/api/v1/friendships/424242/following/", "/api/v1/friendships/424242/following/"), friendshipCalls.map { it.encodedPath })
            assertTrue(host.asked.none { it.encodedPath == "/api/v1/accounts/current_user/" }, "numeric ds_user_id avoids extra current_user call")
            assertEquals(setOf("existing_user", "alice", "bob", "carol"), ThreadsAccounts.handles(app.accounts.load()).toSet())
        } finally {
            app.close()
        }
    }

    @Test
    fun fallsBackToCurrentUserPkAndPropagatesAuthFailures() = runBlocking {
        val host = FakeHost(cookiesSettings("not_numeric")) { url ->
            when (url.encodedPath) {
                "/api/v1/accounts/current_user/" -> XResponse(200, """{"user":{"pk":"987654","username":"reader_handle","full_name":"Reader"}}""")
                "/api/v1/friendships/987654/following/" -> followingPage(listOf("dave" to "Dave"))
                else -> XResponse(404, "{}")
            }
        }
        val app = ThreadsApp(host, pacing = ThreadsPacing.NONE)
        try {
            assertEquals(1, app.importFollows())
            val paths = host.asked.filter { it.encodedPath.startsWith("/api/v1/") }.map { it.encodedPath }
            assertEquals(listOf("/api/v1/accounts/current_user/", "/api/v1/friendships/987654/following/"), paths)
            assertTrue(paths.none { "reader_handle" in it }, "username must never be sent as user id")
        } finally {
            app.close()
        }

        val failedHost = FakeHost(cookiesSettings("not_numeric")) { _ ->
            XResponse(401, """{"message":"login_required","status":"fail"}""")
        }
        val failedApp = ThreadsApp(failedHost, pacing = ThreadsPacing.NONE)
        try {
            val error = assertFailsWith<ThreadsException> { failedApp.importFollows() }
            assertEquals(ThreadsFailure.UNAUTHORIZED, error.failure)
        } finally {
            failedApp.close()
        }
    }

    @Test
    fun stopsAtPageCapAndRepeatedCursors() = runBlocking {
        // Page cap: AUTO_PAGES + 1 pages at most even when every page advertises a new cursor.
        val cappedHost = FakeHost(cookiesSettings("111")) { url ->
            if (url.encodedPath == "/api/v1/friendships/111/following/") {
                val index = url.queryParameter("max_id")?.toInt() ?: 0
                followingPage(listOf("user_$index" to "User $index"), nextMaxId = "${index + 1}")
            } else {
                XResponse(404, "{}")
            }
        }
        val cappedApp = ThreadsApp(cappedHost, pacing = ThreadsPacing.NONE)
        try {
            val added = cappedApp.importFollows()
            val expectedPages = ThreadsGuardLimits.AUTO_PAGES + 1
            assertEquals(expectedPages, added)
            assertEquals(expectedPages, cappedHost.asked.count { it.encodedPath == "/api/v1/friendships/111/following/" })
        } finally {
            cappedApp.close()
        }

        // Repeated cursor cycle (c1 -> c2 -> c1) stops immediately without re-fetching c1.
        val cycleHost = FakeHost(cookiesSettings("222")) { url ->
            if (url.encodedPath == "/api/v1/friendships/222/following/") {
                when (url.queryParameter("max_id")) {
                    null -> followingPage(listOf("p0" to "P0"), nextMaxId = "c1")
                    "c1" -> followingPage(listOf("p1" to "P1"), nextMaxId = "c2")
                    "c2" -> followingPage(listOf("p2" to "P2"), nextMaxId = "c1")
                    else -> XResponse(404, "{}")
                }
            } else {
                XResponse(404, "{}")
            }
        }
        val cycleApp = ThreadsApp(cycleHost, pacing = ThreadsPacing.NONE)
        try {
            val added = cycleApp.importFollows()
            assertEquals(3, added)
            val cursors = cycleHost.asked.filter { it.encodedPath == "/api/v1/friendships/222/following/" }.map { it.queryParameter("max_id") }
            assertEquals(listOf(null, "c1", "c2"), cursors)
        } finally {
            cycleApp.close()
        }
    }
}
