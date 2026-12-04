package com.aimdi.xtanative.plugins.instagram

import com.aimdi.xtanative.core.feed.MemberCache
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

class InstagramRotationTest {
    private fun keys(n: Int) = (1..n).map { "a$it" }

    @Test
    fun followsAfterTheTwentiethGetTheirTurnOnTheNextLoad() = runBlocking<Unit> {
        var now = 1_000_000L
        val cache = MemberCache<String>(dateOf = { null }, perMember = 12, clock = { now })
        val follows = keys(25)
        val asked = mutableListOf<String>()
        suspend fun load() = cache.merge(InstagramRotation.ordered(follows, emptySet(), cache::prioritize), forceRefresh = true, maxFetches = 20) { key ->
            synchronized(asked) { asked += key }
            listOf(key)
        }
        load()
        assertEquals(follows.take(20).toSet(), asked.toSet())
        asked.clear()
        now += 1_000L
        load()
        assertEquals(20, asked.size)
        assertEquals(follows.drop(20).toSet(), asked.toSet().intersect(follows.drop(20).toSet()), "the five never read come first")
        assertEquals(follows.drop(20).toSet() + follows.take(15).toSet(), asked.toSet())
    }

    @Test
    fun accountsThatFailedAreAskedFirst() {
        val ordered = InstagramRotation.ordered(listOf("a", "b", "c", "d"), setOf("c", "gone"), { it.reversed() })
        assertEquals(listOf("c", "d", "b", "a"), ordered)
    }
}
