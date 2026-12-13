package com.aimdi.xtanative.ui.group

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aimdi.xtanative.core.feed.CatchUpMessage
import com.aimdi.xtanative.core.feed.FeedPause
import com.aimdi.xtanative.core.x.model.XThread
import com.aimdi.xtanative.data.LocalGraph
import com.aimdi.xtanative.data.Problem
import com.aimdi.xtanative.ui.common.FeedSkeleton
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.LocalProblemActions
import com.aimdi.xtanative.ui.common.LocalReducedMotion
import com.aimdi.xtanative.ui.common.Motion
import com.aimdi.xtanative.ui.common.PostSkeleton
import com.aimdi.xtanative.ui.common.ProblemRow
import com.aimdi.xtanative.ui.common.ProblemView
import com.aimdi.xtanative.ui.common.ReadFailureNotice
import com.aimdi.xtanative.ui.common.ReadFailureSheet
import com.aimdi.xtanative.ui.common.ReadRetryButton
import com.aimdi.xtanative.ui.common.ReadSource
import com.aimdi.xtanative.ui.common.WithReadingColumn
import com.aimdi.xtanative.ui.common.dialogDefault
import com.aimdi.xtanative.ui.common.itemMotion
import com.aimdi.xtanative.ui.common.readFailureText
import com.aimdi.xtanative.ui.common.savedAtText
import com.aimdi.xtanative.ui.common.scrollToTop
import com.aimdi.xtanative.ui.feed.CaughtUpRows
import com.aimdi.xtanative.ui.feed.FeedLayout
import com.aimdi.xtanative.ui.feed.FeedMediaGrid
import com.aimdi.xtanative.ui.feed.FeedMix
import com.aimdi.xtanative.ui.feed.FeedThread
import com.aimdi.xtanative.ui.feed.FeedThreadRow
import com.aimdi.xtanative.ui.feed.MediaFoot
import com.aimdi.xtanative.ui.feed.NewPostsPill
import com.aimdi.xtanative.ui.feed.Placed
import com.aimdi.xtanative.ui.feed.PluginPostRow
import com.aimdi.xtanative.ui.feed.PluginPostsOnly
import com.aimdi.xtanative.ui.feed.SourceChips
import com.aimdi.xtanative.ui.feed.SourceLoadingHairline
import com.aimdi.xtanative.ui.feed.SourcedPost
import com.aimdi.xtanative.ui.feed.rememberFeedLayout
import com.aimdi.xtanative.ui.feed.rememberNearEnd
import com.aimdi.xtanative.ui.feed.rememberRunningPlugins
import com.aimdi.xtanative.ui.feed.threadsAround
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.close
import com.aimdi.xtanative.ui.generated.resources.groups_catch_up_end
import com.aimdi.xtanative.ui.generated.resources.groups_catch_up_incomplete
import com.aimdi.xtanative.ui.generated.resources.groups_catch_up_nothing_new
import com.aimdi.xtanative.ui.generated.resources.groups_catch_up_show_older
import com.aimdi.xtanative.ui.generated.resources.groups_caught_up
import com.aimdi.xtanative.ui.generated.resources.groups_feed_empty
import com.aimdi.xtanative.ui.generated.resources.groups_feed_issue
import com.aimdi.xtanative.ui.generated.resources.groups_feed_unrelated
import com.aimdi.xtanative.ui.generated.resources.groups_more_info
import com.aimdi.xtanative.ui.generated.resources.groups_never_show_again
import com.aimdi.xtanative.ui.generated.resources.groups_no_members
import com.aimdi.xtanative.ui.generated.resources.groups_retry
import com.aimdi.xtanative.ui.generated.resources.groups_some_not_loaded
import com.aimdi.xtanative.ui.generated.resources.groups_zen_end
import com.aimdi.xtanative.ui.generated.resources.groups_zen_load_more
import com.aimdi.xtanative.ui.generated.resources.pattern_label_value
import com.aimdi.xtanative.ui.generated.resources.problem_more_info
import com.aimdi.xtanative.ui.generated.resources.problem_unable_to_load_the_next_page_of_tweets
import com.aimdi.xtanative.ui.generated.resources.signin_add_account
import com.aimdi.xtanative.ui.generated.resources.unable_to_load_the_group
import com.aimdi.xtanative.ui.media.LocalInlinePlayer
import com.aimdi.xtanative.ui.media.rememberInlinePlayer
import com.aimdi.xtanative.ui.plugins.ScrollsToTop
import com.aimdi.xtanative.ui.plugins.XtaPlugin
import com.aimdi.xtanative.ui.pluginstore.LocalPlugins
import com.aimdi.xtanative.ui.post.PostActions
import com.aimdi.xtanative.ui.subscriptions.GroupIcons
import java.time.Instant
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** The link XTA gives for the unrelated-posts bug. */
private const val UNRELATED_INFO = "https://github.com/Teskann/QuaX/issues/26"

