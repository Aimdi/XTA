package com.aimdi.xtanative.ui.post

import androidx.lifecycle.viewModelScope
import com.aimdi.xtanative.core.x.model.XPost
import com.aimdi.xtanative.core.x.model.XThread
import com.aimdi.xtanative.core.x.model.XTimelinePage
import com.aimdi.xtanative.core.x.model.XUser
import com.aimdi.xtanative.data.AppGraph
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

class PostViewModelTest {
    private fun thread(id: String) = XThread(id, listOf(XPost(id, XUser("1", "maya", "Maya"), null, "post $id")))

    private fun withGraph(test: suspend (AppGraph) -> Unit) = runBlocking {
        val dir = Files.createTempDirectory("thread-load").toFile()
        try {
            val graph = AppGraph(dir, flowOf(true), "test")
            withTimeout(10_000) { withContext(Dispatchers.Main) { test(graph) } }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun aFailedPullKeepsLaterRepliesOnScreenAndTheCachedFirstPageOnReopen() = withGraph { graph ->
        val calls = mutableListOf<String?>()
        val read: suspend (String?, ReplySort) -> XTimelinePage = { cursor, _ ->
            calls += cursor
            when (calls.size) {
                1 -> XTimelinePage(listOf(thread("1"), thread("2")), "next", null)
                2 -> XTimelinePage(listOf(thread("3")), null, null)
                else -> throw IOException("offline")
            }
        }
        val vm = PostViewModel(graph, "1", read)
        try {
            vm.ui.first { it.answered }
            vm.loadMore()
            vm.ui.first { it.replies.size == 2 }
            vm.load(bypassCache = true)
            assertEquals(listOf("2", "3"), vm.ui.first { it.problem != null }.replies.map { it.id })
        } finally {
            vm.viewModelScope.cancel()
        }
        val reopened = PostViewModel(graph, "1", read)
        try {
            val state = reopened.ui.first { !it.loading }
            assertNull(state.problem)
            assertEquals(listOf("2"), state.replies.map { it.id })
            assertEquals("next", state.cursor)
            assertEquals(listOf(null, "next", null), calls)
        } finally {
            reopened.viewModelScope.cancel()
        }
    }

    @Test
    fun retryAfterShowAdditionalRepliesAsksForThatSamePage() = withGraph { graph ->
        val calls = mutableListOf<String?>()
        val vm = PostViewModel(graph, "1") { cursor, _ ->
            calls += cursor
            when (calls.size) {
                1 -> XTimelinePage(listOf(thread("1"), thread("2")), null, null, showMoreCursor = "extra")
                2 -> throw IOException("offline")
                else -> XTimelinePage(listOf(thread("3")), null, null)
            }
        }
        try {
            vm.ui.first { it.answered }
            vm.showMoreReplies()
            assertEquals("extra", vm.ui.first { it.moreProblem != null }.cursor)
            vm.loadMore()
            assertEquals(listOf("2", "3"), vm.ui.first { it.replies.size == 2 }.replies.map { it.id })
            assertEquals(listOf(null, "extra", "extra"), calls)
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test
    fun aPullSupersedesPagingOnceAndClearsItsSpinner() = withGraph { graph ->
        val calls = mutableListOf<String?>()
        val release = CompletableDeferred<Unit>()
        val vm = PostViewModel(graph, "1") { cursor, _ ->
            calls += cursor
            if (cursor != null) awaitCancellation()
            if (calls.size > 1) release.await()
            XTimelinePage(listOf(thread("1")), "next", null)
        }
        try {
            vm.ui.first { it.answered }
            vm.loadMore()
            vm.ui.first { it.loadingMore }
            repeat(3) { vm.load(bypassCache = true) }
            release.complete(Unit)
            assertFalse(vm.ui.first { !it.loading }.loadingMore)
            assertEquals(listOf(null, "next", null), calls)
        } finally {
            vm.viewModelScope.cancel()
        }
    }
}
