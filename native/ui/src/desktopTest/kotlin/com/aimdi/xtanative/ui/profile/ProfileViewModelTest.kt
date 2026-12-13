package com.aimdi.xtanative.ui.profile

import androidx.lifecycle.viewModelScope
import com.aimdi.xtanative.core.x.model.XMedia
import com.aimdi.xtanative.core.x.model.XPost
import com.aimdi.xtanative.core.x.model.XThread
import com.aimdi.xtanative.core.x.model.XTimelinePage
import com.aimdi.xtanative.core.x.model.XUser
import com.aimdi.xtanative.data.AppGraph
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** The profile view model with X stood in for: a late answer, a kept page, a failed read and a closed screen. */
class ProfileViewModelTest {
    private val maya = XUser("1", "maya", "Maya")
    private val sam = XUser("2", "sam", "Sam")
    private val at = Instant.parse("2026-11-01T00:00:00Z")

    private fun thread(id: String, user: XUser = maya) =
        XThread(id, listOf(XPost(id, user, at, "post $id")))

    private fun page(vararg ids: String, user: XUser = maya, next: String? = null) =
        XTimelinePage(ids.map { thread(it, user) }, next, null)

    /** The reads the test sets: the profile, the posts page, and the rest empty. */
    private class Reads : ProfileReads {
        @Volatile
        var profileAnswer: suspend (String) -> Pair<XUser, List<String>> = { error("no profile") }

        @Volatile
        var postsAnswer: suspend (String, String?) -> XTimelinePage = { _, _ -> XTimelinePage(emptyList(), null, null) }

        @Volatile
        var repliesAnswer: suspend (String, String?) -> XTimelinePage = { _, _ -> XTimelinePage(emptyList(), null, null) }

        @Volatile
        var mediaAnswer: suspend (String, String?) -> XTimelinePage = { _, _ -> XTimelinePage(emptyList(), null, null) }

        override suspend fun profile(screenName: String) = profileAnswer(screenName)
        override suspend fun profileById(userId: String) = profileAnswer(userId)
        override suspend fun userPosts(userId: String, cursor: String?) = postsAnswer(userId, cursor)
        override suspend fun userReposts(userId: String, cursor: String?) = XTimelinePage(emptyList(), null, null)
        override suspend fun userReplies(userId: String, cursor: String?) = repliesAnswer(userId, cursor)
        override suspend fun userMedia(userId: String, cursor: String?) = mediaAnswer(userId, cursor)
    }

