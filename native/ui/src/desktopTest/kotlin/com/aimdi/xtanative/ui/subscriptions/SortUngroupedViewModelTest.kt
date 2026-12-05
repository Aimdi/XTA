package com.aimdi.xtanative.ui.subscriptions

import androidx.lifecycle.viewModelScope
import com.aimdi.xtanative.core.backup.FollowGroup
import com.aimdi.xtanative.core.backup.FollowedAccount
import com.aimdi.xtanative.core.session.Session
import com.aimdi.xtanative.data.AppGraph
import com.aimdi.xtanative.store.backup.NetworkAccount
import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout

/** Sort ungrouped's plan: a read that fails ends the spinner with Retry, and Retry plans again. */
class SortUngroupedViewModelTest {
    /** The plugins' follows, failing while [failing] is set. */
    private class Follows : PluginFollows {
        var failing = true

        override val rows: Flow<List<SubscriptionRow>> = flowOf(emptyList())

        override suspend fun current(): List<SubscriptionRow> = if (failing) throw IOException("unreadable") else emptyList()

        override suspend fun unfollow(row: SubscriptionRow): (suspend () -> Boolean)? = null

        override fun open(row: SubscriptionRow) {}

        override suspend fun accounts(): List<NetworkAccount> = emptyList()
    }

    @Test
    fun aFailedReadOffersRetryAndRetryPlansAgain() = runBlocking {
        val dir = Files.createTempDirectory("sort").toFile()
        try {
            val graph = AppGraph(dir, flowOf(true), "test")
            graph.sessions.update {
                Session(
                    following = listOf(FollowedAccount("1", "maya", "Maya", null, verified = false, inFeed = true, followedAt = 1)),
                    groups = listOf(FollowGroup("g1", "Friends", emptyList())),
                )
            }
            val follows = Follows()
            val vm = SortUngroupedViewModel(graph, follows)
            val failed = withTimeout(10_000) { vm.ui.first { !it.loading } }
            assertTrue(failed.planFailed, "not an endless spinner")
            assertTrue(failed.plan.isEmpty)
            assertNull(vm.apply(), "nothing to apply without a plan")

            follows.failing = false
            vm.plan()
            val planned = withTimeout(10_000) { vm.ui.first { !it.loading && !it.planFailed } }
            assertFalse(planned.planFailed)
            assertTrue("1" in planned.handles, "Maya, in no group, is planned")
            vm.viewModelScope.cancel()
        } finally {
            dir.deleteRecursively()
        }
    }
}
