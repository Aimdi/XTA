package com.aimdi.xtanative.ui.feed

import com.aimdi.xtanative.core.feed.ChunkConcurrency
import com.aimdi.xtanative.core.x.XEndpoints
import com.aimdi.xtanative.data.AppGraph

/**
 * How many of its searches a feed sends at once: about two per working X
 * account left on for the feeds, as XTA sizes it (feed_chunk_concurrency.dart),
 * excluding resting or search-limited accounts.
 */
fun AppGraph.feedConcurrency(): Int {
    val now = System.currentTimeMillis()
    val searchPath = client.endpoints.url(XEndpoints.SEARCH, emptyMap()).encodedPath
    return ChunkConcurrency.forAccounts(
        ChunkConcurrency.usableAccounts(
            accounts = sessions.state.value?.accounts.orEmpty(),
            disabledIds = accountsOff,
            broken = { accountHealth.read(it.id).resting(now) },
            searchLimited = { client.rateLimits.isLimited(it.id, searchPath, now) },
        ),
    )
}
