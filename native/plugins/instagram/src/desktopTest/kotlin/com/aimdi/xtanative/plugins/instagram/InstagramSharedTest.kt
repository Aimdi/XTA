package com.aimdi.xtanative.plugins.instagram

import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.instagram.InstagramAuthor
import com.aimdi.xtanative.networks.instagram.InstagramPost
import com.aimdi.xtanative.store.StoreDir
import com.aimdi.xtanative.store.saved.SavedContent
import com.aimdi.xtanative.store.settings.InstagramPrefs
import com.aimdi.xtanative.store.settings.Settings
import com.aimdi.xtanative.ui.plugins.FeedKinds
import com.aimdi.xtanative.ui.plugins.MediaItem
import com.aimdi.xtanative.ui.plugins.PluginHost
import com.aimdi.xtanative.ui.plugins.PluginSettings
import com.aimdi.xtanative.ui.plugins.TextRun
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl

/** Instagram in the app's Saved and its groups' feeds, as XTA keeps it. */
class InstagramSharedTest {
    private val author = InstagramAuthor(username = "NatGeo", fullName = "National Geographic", avatarUrl = "https://cdn/natgeo.jpg")
    private val carousel = InstagramPost(
        id = "1",
        shortcode = "ABC",
        caption = " A view ",
        createdAt = Instant.parse("2026-11-04T08:00:00Z"),
        author = author,
        likeCount = 42,
        carouselUrls = listOf("https://cdn/1.jpg", "https://cdn/2.jpg"),
    )

    @Test
    fun aPostIsKeptAsXtasLinkRecordOfItsPage() {
        val archive = InstagramShared.archive(carousel)
        assertEquals("instagram:https://www.instagram.com/p/ABC/", archive.id)
        assertEquals("NatGeo", archive.authorId)
        val kept = SavedContent.of(archive.content)
        assertEquals(SavedContent.Kind.LINK, kept.kind)
        assertEquals("instagram", kept.network)
        assertEquals(listOf("https://cdn/1.jpg", "https://cdn/2.jpg"), kept.photos.map { it.url })
        assertTrue(kept.matches("a view"))
    }

    @Test
    fun theSharedRowShowsTheSlidesAndAVideoByItsCoverOpeningOnTheSite() {
        val shown = InstagramShared.post(carousel)
        assertEquals("natgeo", shown.authorId, "what the group's member and the profile are named by")
        assertEquals(listOf(TextRun.Plain("A view")), shown.text)
        assertEquals(listOf("https://cdn/1.jpg", "https://cdn/2.jpg"), shown.media.map { it.imageUrl })
        assertEquals(42L, shown.likes)

        val reel = InstagramShared.post(carousel.copy(id = "2", shortcode = "R", isVideo = true, carouselUrls = emptyList(), coverUrl = "https://cdn/cover.jpg", caption = ""))
        val cover = reel.media.single()
        assertEquals(MediaItem.Kind.VIDEO, cover.kind)
        assertEquals("https://www.instagram.com/reel/R/", cover.webUrl)
        assertEquals(null, cover.videoUrl, "Instagram serves its videos to its own players alone")
        assertTrue(reel.text.isEmpty())
    }

    @Test
    fun sharedFeedCapsFetchesBySessionAndPrioritizesUnreadAccounts() = runBlocking {
        val asked = mutableListOf<String>()
        val http = object : XHttp {
            override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean): XResponse {
                if (url.encodedPath == "/") {
                    return XResponse(200, "<html></html>", mapOf("set-cookie" to listOf("csrftoken=abc; Path=/, mid=m1; Path=/")))
                }
                val username = url.queryParameter("username")!!
                synchronized(asked) { asked += username }
                val body = """{"data":{"user":{"id":"1","username":"$username","full_name":"$username","is_private":false,""" +
                    """"edge_owner_to_timeline_media":{"count":1,"page_info":{"has_next_page":false},"edges":[""" +
                    """{"node":{"id":"p_$username","shortcode":"SC$username","taken_at_timestamp":1700000000,""" +
                    """"display_url":"https://scontent.cdninstagram.com/$username.jpg","owner":{"username":"$username"}}}]}}},"status":"ok"}"""
                return XResponse(200, body)
            }
        }

        fun fakeHost(initialSettings: Settings): PluginHost {
            val dir = Files.createTempDirectory("ig-shared-test").toFile().apply { deleteOnExit() }
            val storeDir = StoreDir(dir)
            val settingsState = MutableStateFlow<Settings?>(initialSettings)
            val pluginSettings = PluginSettings("instagram", settingsState) { edit -> settingsState.value = edit(settingsState.value ?: Settings()) }
            val repairsState = MutableStateFlow<Map<String, String>>(emptyMap())
            return Proxy.newProxyInstance(PluginHost::class.java.classLoader, arrayOf(PluginHost::class.java)) { _, method, _ ->
                when (method.name) {
                    "getHttp" -> http
                    "getStore" -> storeDir
                    "getSettings" -> pluginSettings
                    "getRepairs" -> repairsState
                    else -> throw UnsupportedOperationException("Unexpected PluginHost call: ${method.name}")
                }
            } as PluginHost
        }

        // With a full session: capped at SESSION_FOLLOWS_PER_LOAD (10), prioritizing unread accounts on subsequent load
        val sessionCookies = "sessionid=s1; csrftoken=c1; ds_user_id=9; mid=m1; ig_did=d1"
        val sessionApp = InstagramApp(fakeHost(Settings().with(InstagramPrefs.cookies, sessionCookies)))
        try {
            val accounts = (1..15).map { "acct$it" }
            val posts = sessionApp.shared.posts(accounts, FeedKinds.ALL, force = true)
            assertEquals(InstagramApp.SESSION_FOLLOWS_PER_LOAD, asked.size, "signed-in shared feed must cap at SESSION_FOLLOWS_PER_LOAD")
            assertEquals(InstagramApp.SESSION_FOLLOWS_PER_LOAD, posts.size)

            val remaining = accounts.toSet() - asked.toSet()
            asked.clear()
            sessionApp.shared.posts(accounts, FeedKinds.ALL, force = false)
            assertEquals(remaining, asked.toSet(), "unread accounts must be prioritized first on the next shared feed load")
        } finally {
            sessionApp.close()
        }

        // Without a session (guest): capped at FOLLOWS_PER_LOAD (20)
        asked.clear()
        val guestApp = InstagramApp(fakeHost(Settings()))
        try {
            val accounts = (1..25).map { "guest$it" }
            guestApp.shared.posts(accounts, FeedKinds.ALL, force = true)
            assertEquals(InstagramApp.FOLLOWS_PER_LOAD, asked.size, "guest shared feed must cap at FOLLOWS_PER_LOAD")
        } finally {
            guestApp.close()
        }
    }
}
