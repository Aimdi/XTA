package com.aimdi.xtanative.ui.post

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aimdi.xtanative.core.x.model.XPost
import com.aimdi.xtanative.core.x.model.XThread
import com.aimdi.xtanative.data.LocalGraph
import com.aimdi.xtanative.services.links.XLinks
import com.aimdi.xtanative.ui.article.ArticleBody
import com.aimdi.xtanative.ui.article.ArticleLayout
import com.aimdi.xtanative.ui.article.ArticlePreviewCard
import com.aimdi.xtanative.ui.chrome.CardRefresh
import com.aimdi.xtanative.ui.common.ColumnTopAppBar
import com.aimdi.xtanative.ui.common.FeedSkeleton
import com.aimdi.xtanative.ui.common.Hairline
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.LoadingRow
import com.aimdi.xtanative.ui.common.LocalReducedMotion
import com.aimdi.xtanative.ui.common.MirroredIcons
import com.aimdi.xtanative.ui.common.PageFindState
import com.aimdi.xtanative.ui.common.PostSkeleton
import com.aimdi.xtanative.ui.common.ProblemRow
import com.aimdi.xtanative.ui.common.Scaffold
import com.aimdi.xtanative.ui.common.TipText
import com.aimdi.xtanative.ui.common.TopBarBack
import com.aimdi.xtanative.ui.common.TopJump
import com.aimdi.xtanative.ui.common.WithReadingColumn
import com.aimdi.xtanative.ui.common.XIcons
import com.aimdi.xtanative.ui.common.bleed
import com.aimdi.xtanative.ui.common.countText
import com.aimdi.xtanative.ui.common.fullTimeText
import com.aimdi.xtanative.ui.common.itemMotion
import com.aimdi.xtanative.ui.common.menuChoice
import com.aimdi.xtanative.ui.common.onSecondaryClick
import com.aimdi.xtanative.ui.common.rememberLiveEdges
import com.aimdi.xtanative.ui.common.rememberReadingTopBar
import com.aimdi.xtanative.ui.common.showsBarOnFocus
import com.aimdi.xtanative.ui.common.topJump
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.back
import com.aimdi.xtanative.ui.generated.resources.find_in_page
import com.aimdi.xtanative.ui.generated.resources.pattern_label_value
import com.aimdi.xtanative.ui.generated.resources.post
import com.aimdi.xtanative.ui.generated.resources.posts_continue_thread
import com.aimdi.xtanative.ui.generated.resources.posts_more
import com.aimdi.xtanative.ui.generated.resources.posts_no_replies_yet
import com.aimdi.xtanative.ui.generated.resources.posts_no_text
import com.aimdi.xtanative.ui.generated.resources.posts_replies_missing
import com.aimdi.xtanative.ui.generated.resources.posts_retry
import com.aimdi.xtanative.ui.generated.resources.posts_show_additional_replies
import com.aimdi.xtanative.ui.generated.resources.posts_sort_most_liked
import com.aimdi.xtanative.ui.generated.resources.posts_sort_oldest
import com.aimdi.xtanative.ui.generated.resources.posts_sort_order
import com.aimdi.xtanative.ui.generated.resources.posts_sort_recent
import com.aimdi.xtanative.ui.generated.resources.posts_sort_relevant
import com.aimdi.xtanative.ui.generated.resources.posts_unable_to_load_the_next_page_of_replies
import com.aimdi.xtanative.ui.generated.resources.posts_unable_to_load_the_tweet
import com.aimdi.xtanative.ui.generated.resources.posts_unavailable
import com.aimdi.xtanative.ui.generated.resources.posts_verified_account
import com.aimdi.xtanative.ui.generated.resources.posts_views_count
import com.aimdi.xtanative.ui.generated.resources.posts_zen_replies
import com.aimdi.xtanative.ui.generated.resources.posts_zen_replies_desktop
import com.aimdi.xtanative.ui.home.FindInPage
import com.aimdi.xtanative.ui.home.keyedPost
import com.aimdi.xtanative.ui.home.rememberPhoneFind
import com.aimdi.xtanative.ui.saved.SavedNoteLook
import com.aimdi.xtanative.ui.saved.SavedNoteOnPost
import com.aimdi.xtanative.ui.settings.isDesktop
import com.aimdi.xtanative.ui.speech.ReadAloudButton
import com.aimdi.xtanative.ui.speech.SpeechTexts
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The height of what floats over an opened post's bottom end, above the
 * system's bars (a feed's previous and next post), kept clear under its
 * last reply so that reply can be scrolled out from under it; none where
 * nothing floats there.
 */