/** The key a group feed's view model is kept under: the group's id, or the Following feed's for null. */
fun groupFeedKey(groupId: String?, mediaOnly: Boolean = false): String {
    val base = if (groupId == null) "following-feed" else "group-feed-$groupId"
    return if (mediaOnly) "media-$base" else base
}

/** The view model of [groupId]'s feed, the Following feed's for null, with the plugins' posts it mixes in. */
@Composable
fun groupFeedViewModel(groupId: String?, skipPlugins: Boolean = false, mediaOnly: Boolean = false): GroupFeedViewModel {
    val graph = LocalGraph.current
    val feeds = LocalPlugins.current.feeds
    return viewModel(key = groupFeedKey(groupId, mediaOnly)) { GroupFeedViewModel(graph, groupId, feeds, skipPlugins = skipPlugins || mediaOnly, mediaOnly = mediaOnly) }
}

/**
 * A group feed under its bar (_feed.dart's SubscriptionGroupFeed): the posts
 * with the divider where the reader left off, catch-up mode's and zen mode's
 * ends, the batches' progress with a retry of those that failed, the
 * unrelated-posts pill, the plugins' posts among X's, and the empty
 * group's and empty feed's words; with [mediaOnly], its media alone
 * (group_media_page.dart). Every group feed is drawn so: a group's screen,
 * Home's Following, a page of the bar and the deck's columns. [toTop] grows
 * when the reader asks for the top; a deck column leaves out the threads
 * [keep] does not keep ([ShapedFeed]). Without [keepsPlace] (the wall, a
 * deck column of media, whose [list] is never on view) the feed's kept
 * place and its "at the top" are left as the list read keeps them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupFeedBody(
    feed: GroupFeedUi,
    vm: GroupFeedViewModel,
    actions: PostActions,
    list: LazyListState,
    contentPadding: PaddingValues,
    mediaOnly: Boolean,
    toTop: Int = 0,
    keep: ((XThread) -> Boolean)? = null,
    keepsPlace: Boolean = true,
) {
    com.aimdi.xtanative.ui.StartSteps.reached("group feed")
    // Also for the place kept as the feed goes, which maps back to the feed's own threads.
    val shaped by rememberUpdatedState(remember(feed, keep) { ShapedFeed.of(feed, keep) })
    val state = shaped.state
    val plugin by vm.plugin.collectAsStateWithLifecycle()
    val plugins = rememberRunningPlugins()
    val media = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val reduced = LocalReducedMotion.current
    val run = state.run
    val leading = if (run.stale != null && run.shown.threads.isNotEmpty()) 1 else 0
    // The list's rows, the stale notice and the caught-up divider among the threads, as they are now: also for the place kept as the feed goes.
    val rows by rememberUpdatedState(CaughtUpRows.of(run.divider, run.shown.threads.size, leading))
    ScrollsToTop(toTop) { (if (mediaOnly) media else list).scrollToTop(reduced) }
    LaunchedEffect(run.jump) {
        val jump = run.jump ?: return@LaunchedEffect
        val (row, offset) = if (jump.threadIndex == 0 && jump.offset == 0) 0 to 0 else rows.rowOf(jump.threadIndex, jump.offset)
        list.scrollToItem(row, offset)
        vm.jumped()
    }
    // Where the list is matters only where it is the one read: a list never shown would say "at the top" for good.
    LaunchedEffect(list, keepsPlace) {
        if (!keepsPlace) return@LaunchedEffect
        snapshotFlow { list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset <= 8 }.distinctUntilChanged().collect { vm.atTop(it) }
    }
    val keepPlace = {
        val (thread, offset) = rows.threadOf(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset, list.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 0)
        vm.keepPlace(shaped.original(thread), offset)
    }
    val keeps by rememberUpdatedState(keepsPlace)
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { if (keeps) keepPlace() else vm.keepFeed() }
    DisposableEffect(Unit) { onDispose { if (keeps) keepPlace() else vm.keepFeed() } }
    val inline = rememberInlinePlayer()
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { inline?.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { inline?.resume() }

    // The list the reader scrolls: what floats over its first post shows only while they are at it.
    val scrolledList = if (mediaOnly) media else list
    val atTop by remember(scrolledList) { derivedStateOf { scrolledList.firstVisibleItemIndex == 0 && scrolledList.firstVisibleItemScrollOffset <= 8 } }
    LaunchedEffect(atTop) { if (!atTop) vm.leftTop() }

    val buckets = remember(run.shown.threads, plugin.shown) { FeedMix.place(run.shown.threads, plugin.shown) }
    val problem = run.problem
    val threads = run.shown.threads
    val shows = when {
        state.missing -> FeedShows.MISSING
        // A group is empty when it has nothing from any network: the Following feed may have the plugins' alone.
        state.loaded && state.memberCount == 0 && plugin.shown.isEmpty() && !plugin.loading -> FeedShows.NO_MEMBERS
        threads.isEmpty() && plugin.shown.isNotEmpty() -> FeedShows.PLUGIN_POSTS
        threads.isEmpty() && problem != null -> FeedShows.PROBLEM
        threads.isEmpty() && plugin.loading -> FeedShows.BONES
        threads.isEmpty() && run.answered && run.shown.pause == FeedPause.CAUGHT_UP -> FeedShows.CAUGHT_UP
        threads.isEmpty() && run.answered && !run.refreshing -> FeedShows.EMPTY
        threads.isEmpty() -> FeedShows.BONES
        mediaOnly -> FeedShows.MEDIA
        else -> FeedShows.POSTS
    }
    // The bones are the sign it loads: no spinner over them.
    PullToRefreshBox(isRefreshing = run.refreshing && shows != FeedShows.BONES, onRefresh = { vm.refresh() }, modifier = Modifier.fillMaxSize().readVisibility(vm::visible)) {
        when (shows) {
            FeedShows.MISSING -> ProblemView(Problem.Other, { vm.refresh() }, context = stringResource(Res.string.unable_to_load_the_group))
            FeedShows.NO_MEMBERS -> Whole { Message(stringResource(Res.string.groups_no_members)) }
            FeedShows.PLUGIN_POSTS -> PluginPostsOnly(plugin.shown, plugins, list, contentPadding, problem) { vm.refresh(plugins = false) }
            FeedShows.PROBLEM -> ProblemView(problem ?: Problem.Other, { vm.refresh() })
            FeedShows.BONES -> SkeletonPage(contentPadding)
            FeedShows.CAUGHT_UP -> Whole { CaughtUpCard(run.shown.catchUpMessage, run, vm) }
            FeedShows.EMPTY -> Whole { Message(stringResource(Res.string.groups_feed_empty)) }
            FeedShows.MEDIA -> FeedMediaGrid(
                threads,
                canLoadMore = run.shown.canLoadMore && run.moreProblem == null && !run.fromCache && !run.refreshing,
                foot = MediaFoot(run.loadingMore, run.moreProblem, onContinue = (vm::continuePastPause).takeIf { run.shown.stops.canContinue }) { vm.retryMore() },
                actions = actions,
                list = media,
                contentPadding = contentPadding,
                onMore = vm::loadMore,
                onGalleryMore = vm::loadMoreUnseen,
                updates = remember(vm) { vm.ui.map { it.run.shown.threads }.distinctUntilChanged() },
            )
            FeedShows.POSTS -> CompositionLocalProvider(LocalInlinePlayer provides inline) {
                // Kept while its parts are, so the list is not drawn again each time a plugin's progress changes.
                val mixed = remember(buckets, plugin.shown, plugins) { FeedPlugins(buckets, plugin.shown, plugins) }
                FeedList(state, vm, actions, list, contentPadding, mixed)
            }
        }
        val progress = state.progress
        if (progress.loading && progress.total > 0) {
            LinearProgressIndicator(progress = { progress.answered.toFloat() / progress.total }, modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter))
        }
        SourceLoadingHairline(plugin.loading, Modifier.align(Alignment.TopCenter))
        Column(Modifier.align(Alignment.TopCenter).padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AnimatedVisibility(state.unrelatedNotice, enter = Motion.popEnter(reduced), exit = Motion.popExit(reduced)) { UnrelatedPill(vm) }
            AnimatedVisibility(GroupFeedRules.offersRetryPill(progress, run, atTop), enter = Motion.popEnter(reduced), exit = Motion.popExit(reduced)) {
                PartialPill(run.partial.problem, vm::retryFailed, vm::dismissPartial)
            }
            // The count the pill said, while it goes once the posts are shown.
            val held = remember { intArrayOf(0) }
            if (plugin.newHeld > 0) held[0] = plugin.newHeld
            AnimatedVisibility(plugin.newHeld > 0, enter = Motion.popEnter(reduced), exit = Motion.popExit(reduced)) {
                NewPostsPill(held[0]) {
                    scope.launch { list.scrollToTop(reduced) }
                    vm.revealPlugins()
                }
            }
            SourceChips(plugin, plugins, onRetry = vm::retryPlugin, modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
}

/** The plugins' posts of a feed list: those placed above each thread ([buckets]), all of them, and who draws them. */
private class FeedPlugins(val buckets: List<List<SourcedPost>>, val shown: List<SourcedPost>, val plugins: Map<String, XtaPlugin>)

