package com.aimdi.xtanative.data

import com.aimdi.xtanative.core.session.Session
import com.aimdi.xtanative.store.follows.FollowsCache
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull

/**
 * Keeps the remembered Following lists ([FollowsCache]) to the accounts the
 * reader follows: they are filled only for followed accounts, by their
 * Following page and a group's Discover, and read only for them, by
 * "Followed by". Leaving a group keeps an account followed, so its list
 * stays; unfollowing it lets the list go.
 */
internal object FollowsUpkeep {
    /** The accounts [before] followed and [now] does not. */
    fun unfollowed(before: Session, now: Session): Set<String> =
        before.following.mapTo(HashSet()) { it.id } - now.following.mapTo(HashSet()) { it.id }

    /** Forgets in [follows] each account [sessions] stops following while the app runs; null is a session not read yet. */
    suspend fun forgetUnfollowed(sessions: Flow<Session?>, follows: FollowsCache) {
        var before: Session? = null
        sessions.filterNotNull().collect { now ->
            before?.let { follows.forget(unfollowed(it, now)) }
            before = now
        }
    }
}