internal val LocalPostEndRoom = staticCompositionLocalOf { 0.dp }

/**
 * An opened post (status.dart): what it answers, the post drawn as X draws
 * an opened one, its replies in the order the reader chose (nested when
 * "threaded replies" is on), and where they end, X's "Show additional
 * replies". A long press on any translate button translates them all.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PostScreen(id: String, actions: PostActions, onBack: () -> Unit, startMedia: Int = 0) {
    val graph = LocalGraph.current
    val vm: PostViewModel = viewModel(key = "post-$id") { PostViewModel(graph, id) }
    val state by vm.ui.collectAsStateWithLifecycle()
    val list = rememberLazyListState()
    val above = state.before.size + state.withheldBefore.size

    // Opened without the post at hand, the list starts at what it answers: move to the post itself once.
    CardRefresh { vm.load(bypassCache = true) }
    LaunchedEffect(above) {
        if (above > 0 && list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0) list.scrollToItem(above)
    }
    val nearEnd by remember(list) {
        derivedStateOf {
            val info = list.layoutInfo
            info.totalItemsCount > 0 && (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 4
        }
    }
    val findPrefs = rememberPostPrefs()
    val zenHidden = findPrefs.zen && !state.repliesRevealed
    LaunchedEffect(nearEnd, zenHidden, state.loading, state.cursor, state.replies.size) {
        if (nearEnd && PostLoading.canPage(state, zenHidden)) vm.loadMore()
    }

    // Ctrl+F finds in the post, what it answers and its replies (the desktop's find bar); a phone opens the same bar from the top bar.
    val phoneFind = rememberPhoneFind()
    // A long thread is worked through for its texts only where a bar reads them: on the desktop, and on a phone while its bar is open.
    val finds = phoneFind?.open ?: true
    val findBlocks = remember(state, findPrefs, finds) {
        if (finds) ThreadFind.blocks(state, findPrefs.threadedReplies, !zenHidden) else emptyList()
    }
    val titleScope = rememberCoroutineScope()
    val reduced = LocalReducedMotion.current
    // A branch collapsed with its top scrolled past: its reply is brought to the top first, so the row it becomes is not lost above.
    val toggleBranch: (String) -> Unit = remember(vm, list, titleScope) {
        { threadId ->
            val shown = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == ThreadTree.replyKey(threadId) }
            titleScope.launch {
                if (shown != null && shown.offset < 0) list.scrollToItem(shown.index)
                vm.toggleBranch(threadId)
            }
        }
    }
    // The bar leaves as the thread is read down and comes back as it is scrolled up, as Home's do.
    val bar = rememberReadingTopBar()
    FindInPage(findBlocks, list, phoneFind) {
    Scaffold(
        modifier = Modifier.nestedScroll(bar.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            ColumnTopAppBar(
                modifier = Modifier.showsBarOnFocus(bar),
                // A tap on the title goes back to the opened post, as Home's goes back to the top.
                title = {
                    Text(
                        stringResource(Res.string.post),
                        Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { titleScope.launch { list.scrollToPost(above, reduced) } }
                            .semantics { heading() }
                            .padding(vertical = 8.dp),
                    )
                },
                navigationIcon = { TopBarBack(onBack) },
                actions = {
                    phoneFind?.let { FindButton(it) }
                    state.focal?.let { ListenToPost(it, state.replies) }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background,
                ),
                scrollBehavior = bar,
            )
        },
    ) { padding ->
        // The bar's height changes at every frame of its slide: the thread is measured with it, not composed again.
        val (top, bottom) = rememberLiveEdges(padding)
        val reveal = remember(vm) { { vm.revealReplies() } }
        val fillScope = rememberCoroutineScope()
        val pollFill = remember(fillScope) { FocalPollFill(fillScope, System.currentTimeMillis()) }
        CompositionLocalProvider(LocalFocalPollFill provides pollFill) {
        PostScopeProvider(focalId = id, translateAll = true, revealReplies = reveal) {
            val prefs = postScope().prefs
            // The tree is laid out once per page of replies, not on every change to the screen (a translation, a poll).
            val tree = remember(state.replies, prefs.threadedReplies, state.collapsed) { if (prefs.threadedReplies) ThreadTree.rows(ThreadTree.nodes(state.replies), state.collapsed) else null }
            // A pull asks X for the conversation again, past what is remembered of it; so do F5 and Ctrl+R.
            PullToRefreshBox(
                isRefreshing = state.loading && state.focal != null,
                onRefresh = { vm.load(bypassCache = true) },
                modifier = Modifier.fillMaxSize().padding(top),
            ) {
            WithReadingColumn(PaddingValues(bottom = bottom.calculateBottomPadding() + maxOf(48.dp, LocalPostEndRoom.current)), list) { column ->
                LazyColumn(
                    state = list,
                    contentPadding = column,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    state.withheldBefore.forEach { gap ->
                        item(key = "gap-" + gap.id) { Gap(gap.reason, gap.screenName, gap.id, actions) }
                    }
                    items(state.before, key = { "before-" + it.id }, contentType = { "post" }) { post ->
                        PostCard(post, actions, continues = true, midThread = post !== state.before.first())
                    }
                    focalItems(state, id, actions, vm, prefs, startMedia)
                    val problem = state.problem
                    when {
                        state.loading && state.replies.isEmpty() -> item(key = "loading") {
                            when (val count = PostLoading.placeholders(state.focal?.replyCount)) {
                                0 -> LoadingRow()
                                else -> FeedSkeleton(count = count)
                            }
                        }
                        problem != null -> item(key = "problem") { ProblemRow(problem, { vm.load(bypassCache = true) }, context = stringResource(Res.string.posts_unable_to_load_the_tweet)) }
                    }
                    if (zenHidden) {
                        item(key = "zen") { ZenReplies(vm::revealReplies) }
                    } else {
                        replyItems(state.replies, tree, actions, toggleBranch)
                        item(key = "footer") { ThreadEnd(state, vm) }
                    }
                }
            }
            }
        }
        }
    }
    }
}

/** How many placeholder posts an opened post shows while its thread loads. */
internal object PostLoading {
    private const val MOST = 3