@Composable
private fun FeedList(state: GroupFeedUi, vm: GroupFeedViewModel, actions: PostActions, list: LazyListState, contentPadding: PaddingValues, mixed: FeedPlugins) {
    val run = state.run
    val threads = run.shown.threads
    val nearEnd by rememberNearEnd(list)
    LaunchedEffect(nearEnd, threads.size, run.shown.canLoadMore, run.refreshing, run.loadingMore, run.fromCache) {
        if (nearEnd && run.moreProblem == null) vm.loadMore()
    }
    val layout = rememberFeedLayout(threads, mixed.shown)
    val byKey = remember(threads) { threads.associateBy(FeedLayout::xKey) }
    val posts = remember(mixed.shown) { mixed.shown.associateBy { it.key } }
    val draw: @Composable (XThread) -> Unit = { thread -> FeedThread(thread, run.shown.folds[thread.id], actions) }
    // A stack holds X's posts and the plugins' alike.
    val drawKey: @Composable (String) -> Unit = { key ->
        val post = posts[key]
        if (post != null) PluginPostRow(post, mixed.plugins[post.source]) else byKey[key]?.let { draw(it) }
    }
    val divider = run.divider
    val reduced = LocalReducedMotion.current
    WithReadingColumn(contentPadding, list) { padding ->
        LazyColumn(state = list, contentPadding = padding, modifier = Modifier.fillMaxSize()) {
            run.stale?.let { stale -> item(key = "stale", contentType = "notice") { StaleNotice(stale, run.savedAt, vm) } }
            threadsAround(threads, divider, keyOf = { it.id }, typeOf = layout::rowType) { index, thread ->
                Column(itemMotion(reduced)) {
                    Placed(mixed.buckets, index, mixed.plugins, layout, posts, drawKey) {
                        FeedThreadRow(layout.ofThread(index, thread), thread, actions, drawKey) { draw(thread) }
                    }
                }
            }
            item(key = "footer", contentType = "footer") {
                val more = run.moreProblem
                when {
                    run.loadingMore -> PostSkeleton()
                    more != null -> ProblemRow(more, { vm.retryMore() }, context = stringResource(Res.string.problem_unable_to_load_the_next_page_of_tweets))
                    run.shown.pause == FeedPause.CAUGHT_UP -> CaughtUpCard(run.shown.catchUpMessage, run, vm)
                    run.shown.pause == FeedPause.PAGE_CAP -> ZenEndCard(vm::continuePastPause)
                    else -> Spacer(Modifier.heightIn(min = 48.dp))
                }
            }
        }
    }
}