    private fun withGraph(test: suspend (AppGraph, File) -> Unit) = runBlocking {
        val dir = Files.createTempDirectory("profile-vm").toFile()
        try {
            test(AppGraph(dir, flowOf(true), "test"), dir)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun aProfileThatAnswersLateCannotReplaceANewerOne() = withGraph { graph, _ ->
        val gate = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val reads = Reads().apply {
            profileAnswer = {
                if (calls.incrementAndGet() == 1) {
                    gate.await()
                    sam to emptyList()
                } else {
                    maya to emptyList()
                }
            }
        }
        val vm = ProfileViewModel(graph, "maya", reads = reads)
        withTimeout(10_000) { while (calls.get() < 1) delay(10) }

        vm.refresh()
        withTimeout(10_000) { vm.ui.first { it.user?.id == maya.id } }

        gate.complete(Unit)
        delay(300)
        assertEquals(maya.id, vm.ui.value.user?.id, "the late answer to the first load changed nothing")
        vm.viewModelScope.cancel()
    }

    @Test
    fun repeatedPullsWhileAProfileRefreshIsPendingShareOneRead() = withGraph { graph, _ ->
        val gate = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val reads = Reads().apply {
            profileAnswer = {
                if (calls.incrementAndGet() > 1) gate.await()
                maya to emptyList()
            }
            postsAnswer = { _, _ -> page("7") }
        }
        val vm = ProfileViewModel(graph, "maya", reads = reads)
        try {
            withTimeout(10_000) { vm.ui.first { it.of(ProfileTab.POSTS).loaded } }
            repeat(3) { vm.refresh() }
            gate.complete(Unit)
            withTimeout(10_000) { vm.ui.first { !it.refreshing && it.of(ProfileTab.POSTS).loaded } }
            assertEquals(2, calls.get())
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun aProfileKeptOnTheDeviceShowsWhenTheNetworkFails() = withGraph { graph, _ ->
        graph.keptProfiles.remember(maya, emptyList())
        val reads = Reads().apply { profileAnswer = { throw IOException("offline") } }

        val vm = ProfileViewModel(graph, "maya", reads = reads)
        val ui = withTimeout(10_000) { vm.ui.first { it.user != null && it.problem != null } }

        assertEquals(maya.id, ui.user?.id)
        vm.viewModelScope.cancel()
    }

    @Test
    fun aTabReadThatFailsFallsBackToThePageKeptOnTheDevice() = withGraph { graph, _ ->
        val calls = AtomicInteger()
        val reads = Reads().apply {
            profileAnswer = { maya to emptyList() }
            postsAnswer = { _, _ ->
                if (calls.incrementAndGet() == 1) page("7") else throw IOException("offline")
            }
        }
        val vm = ProfileViewModel(graph, "maya", reads = reads)
        withTimeout(10_000) {
            vm.ui.first { it.tabs[ProfileTab.POSTS]?.threads?.any { thread -> thread.id == "7" } == true }
        }

        vm.refresh()
        val ui = withTimeout(10_000) {
            vm.ui.first {
                it.tabs[ProfileTab.POSTS]?.threads?.any { thread -> thread.id == "7" } == true &&
                    !it.loading && it.tabs[ProfileTab.POSTS]?.problem == null
            }
        }

        assertEquals(listOf("7"), ui.tabs.getValue(ProfileTab.POSTS).threads.map { it.id })
        vm.viewModelScope.cancel()
    }

    @Test
    fun closingAStalledProfilePermitsAnotherToLoad() = withGraph { graph, _ ->
        val gate = CompletableDeferred<Unit>()
        val stalled = Reads().apply { profileAnswer = { gate.await(); sam to emptyList() } }
        val first = ProfileViewModel(graph, "maya", reads = stalled)
        delay(100)
        first.viewModelScope.cancel()

        val second = ProfileViewModel(graph, "maya", reads = Reads().apply { profileAnswer = { maya to emptyList() } })
        withTimeout(10_000) { second.ui.first { it.user?.id == maya.id } }
        second.viewModelScope.cancel()
        gate.cancel()
    }

    @Test
    fun aFailedLoadMoreOnPostsSurfacesTheProblemAndRetriesCleanly() = withGraph { graph, _ ->
        val failSecond = AtomicBoolean(true)
        val reads = Reads().apply {
            profileAnswer = { maya to emptyList() }
            postsAnswer = { _, cursor ->
                when (cursor) {
                    null -> page("10", next = "c2")
                    "c2" -> if (failSecond.get()) throw IOException("transient") else page("9", next = null)
                    else -> page()
                }
            }
        }
        val vm = ProfileViewModel(graph, "maya", reads = reads)
        withTimeout(10_000) { vm.ui.first { it.of(ProfileTab.POSTS).loaded } }

        vm.loadMore()
        val failed = withTimeout(10_000) { vm.ui.first { it.of(ProfileTab.POSTS).moreProblem != null } }
        assertNotNull(failed.of(ProfileTab.POSTS).moreProblem, "loadMore failure on Posts (All) must surface")

        failSecond.set(false)
        vm.loadMore()
        val recovered = withTimeout(10_000) { vm.ui.first { it.of(ProfileTab.POSTS).threads.map(XThread::id) == listOf("10", "9") } }
        assertNull(recovered.of(ProfileTab.POSTS).moreProblem)
        assertFalse(recovered.of(ProfileTab.POSTS).hasMore)
        vm.viewModelScope.cancel()
    }

    @Test
    fun anOverlappingPageWithANewCursorDoesNotEndRepliesPagination() = withGraph { graph, _ ->
        val reads = Reads().apply {
            profileAnswer = { maya to emptyList() }
            repliesAnswer = { _, cursor ->
                when (cursor) {
                    null -> page("10", next = "c2")
                    "c2" -> page("10", next = "c3")
                    "c3" -> page("9", next = "c4")
                    else -> page()
                }
            }
        }
        val vm = ProfileViewModel(graph, "maya", openingTab = ProfileTab.REPLIES, reads = reads)
        withTimeout(10_000) { vm.ui.first { it.of(ProfileTab.REPLIES).loaded } }

        vm.loadMore()
        val ui = withTimeout(10_000) { vm.ui.first { it.of(ProfileTab.REPLIES).threads.map(XThread::id) == listOf("10", "9") } }
        assertTrue(ui.of(ProfileTab.REPLIES).hasMore)
        vm.viewModelScope.cancel()
    }

    @Test
    fun mediaTabRetriesAfterFailureAndPaginates() = withGraph { graph, _ ->
        fun photo(id: String) = XThread(
            id,
            listOf(XPost(id, maya, at, "photo $id", media = listOf(XMedia(XMedia.Kind.PHOTO, "https://pbs.twimg.com/media/$id.jpg", 800, 600)))),
        )
        val failFirst = AtomicBoolean(true)
        val reads = Reads().apply {
            profileAnswer = { maya to emptyList() }
            mediaAnswer = { _, cursor ->
                when (cursor) {
                    null -> if (failFirst.get()) throw IOException("transient") else XTimelinePage(listOf(photo("1")), bottomCursor = "m2", topCursor = null)
                    "m2" -> XTimelinePage(listOf(photo("2")), bottomCursor = null, topCursor = null)
                    else -> page()
                }
            }
        }
        val vm = ProfileViewModel(graph, "maya", reads = reads)
        withTimeout(10_000) { vm.ui.first { it.complete } }

        vm.select(ProfileTab.MEDIA)
        val failed = withTimeout(10_000) { vm.ui.first { it.of(ProfileTab.MEDIA).problem != null } }
        assertFalse(failed.of(ProfileTab.MEDIA).loaded)

        failFirst.set(false)
        vm.select(ProfileTab.MEDIA)
        val loaded = withTimeout(10_000) { vm.ui.first { it.of(ProfileTab.MEDIA).loaded } }
        assertEquals(listOf("1"), loaded.of(ProfileTab.MEDIA).tiles.map { it.post.id })
        assertTrue(loaded.of(ProfileTab.MEDIA).hasMore)

        vm.loadMore()
        val more = withTimeout(10_000) { vm.ui.first { it.of(ProfileTab.MEDIA).tiles.size == 2 } }
        assertEquals(listOf("1", "2"), more.of(ProfileTab.MEDIA).tiles.map { it.post.id })
        assertFalse(more.of(ProfileTab.MEDIA).hasMore)
        vm.viewModelScope.cancel()
    }

    @Test
    fun togglingMediaFiltersReusesCachedUserMediaPageWithoutRefetching() = withGraph { graph, _ ->
        val photo = XThread(
            "1",
            listOf(XPost("1", maya, at, "photo", media = listOf(XMedia(XMedia.Kind.PHOTO, "https://pbs.twimg.com/media/1.jpg", 800, 600)))),
        )
        val video = XThread(
            "2",
            listOf(XPost("2", maya, at, "video", media = listOf(XMedia(XMedia.Kind.VIDEO, "https://pbs.twimg.com/media/2.jpg", 800, 600)))),
        )
        val mediaCalls = AtomicInteger()
        val reads = Reads().apply {
            profileAnswer = { maya to emptyList() }
            mediaAnswer = { _, _ ->
                mediaCalls.incrementAndGet()
                XTimelinePage(listOf(photo, video), bottomCursor = null, topCursor = null)
            }
        }
        val vm = ProfileViewModel(graph, "maya", openingTab = ProfileTab.MEDIA, reads = reads)
        val all = withTimeout(10_000) { vm.ui.first { it.of(ProfileTab.MEDIA).loaded } }
        assertEquals(2, all.of(ProfileTab.MEDIA).tiles.size)
        assertEquals(1, mediaCalls.get())

        vm.selectMedia(MediaFilter.PHOTOS)
        val photos = withTimeout(10_000) { vm.ui.first { it.mediaFilter == MediaFilter.PHOTOS && it.of(ProfileTab.MEDIA).loaded } }
        assertEquals(listOf("1"), photos.of(ProfileTab.MEDIA).tiles.map { it.post.id })
        assertEquals(1, mediaCalls.get(), "switching to Photos reuses the cached media timeline")

        vm.selectMedia(MediaFilter.VIDEOS)
        val videos = withTimeout(10_000) { vm.ui.first { it.mediaFilter == MediaFilter.VIDEOS && it.of(ProfileTab.MEDIA).loaded } }
        assertEquals(listOf("2"), videos.of(ProfileTab.MEDIA).tiles.map { it.post.id })
        assertEquals(1, mediaCalls.get(), "switching to Videos reuses the cached media timeline")
        vm.viewModelScope.cancel()
    }
}