    fun canPage(state: PostUi, zenHidden: Boolean): Boolean =
        !zenHidden && !state.loading && !state.loadingMore && state.cursor != null && state.problem == null && state.moreProblem == null

    /** For a post not at hand yet ([replyCount] null), it and two replies; otherwise one per reply X counted, up to [MOST], and none when it counted none (a small spinner then, [LoadingRow]). */
    fun placeholders(replyCount: Long?): Int = when (replyCount) {
        null -> MOST
        else -> replyCount.coerceIn(0, MOST.toLong()).toInt()
    }

    /** X answered with the post and not one reply, nothing more to load, retry or show: "No replies yet" under it. */
    fun noReplies(state: PostUi): Boolean =
        state.answered && !state.loading && !state.loadingMore && state.focal != null && state.replies.isEmpty() &&
            state.problem == null && state.moreProblem == null && state.cursor == null && state.showMore == null && !state.repliesMissing
}

/** The list at the opened post, its item at [index]: slid there, or at once while motion is [reduced] ([topJump]). */
private suspend fun LazyListState.scrollToPost(index: Int, reduced: Boolean) {
    if (topJump(reduced) == TopJump.INSTANT) scrollToItem(index) else animateScrollToItem(index)
}

/**
 * Listen in the opened post's bar: reads [focal] and the thread its author
 * went on with among [replies] ([SpeechTexts.listened]), or its article
 * when the post lays one out in full; pressed again while that is read, it
 * stops. Nothing where the post has no words to read.
 */
@Composable
private fun ListenToPost(focal: XPost, replies: List<XThread>) {
    val title = SpeechTexts.title(focal)
    val article = remember(focal) { ArticleLayout.fullArticle(focal) }
    if (article != null) return ReadAloudButton(article.title.ifEmpty { title }, { SpeechTexts.article(article) })
    val text = remember(focal, replies) { SpeechTexts.thread(SpeechTexts.listened(focal, replies)) }
    if (text.isNotEmpty()) ReadAloudButton(title, { text })
}

private fun LazyListScope.focalItems(state: PostUi, id: String, actions: PostActions, vm: PostViewModel, prefs: PostPrefs, startMedia: Int) {
    val focal = state.focal
    when {
        focal != null -> {
            val sort = ReplyOrder(state.sort, vm::select).takeIf { focal.shown.replyCount > 0 && !(prefs.zen && !state.repliesRevealed) }
            item(key = "focal", contentType = "focal") { FocalPost(focal, actions, startMedia, sort) }
        }
        state.focalWithheld != null || state.gone -> item(key = "focal-gone") {
            val gap = state.focalWithheld
            Gap(gap?.reason, gap?.screenName, id, actions)
        }
    }
}

