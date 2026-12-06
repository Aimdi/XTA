package com.aimdi.xtanative.data

import com.aimdi.xtanative.core.backup.FollowGroup
import com.aimdi.xtanative.core.backup.FollowedAccount
import com.aimdi.xtanative.core.session.Session
import com.aimdi.xtanative.store.StoreDir
import com.aimdi.xtanative.store.follows.FollowsCache
import com.aimdi.xtanative.store.follows.KnownFollow
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking

/** The remembered Following lists follow the reader's follows: an unfollowed account's list goes, a group change keeps it. */
class FollowsUpkeepTest {
    private fun account(id: String) = FollowedAccount(id, "h$id", "Name $id", null, verified = false, inFeed = true, followedAt = 1)

    private fun following(vararg ids: String) = Session(following = ids.map(::account))

    @Test
    fun anUnfollowedAccountIsTheOnlyOneForgotten() = runBlocking {
        val cache = FollowsCache(StoreDir(Files.createTempDirectory("follows-upkeep").toFile()))
        listOf("a", "b", "c").forEach { cache.remember(it, listOf(KnownFollow("p$it", "p", "P"))) }
        val grouped = following("a", "b", "c").copy(groups = listOf(FollowGroup("g", "G", listOf("a", "b"))))
        FollowsUpkeep.forgetUnfollowed(flowOf(null, grouped, following("a", "b", "c"), following("a", "c")), cache)
        assertEquals(setOf("a", "c"), cache.remembered().keys)
    }

    @Test
    fun theFirstSessionReadForgetsNothing() = runBlocking {
        val cache = FollowsCache(StoreDir(Files.createTempDirectory("follows-upkeep").toFile()))
        cache.remember("a", emptyList())
        FollowsUpkeep.forgetUnfollowed(flowOf(null, Session()), cache)
        assertEquals(setOf("a"), cache.remembered().keys)
        assertEquals(setOf("b"), FollowsUpkeep.unfollowed(following("a", "b"), following("a", "z")))
    }
}
