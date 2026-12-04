package com.aimdi.xtanative.ui.feed

import com.aimdi.xtanative.data.Problem
import com.aimdi.xtanative.networks.NetworkFailure
import com.aimdi.xtanative.ui.plugins.problemOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

/**
 * The plugin side of one timeline: what it asks of the plugins ([asks]),
 * followed as plugins come and go, their switches turn and its groups
 * change, and read again whenever the timeline is refreshed. Its [posts]
 * are what the timeline places among X's ([FeedMix]); each plugin's last
 * answer is kept in [snapshots] for the next launch. The plugins make
 * their posts as the settings stood when asked (a cover over sensitive
 * media): when [drawnBy] changes they are asked again, from their caches.
 */
class MixedSources(
    scope: CoroutineScope,
    feeds: PluginFeeds,
    asks: Flow<Map<String, SourceAsk>>,
    problemOf: (Throwable) -> Problem = Problem::of,
    snapshots: SourceSnapshots = SourceSnapshots.None,
    drawnBy: Flow<Any?> = emptyFlow(),
) {
    val posts = PluginPosts(scope, feeds::posts, problemOf, snapshots)

    init {
        scope.launch { asks.distinctUntilChanged().collect { posts.load(it) } }
        scope.launch { drawnBy.distinctUntilChanged().drop(1).collect { refresh(force = false) } }
    }

    /** Every plugin read again, past its caches when [force] (a pull, the refresh button). */
    fun refresh(force: Boolean) = posts.load(posts.asked, force)

    /** The plugins whose last read failed, read again: the connection is back. */
    fun retryFailed() = posts.state.value.failed.keys.forEach(posts::retry)
}

/**
 * Why a plugin's read for a timeline failed, as its chip explains and
 * retries it: a throttle that says when it ends ([NetworkFailure.retryAt])
 * is rate-limited until then, so the chip waits that long and asks once;
 * anything else is what the plugins' own lists make of it ([problemOf]).
 */
fun sourceProblemOf(error: Throwable): Problem =
    (error as? NetworkFailure)?.takeIf { it.code == 429 }?.retryAt?.let { Problem.RateLimitedUntil(it.toEpochMilli()) } ?: problemOf(error)