/** A post X withheld, in its place: why, and the Wayback Machine when its author is known. */
@Composable
private fun Gap(reason: String?, screenName: String?, id: String, actions: PostActions) {
    UnavailablePost(
        reason ?: stringResource(Res.string.posts_unavailable),
        screenName?.let { XLinks.waybackUrl(it, id) },
        actions,
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** Find in the top bar of a phone's opened post: opens the find bar at the screen's foot, or closes it. */
@Composable
private fun FindButton(find: PageFindState) {
    val label = stringResource(Res.string.find_in_page)
    IconTip(label) { IconButton(onClick = { find.open = !find.open }) { Icon(Icons.Filled.Search, label) } }
}

/**
 * The [replies]: threads in X's order, or, with the [tree] of them laid out,
 * a tree with the deeper branches left to "Continue thread", where a press
 * on a reply's rail collapses its branch into one row and a tap on that row
 * opens it again ([onToggle], by the reply thread's id).
 */
private fun LazyListScope.replyItems(replies: List<XThread>, tree: List<ThreadRow>?, actions: PostActions, onToggle: (String) -> Unit) {
    if (tree == null) {
        items(replies, key = { "reply-" + it.id }, contentType = { if (it.posts.size > 1) "thread" else "post" }) { thread ->
            Box(itemMotion(LocalReducedMotion.current)) { ThreadRows(thread, actions) }
        }
        return
    }
    items(tree, key = { row -> ThreadTree.key(row) }, contentType = { row -> rowType(row) }) { row ->
        when (row) {
            is ThreadRow.Reply -> Box(itemMotion(LocalReducedMotion.current).padding(start = ThreadTree.indent(row.visualDepth).dp)) {
                val id = row.node.thread.id
                val collapse = remember(id, onToggle) { { onToggle(id) } }
                CompositionLocalProvider(LocalBranchCollapse provides collapse) { ThreadRows(row.node.thread, actions) }
            }
            is ThreadRow.Collapsed -> Box(itemMotion(LocalReducedMotion.current)) { CollapsedBranch(row) { onToggle(row.node.thread.id) } }
            is ThreadRow.Continue -> Box(itemMotion(LocalReducedMotion.current)) { ContinueThread(row, actions) }
        }
    }
}

private fun rowType(row: ThreadRow): String = when (row) {
    is ThreadRow.Reply -> "thread"
    is ThreadRow.Collapsed -> "collapsed"
    is ThreadRow.Continue -> "continue"
}

/** "Continue thread": the first reply past the depth cap, opened on a screen of its own. */
@Composable
private fun ContinueThread(row: ThreadRow.Continue, actions: PostActions) {
    val first = row.target.thread.posts.firstOrNull() ?: return
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button) { actions.openPost(first.id) }
            .padding(start = (ThreadTree.indent(row.indentDepth) + 16).dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(MirroredIcons.SubdirectoryArrow, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Text(
            stringResource(Res.string.posts_continue_thread),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

/** Where the replies end: more loading, a failed page, X's withheld replies, a retry for replies X counted but never sent, or that there are none yet. */
@Composable
private fun ThreadEnd(state: PostUi, vm: PostViewModel) {
    val more = state.moreProblem
    when {
        state.loadingMore -> PostSkeleton()
        more != null -> ProblemRow(more, vm::loadMore, context = stringResource(Res.string.posts_unable_to_load_the_next_page_of_replies))
        state.showMore != null -> Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
            TextButton(onClick = vm::showMoreReplies) {
                Icon(PostIcons.MoreHoriz, null, modifier = Modifier.size(18.dp))
                Text(stringResource(Res.string.posts_show_additional_replies), modifier = Modifier.padding(start = 8.dp))
            }
        }
        state.repliesMissing -> Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(Res.string.posts_replies_missing), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            TextButton(onClick = { vm.load(bypassCache = true) }) {
                Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(18.dp))
                Text(stringResource(Res.string.posts_retry), modifier = Modifier.padding(start = 8.dp))
            }
        }
        PostLoading.noReplies(state) -> Text(
            stringResource(Res.string.posts_no_replies_yet),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(24.dp),
        )
    }
}

/** Zen mode: the replies stay hidden until the reader holds the reply button, or taps here. */
@Composable
private fun ZenReplies(onReveal: () -> Unit) {
    Text(
        stringResource(if (isDesktop) Res.string.posts_zen_replies_desktop else Res.string.posts_zen_replies),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onReveal).padding(24.dp),
    )
}

/** The replies' order and what changes it, which the opened post's time line carries. */
private class ReplyOrder(val sort: ReplySort, val onSelect: (ReplySort) -> Unit)

/**
 * The replies' order at the end of the opened post's time line (the sort
 * bar's concept A, drawn as the sort menu redesign: [ReplyOrderButton]). It
 * is left out of the post's picture.
 */
@Composable
private fun ReplyOrderChip(order: ReplyOrder, picture: PostPicture) {
    val shown = Sorts.effective(order.sort, Sorts.X_REPLIES)
    val description = stringResource(Res.string.pattern_label_value, stringResource(Res.string.posts_sort_order), replySortLabel(shown))
    ReplyOrderButton(
        shown,
        Sorts.X_REPLIES,
        { replySortLabel(it) },
        ::replySortIcon,
        description,
        order.onSelect,
        Modifier.alpha(if (picture.recording) 0f else 1f),
    )
}

/** A compact "order ▾" that shows the current order and opens a menu of the others (sort_menu_button.dart). */
@Composable
internal fun <T> SortChip(value: T, options: List<T>, label: @Composable (T) -> String, icon: (T) -> ImageVector, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    val shown = Sorts.effective(value, options)
    val tint = MaterialTheme.colorScheme.primary
    val description = stringResource(Res.string.posts_sort_order)
    Box(modifier) {
        TextButton(onClick = { open = true }) {
            Icon(icon(shown), description, tint = tint, modifier = Modifier.size(18.dp))
            Text(label(shown), color = tint, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp))
            Icon(Icons.Filled.ArrowDropDown, null, tint = tint, modifier = Modifier.size(20.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(label(option)) },
                    leadingIcon = { Icon(icon(option), null, modifier = Modifier.size(20.dp)) },
                    onClick = {
                        open = false
                        if (option != shown) onSelect(option)
                    },
                    modifier = Modifier.menuChoice(option == shown),
                )
            }
        }
    }
}

