package com.aimdi.xtanative.plugins.threads

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.networks.threads.ThreadsDiscovery
import com.aimdi.xtanative.networks.threads.ThreadsFailure
import com.aimdi.xtanative.networks.threads.ThreadsForYouState
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.LoadingRow
import com.aimdi.xtanative.ui.plugins.EmptyPane
import com.aimdi.xtanative.ui.plugins.PluginFeedSkeleton
import com.aimdi.xtanative.ui.plugins.PluginFrame
import com.aimdi.xtanative.ui.plugins.PluginReadingColumn
import com.aimdi.xtanative.ui.plugins.RefreshesOn
import com.aimdi.xtanative.ui.plugins.ReportsReadingScroll
import com.aimdi.xtanative.ui.plugins.RetryMessage
import com.aimdi.xtanative.ui.plugins.RetryRow
import com.aimdi.xtanative.ui.plugins.ScrollsToTop
import com.aimdi.xtanative.ui.plugins.currentLanguage
import com.aimdi.xtanative.ui.plugins.pluginString
import com.aimdi.xtanative.ui.post.PostIcons
import java.time.Instant
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Threads' own recommended feed (the For you section): the pasted session's
 * timeline, or without one what threads.com shows a logged-out browser, said
 * so above it. It is painted where the reader left it, reads more as they
 * near its end, and a pull, F5 or the desktop's refresh reads it anew. Meta
 * showing a guest nothing, refusing for now, or not answering each has its
 * own words. A signed-in reader who scrolls to the people row is shown
 * Threads' suggestions for them there, read with their account once a
 * visit ([ThreadsSuggestedPeople]). Nothing here is liked, followed or reported
 * as seen on Threads.
 */
@Composable
internal fun ThreadsForYouPane(app: ThreadsApp, frame: PluginFrame) {
    val restored by produceState(false, app) {
        app.restoreForYou()
        value = true
    }
    if (!restored) {
        PluginFeedSkeleton()
        return
    }
    val state by app.forYou.state.collectAsState()
    LaunchedEffect(app) { app.suggestions.visit() }
    LaunchedEffect(app) {
        if (ThreadsForYouKept.readsOnOpen(app.forYou.state.value, app.forYouPlace, System.currentTimeMillis())) app.refreshForYou()
    }
    RefreshesOn(frame.refresh) { app.refreshForYou() }
    val problem = state.problem
    when {
        state.posts.isNotEmpty() -> ForYouList(app, frame, state)
        state.throttledUntil != null -> ForYouMessage(app, frame, state) { RateLimited(state.throttledUntil) }
        problem != null -> ForYouMessage(app, frame, state) { RetryMessage(pluginString(ThreadsFailures.forYou(problem)), onRetry = app::refreshForYou) }
        state.needsSignIn -> ForYouMessage(app, frame, state) { NeedsSignIn(app) }
        !state.loaded -> PluginFeedSkeleton()
        else -> ForYouMessage(app, frame, state) { EmptyPane(PostIcons.Sparkle, pluginString(Strings.no_posts)) }
    }
}