/**
 * The card closing a catch-up feed (caught_up_end_card.dart): built once the
 * reader reaches it, which is when the read position may move.
 */
@Composable
private fun CaughtUpCard(message: CatchUpMessage, run: FeedRun, vm: GroupFeedViewModel) {
    LaunchedEffect(Unit) { vm.caughtUp() }
    val incomplete = message == CatchUpMessage.MAY_BE_INCOMPLETE
    val hint = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(if (incomplete) GroupIcons.MoreHoriz else GroupIcons.CheckCircleOutline, contentDescription = null, tint = hint, modifier = Modifier.size(36.dp))
        Spacer(Modifier.size(12.dp))
        if (!incomplete) Text(stringResource(Res.string.groups_caught_up), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            stringResource(
                when (message) {
                    CatchUpMessage.CAUGHT_UP -> Res.string.groups_catch_up_end
                    CatchUpMessage.NOTHING_NEW -> Res.string.groups_catch_up_nothing_new
                    CatchUpMessage.MAY_BE_INCOMPLETE -> Res.string.groups_catch_up_incomplete
                },
            ),
            color = hint,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (run.shown.stops.canContinue) TextButton(onClick = vm::continuePastPause) { Text(stringResource(Res.string.groups_catch_up_show_older)) }
    }
}

