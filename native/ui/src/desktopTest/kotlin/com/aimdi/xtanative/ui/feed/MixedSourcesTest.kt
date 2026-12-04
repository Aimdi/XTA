package com.aimdi.xtanative.ui.feed

import com.aimdi.xtanative.ui.plugins.NetworkPost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.Test
import kotlin.test.assertEquals

class MixedSourcesTest {
    private class Feeds : PluginFeeds {
        val asked = CopyOnWriteArrayList<Boolean>()
        override val ids: StateFlow<Set<String>> = MutableStateFlow(setOf("bluesky"))

        override suspend fun posts(id: String, ask: SourceAsk, force: Boolean): List<NetworkPost> {
            asked += force
            return emptyList()
        }
    }

    private suspend fun until(done: () -> Boolean) = withTimeout(10_000) { while (!done()) delay(10) }

    @Test
    fun aChangeInWhatThePostsAreDrawnByAsksThePluginsAgainFromTheirCaches(): Unit = runBlocking {
        val feeds = Feeds()
        val drawnBy = MutableStateFlow(true)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        MixedSources(scope, feeds, MutableStateFlow(mapOf("bluesky" to SourceAsk(followed = true))), drawnBy = drawnBy)
        until { feeds.asked.size == 1 }
        delay(100)
        assertEquals(1, feeds.asked.size, "what they are drawn by, as it first stands, asks nothing more")
        drawnBy.value = false
        until { feeds.asked.size == 2 }
        assertEquals(listOf(false, false), feeds.asked.toList(), "asked again, not past the caches")
        scope.cancel()
    }
}