/**
 * The opened post, larger: the author beside the avatar with translate and
 * ⋯, the text across the width (whole unless the reader asked for the
 * compact form), what it carries, its article in full, X's time · date ·
 * views line with the replies' [order] at its end, and the counts, whose share sheet takes the post as drawn
 * for "Share … as image".
 */
@Composable
private fun FocalPost(post: XPost, actions: PostActions, startMedia: Int, order: ReplyOrder?) {
    val scope = postScope()
    val shown = post.shown
    val translation = rememberPostTranslation(shown, scope)
    val drawn = translation?.shown ?: shown
    var menu by rememberSaveable(shown.id) { mutableStateOf(false) }
    // Opened from the keyboard: at the post, not at the pointer.
    var menuAtPost by remember(shown.id) { mutableStateOf(false) }
    // The desktop's keys act on it as on a reply (l, b, Ctrl+Shift+C, the Menu key); it is open already, so Enter leaves it.
    val keys = rememberPostKeys(post, actions, openable = false, translation = translation) {
        menuAtPost = true
        menu = true
    }
    val article = remember(shown) { ArticleLayout.fullArticle(shown) }
    val picture = rememberPostPicture()
    Column(Modifier.fillMaxWidth().keyedPost(keys, shown.id).recordedIn(picture).padding(horizontal = 16.dp, vertical = 12.dp)) {
        // A right-click on the author line opens the ⋯ menu; the text under it keeps the desktop's own copy menu.
        Row(
            Modifier.onSecondaryClick {
                menuAtPost = false
                menu = true
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PostAvatar(shown, scope, actions, 44.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                if (PostView.showsAuthor(shown, scope.prefs, scope.profileScreenName)) {
                    val openAuthor = { actions.openUser(shown.author.screenName, shown.author.id) }
                    // The name and @handle open the profile, as the picture beside them does; the keyboard reaches it on the picture.
                    Column(Modifier.focusProperties { canFocus = false }.clickable(onClick = openAuthor)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f, fill = false)) {
                                AuthorHoverCard(shown.author, shown.author.largeAvatarUrl, openAuthor) {
                                    TipText(shown.author.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                            if (shown.author.verified) {
                                Icon(rememberBadge(BADGE_BLUE), stringResource(Res.string.posts_verified_account), tint = Color.Unspecified, modifier = Modifier.padding(start = 2.dp).size(18.dp))
                            }
                        }
                        Text("@" + shown.author.screenName, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            translation?.let { TranslateButton(it, scope, glyphTop = false) }
            HeaderButton(PostIcons.MoreHoriz, stringResource(Res.string.posts_more), glyphTop = false) {
                menuAtPost = false
                menu = true
            }
        }
        PostView.replyingTo(shown, quoted = false, midThread = false)?.let { ReplyingTo(it, shown.replyToPostId, actions) }
        if (PostView.textMissing(shown)) {
            StateTile(stringResource(Res.string.posts_no_text), null, Modifier.padding(top = 12.dp))
        } else if (shown.article == null) {
            ExpandablePostText(
                drawn,
                actions,
                Modifier.padding(top = 12.dp),
                style = TextStyle(fontSize = 17.sp, lineHeight = 24.sp, textDirection = TextDirection.Content),
                maxLines = if (scope.prefs.fullPostContents) null else POST_TEXT_MAX_LINES,
                selectable = true,
            )
        }
        TranslationFailure(translation)
        PostAttachments(shown, scope, actions, gap = 12.dp, startMedia = startMedia)
        if (article != null) {
            ArticleBody(article, actions, Modifier.padding(top = 12.dp), header = { PostFooter(shown, actions, FooterCounts.of(shown, scope.prefs, showViews = false), picture = picture, countsMax = FooterFit.FOCAL_COUNTS_MAX.dp) })
        } else if (shown.article != null) {
            ArticlePreviewCard(shown, { actions.openArticle(shown.id) }, Modifier.padding(top = 12.dp))
        }
        FocalMetaLine(shown, scope.prefs, order, picture)
        if (article == null) PostFooter(shown, actions, FooterCounts.of(shown, scope.prefs, showViews = false), picture = picture, countsMax = FooterFit.FOCAL_COUNTS_MAX.dp)
        // Its note in Saved, as Saved shows it, the pencil level with the text above.
        SavedNoteOnPost(post, Modifier.padding(top = 4.dp).bleed(SavedNoteLook.PADDING.dp))
    }
    Hairline()
    if (menu) {
        CompositionLocalProvider(LocalMenuAtPost provides menuAtPost) { PostMenu(post, actions, onDismiss = { menu = false }) }
    }
}

/**
 * X's line under an opened post: `16:12 · 9 Oct 2026 · 77K Views`, the count
 * in bold, no views in zen or calm mode; the replies' [order] at its end
 * while there are replies to order.
 */
@Composable
private fun FocalMetaLine(post: XPost, prefs: PostPrefs, order: ReplyOrder?, picture: PostPicture) {
    val views = post.viewCount?.takeIf { it > 0 && !prefs.hideCounts }
    val time = fullTimeText(post.createdAt)
    val viewsLabel = views?.let { pluralStringResource(Res.plurals.posts_views_count, viewsPluralCount(it), countText(it)) }
    val strong = MaterialTheme.colorScheme.onSurface
    if (time.isEmpty() && viewsLabel == null && order == null) return
    val number = views?.let { countText(it) }
    Row(Modifier.fillMaxWidth().padding(top = if (order == null) 12.dp else 2.dp), verticalAlignment = Alignment.CenterVertically) {
    TipText(
        buildAnnotatedString {
            append(time)
            if (time.isNotEmpty() && viewsLabel != null) append(" · ")
            if (viewsLabel != null && number != null) {
                val at = viewsLabel.indexOf(number)
                if (at < 0) {
                    append(viewsLabel)
                } else {
                    append(viewsLabel.substring(0, at))
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = strong)) { append(number) }
                    append(viewsLabel.substring(at + number.length))
                }
            }
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        // Dragging the line drags the post's address out, as its time on X's site links the post.
        modifier = Modifier.weight(1f).dragsLink(PostView.url(post, prefs)),
    )
    if (order != null) ReplyOrderChip(order, picture)
    }
}

@Composable
internal fun replySortLabel(sort: ReplySort): String = stringResource(
    when (sort) {
        ReplySort.RELEVANT -> Res.string.posts_sort_relevant
        ReplySort.RECENT -> Res.string.posts_sort_recent
        ReplySort.OLDEST -> Res.string.posts_sort_oldest
        ReplySort.MOST_LIKED -> Res.string.posts_sort_most_liked
    },
)

internal fun replySortIcon(sort: ReplySort): ImageVector = when (sort) {
    ReplySort.RELEVANT -> PostIcons.Sparkle
    ReplySort.RECENT -> PostIcons.Schedule
    ReplySort.OLDEST -> PostIcons.History
    ReplySort.MOST_LIKED -> XIcons.Like
}