/** Zen mode's pause, the feed's pages read for this visit (paginated_tweet_list.dart's _ZenFeedEndCard): a calm end, and a way to read on. */
@Composable
internal fun ZenEndCard(onLoadMore: () -> Unit) {
    val hint = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(GroupIcons.SelfImprovement, contentDescription = null, tint = hint, modifier = Modifier.size(36.dp))
        Text(stringResource(Res.string.groups_zen_end), color = hint, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 12.dp))
        TextButton(onClick = onLoadMore, modifier = Modifier.padding(top = 4.dp)) { Text(stringResource(Res.string.groups_zen_load_more)) }
    }
}

/**
 * The first page failed: why, how old the posts shown are (XTA's
 * StaleFeedBanner.ageLineOf), and its Retry, ⓘ and Close (ReaderFailureNotice).
 */
@Composable
private fun StaleNotice(problem: Problem, savedAt: Long?, vm: GroupFeedViewModel) {
    val age = savedAtText(savedAt?.let(Instant::ofEpochMilli))
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(readFailureText(problem), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(age, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        ReadFailureNotice(problem, { vm.refresh() }, contextMessage = age, onDismiss = vm::dismissStale)
    }
}

/** What a group's feed shows in its place, decided before the pull to refresh around it. */
private enum class FeedShows { MISSING, NO_MEMBERS, PLUGIN_POSTS, PROBLEM, BONES, CAUGHT_UP, EMPTY, MEDIA, POSTS }

/** The first page on its way: post-shaped bones, still pulled to refresh (XTA's TweetFeedSkeleton). */
@Composable
private fun SkeletonPage(contentPadding: PaddingValues) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = contentPadding.calculateTopPadding())) {
        FeedSkeleton()
    }
}

/** A pill floating over the posts. */
@Composable
private fun Pill(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Surface(modifier, shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 3.dp) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) { content() }
    }
}

/**
 * Some of X's sources could not be read while the others were (XTA's batch
 * retry row): said plainly with whose they are and why ([problem], where a
 * load told), and what helps ([PartialAction]): a retry of those, which
 * waits for a rate limit's end; signing in again where X no longer takes the
 * sign-in; or why, where X would only refuse again. Close takes it off the
 * posts, as scrolling on does.
 */