/** The posts, with what stands above and under them; the list opens where the reader stopped and tells where they are now. */
@Composable
private fun ForYouList(app: ThreadsApp, frame: PluginFrame, read: ThreadsForYouState) {
    val followed by app.accounts.state.collectAsState()
    val options by app.options.collectAsState()
    var content by rememberSaveable { mutableStateOf(ThreadsFeedContent.ALL) }
    var filtering by remember { mutableStateOf(false) }
    val unmuted = remember(read, options) { options.unmuted(read.posts) }
    val filteredPosts = remember(unmuted, content) {
        if (content == ThreadsFeedContent.ALL) unmuted else ThreadsFeedOptions(content = content).shown(unmuted)
    }
    val state = remember(read, filteredPosts) { read.copy(posts = filteredPosts) }
    val followedTopics by app.topics.state.collectAsState()
    val people = remember(state.posts, followed) { ThreadsDiscovery.peopleToFollow(state.posts, { ThreadsAccounts.follows(followed, it) }) }
    val topics = remember(state.posts, followedTopics) { app.discoveredTopics() }
    val suggests = remember(state.readAt, state.source) { app.suggestions.mayAsk() }
    val rows = remember(state, people, topics, suggests) { ThreadsForYouRow.of(state, people, topics, suggests) }
    val list = rememberLazyListState(
        initialFirstVisibleItemIndex = remember { ThreadsForYouRow.indexOf(rows, app.forYouPlace) ?: 0 },
        initialFirstVisibleItemScrollOffset = remember { app.forYouPlace.offset.takeIf { ThreadsForYouRow.indexOf(rows, app.forYouPlace) != null } ?: 0 },
    )
    ScrollsToTop(list, frame.toTop)
    KeepsPlace(list, app::keepForYouPlace)
    ReadsMoreNearTheEnd(app, list, rows.size)
    StartsAnewAtTheTop(list, state.readAt)
    AsksSuggestionsWhenReached(app, list, hasRow = rows.any { it is ThreadsForYouRow.People })
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f)) { ContentFilterStrip(content) { content = it } }
            val mutedCount = listOf(options.activeMutedWords().isNotEmpty(), options.mutedAccounts.isNotEmpty()).count { it }
            IconTip(pluginString(Strings.filters)) {
                IconButton(onClick = { filtering = true }) {
                    BadgedBox(badge = { if (mutedCount > 0) Badge { Text("$mutedCount") } }) {
                        Icon(PostIcons.Tune, contentDescription = pluginString(Strings.filters), modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        if (filteredPosts.isEmpty()) {
            ForYouRefreshable(app, frame, state, list) {
                item(key = "filtered") {
                    EmptyPane(PostIcons.Tune, pluginString(Strings.empty_filter)) {
                        if (content != ThreadsFeedContent.ALL) {
                            TextButton(onClick = { content = ThreadsFeedContent.ALL }) {
                                Icon(Icons.Filled.Clear, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(pluginString(Strings.reset_filters), modifier = Modifier.padding(start = 8.dp))
                            }
                        } else {
                            TextButton(onClick = { filtering = true }) {
                                Icon(PostIcons.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text(pluginString(Strings.filters), modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
            }
        } else {
            ForYouRefreshable(app, frame, state, list) {
                items(rows, key = { it.key }, contentType = { it::class }) { row ->
                    when (row) {
                        is ThreadsForYouRow.SessionNotice -> SessionNotice(app, row.problem)
                        ThreadsForYouRow.PublicNote -> NoteText(pluginString(Strings.for_you_public), Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
                        is ThreadsForYouRow.Post -> ThreadsPostCard(app, row.post)
                        is ThreadsForYouRow.People -> ForYouPeople(app, row.people)
                        is ThreadsForYouRow.Topics -> TopicStrip(app, row.topics)
                        ThreadsForYouRow.LoadingMore -> LoadingRow()
                        is ThreadsForYouRow.MoreProblem -> RetryRow(pluginString(ThreadsFailures.forYou(row.problem)), onRetry = app::retryMoreForYou)
                        ThreadsForYouRow.End -> NoteText(pluginString(Strings.for_you_end), Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 28.dp))
                    }
                }
            }
        }
    }
    if (filtering) FilterSheet(app, onDismiss = { filtering = false }, mutedOnly = true)
}


/** Asks for the next page once the reader is within a few rows of the end. */
@Composable
private fun ReadsMoreNearTheEnd(app: ThreadsApp, list: LazyListState, rows: Int) {
    LaunchedEffect(app, list, rows) {
        snapshotFlow { (list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) >= rows - MORE_WITHIN }
            .distinctUntilChanged()
            .collect { near -> if (near) app.moreForYou() }
    }
}

private const val MORE_WITHIN = 4

/** A feed read anew is another selection: it starts at its top. The one restored, or first read, stays where it opened. */
@Composable
private fun StartsAnewAtTheTop(list: LazyListState, readAt: Instant?) {
    val first = remember { readAt }
    LaunchedEffect(readAt) {
        if (readAt != first) list.scrollToItem(0)
    }
}

/** The public page stands in for the session's own: why, and the way to the settings. */
@Composable
private fun SessionNotice(app: ThreadsApp, problem: ThreadsFailure) {
    val words = if (problem == ThreadsFailure.UNAUTHORIZED) Strings.error_unauthorized else Strings.session_parked
    ListItem(
        leadingContent = { Icon(ThreadsIcons.PauseCircle, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
        headlineContent = { Text(pluginString(words), style = MaterialTheme.typography.bodyMedium) },
        supportingContent = { Text(pluginString(Strings.for_you_public)) },
        trailingContent = {
            TextButton(onClick = { app.host.openSettings() }) { Text(pluginString(Strings.settings)) }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}

/** Meta is refusing for now: said so, with the time it named, and no button that would ask again before it. */
@Composable
private fun RateLimited(until: Instant?) {
    val language = currentLanguage()
    val time = remember(until, language) { until?.let { ThreadsFailures.time(it, language) } }
    EmptyPane(ThreadsIcons.PauseCircle, pluginString(Strings.error_throttled), detail = time?.let { pluginString(Strings.retry_after, it) })
}

/** Meta showed a guest no For you page: where a session goes, and a way to ask again. */
@Composable
private fun NeedsSignIn(app: ThreadsApp) {
    EmptyPane(ThreadsIcons.Mark, pluginString(Strings.for_you_sign_in), detail = pluginString(Strings.for_you_sign_in_detail)) {
        Button(onClick = { app.host.openSettings() }) {
            Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(pluginString(Strings.settings), modifier = Modifier.padding(start = 8.dp))
        }
        TextButton(onClick = app::refreshForYou) {
            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(pluginString(Strings.retry), modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** A message in place of the feed, on a list of its own so that it can still be pulled to ask again. */
@Composable
private fun ForYouMessage(app: ThreadsApp, frame: PluginFrame, state: ThreadsForYouState, content: @Composable () -> Unit) {
    val list = rememberLazyListState()
    ReportsReadingScroll(list)
    ForYouRefreshable(app, frame, state, list) { item(key = "message") { content() } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ForYouRefreshable(app: ThreadsApp, frame: PluginFrame, state: ThreadsForYouState, list: LazyListState, content: LazyListScope.() -> Unit) {
    PullToRefreshBox(isRefreshing = state.loading && (state.loaded || state.posts.isNotEmpty()), onRefresh = app::refreshForYou, modifier = Modifier.fillMaxSize()) {
        PluginReadingColumn(frame.padding, list) { column -> LazyColumn(state = list, modifier = Modifier.fillMaxSize(), content = content, contentPadding = column) }
    }
}