@Composable
private fun PartialPill(problem: Problem?, onRetry: () -> Unit, onClose: () -> Unit) {
    val actions = LocalProblemActions.current
    var explaining by remember { mutableStateOf(false) }
    val source = ReadSource.X
    Pill(Modifier.padding(horizontal = 16.dp)) {
        // Read out once as it appears; the buttons beside it stay their own.
        Column(Modifier.weight(1f, fill = false).padding(start = 8.dp, top = 6.dp, bottom = 6.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            Text(stringResource(Res.string.groups_some_not_loaded), style = MaterialTheme.typography.bodyMedium)
            Text(
                if (problem == null) source.name else stringResource(Res.string.pattern_label_value, source.name, readFailureText(problem)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        when (PartialAction.of(problem, canSignIn = actions != null)) {
            PartialAction.RETRY -> if (problem != null) ReadRetryButton(problem, onRetry, seconds = 0) else TextButton(onClick = onRetry) { Text(stringResource(Res.string.groups_retry)) }
            PartialAction.SIGN_IN -> TextButton(onClick = { actions?.addAccount?.invoke() }) { Text(stringResource(Res.string.signin_add_account)) }
            PartialAction.EXPLAIN -> IconTip(stringResource(Res.string.problem_more_info)) {
                IconButton(onClick = { explaining = true }) { Icon(GroupIcons.InfoOutline, stringResource(Res.string.problem_more_info)) }
            }
        }
        IconTip(stringResource(Res.string.close)) { IconButton(onClick = onClose) { Icon(Icons.Filled.Close, stringResource(Res.string.close), modifier = Modifier.size(18.dp)) } }
    }
    if (explaining) ReadFailureSheet(source, problem, onRetry) { explaining = false }
}

/** X answered with posts from outside the group (unrelated_posts.dart): a pill over them, and why. */
@Composable
private fun UnrelatedPill(vm: GroupFeedViewModel) {
    var explaining by remember { mutableStateOf(false) }
    Pill {
        Icon(GroupIcons.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.padding(start = 8.dp).size(18.dp))
        Text(stringResource(Res.string.groups_feed_issue), modifier = Modifier.padding(start = 8.dp))
        IconTip(stringResource(Res.string.groups_more_info)) { IconButton(onClick = { explaining = true }) { Icon(GroupIcons.InfoOutline, stringResource(Res.string.groups_more_info)) } }
    }
    if (explaining) {
        var never by remember { mutableStateOf(false) }
        val uri = LocalUriHandler.current
        val close = {
            explaining = false
            if (never) {
                vm.settingsActions.hideUnrelatedWarnings()
                vm.dismissUnrelated()
            }
        }
        AlertDialog(
            onDismissRequest = close,
            icon = { Icon(GroupIcons.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(stringResource(Res.string.groups_feed_issue)) },
            text = {
                Column {
                    Text(stringResource(Res.string.groups_feed_unrelated))
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 48.dp).toggleable(value = never, role = Role.Checkbox, onValueChange = { never = it }), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = never, onCheckedChange = null)
                        Text(stringResource(Res.string.groups_never_show_again), modifier = Modifier.padding(start = 12.dp))
                    }
                }
            },
            confirmButton = { TextButton(onClick = close, modifier = Modifier.dialogDefault()) { Text(stringResource(Res.string.close)) } },
            dismissButton = {
                TextButton(onClick = {
                    runCatching { uri.openUri(UNRELATED_INFO) }
                    close()
                }) { Text(stringResource(Res.string.groups_more_info)) }
            },
        )
    }
}

/**
 * Tells [onChange] whether what it modifies can be seen, as XTA's
 * ReadVisibility: some of it inside the window (a deck column or a page of
 * the bar scrolled away is not), in an app that is not in the background,
 * and still on screen at all.
 */
@Composable
private fun Modifier.readVisibility(onChange: (Boolean) -> Unit): Modifier {
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    var inView by remember { mutableStateOf(true) }
    val seen = inView && lifecycle.isAtLeast(Lifecycle.State.STARTED)
    val latest by rememberUpdatedState(onChange)
    LaunchedEffect(seen) { latest(seen) }
    DisposableEffect(Unit) { onDispose { latest(false) } }
    return onGloballyPositioned { coordinates ->
        val bounds = coordinates.boundsInWindow()
        inView = bounds.width > 0f && bounds.height > 0f
    }
}

/** A whole-screen state that can still be pulled to refresh. */
@Composable
private fun Whole(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        content()
    }
}

@Composable
private fun Message(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 32.dp),
    )
}
