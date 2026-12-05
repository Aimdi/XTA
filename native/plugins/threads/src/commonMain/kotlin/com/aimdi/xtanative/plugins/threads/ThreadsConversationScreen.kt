package com.aimdi.xtanative.plugins.threads

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.aimdi.xtanative.networks.threads.ThreadsBeside
import com.aimdi.xtanative.networks.threads.ThreadsConversation
import com.aimdi.xtanative.networks.threads.ThreadsLinks
import com.aimdi.xtanative.networks.threads.ThreadsPaging
import com.aimdi.xtanative.networks.threads.ThreadsPagingState
import com.aimdi.xtanative.networks.threads.ThreadsPost
import com.aimdi.xtanative.networks.threads.ThreadsReplyOrder
import com.aimdi.xtanative.networks.threads.ThreadsReplyRow
import com.aimdi.xtanative.networks.threads.ThreadsReplyThread
import com.aimdi.xtanative.networks.threads.ThreadsThreadView
import com.aimdi.xtanative.networks.threads.attempt
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.LoadingRow
import com.aimdi.xtanative.ui.plugins.Fetch
import com.aimdi.xtanative.ui.plugins.Fetched
import com.aimdi.xtanative.ui.plugins.MessageText
import com.aimdi.xtanative.ui.plugins.NoticeHost
import com.aimdi.xtanative.ui.plugins.PluginFeedSkeleton
import com.aimdi.xtanative.ui.plugins.PluginFilterChip
import com.aimdi.xtanative.ui.plugins.PluginReadingColumn
import com.aimdi.xtanative.ui.plugins.PluginScaffold
import com.aimdi.xtanative.ui.plugins.PluginText
import com.aimdi.xtanative.ui.plugins.RetryMessage
import com.aimdi.xtanative.ui.plugins.currentLanguage
import com.aimdi.xtanative.ui.plugins.pluginString
import com.aimdi.xtanative.ui.plugins.rememberKept
import com.aimdi.xtanative.ui.plugins.rememberOpenOutside
import com.aimdi.xtanative.ui.plugins.rememberShareText
import com.aimdi.xtanative.ui.post.PostIcons
import com.aimdi.xtanative.ui.speech.ReadAloudButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * One conversation as it has been read, and what it showed when it was
 * last read, kept on the device, until then; each read is kept for the next
 * time it opens.
 */
internal class ThreadsConversationModel(app: ThreadsApp, url: String, seed: ThreadsPost, scope: CoroutineScope) {
    val kept = MutableStateFlow<ThreadsConversation?>(null)
    val fetch = Fetch(scope, ThreadsConversation.seed(seed)) { force ->
        app.ready()
        app.reader.conversation(seed, force).also { if (it.loaded) app.keepConversation(url, it) }
    }

    init {
        scope.launch { kept.value = app.keptConversation(url)?.value }
    }
}

/**
 * One post in its conversation (threads_thread_screen.dart): what it
 * answers, the post, the rest of its author's thread, then each reply
 * thread, read from the post's public page. The tapped card is on screen at
 * once; with posts above it, the list opens on it, what it answers a scroll up.
 * A conversation opened before shows at once what it showed then, quietly
 * "updating" while its page is read again. Where the author chained several
 * posts, the bar offers them read as one article; replies of accounts the
 * reader muted, and posts they hid, are left out.
 */
@Composable
internal fun ThreadsConversationScreen(app: ThreadsApp, route: ThreadsRoute.Post) {
    val seed = remember(route) { app.shelf.post(route.card) ?: route.stub() }
    val model = rememberKept("threads-post-${route.url}") { scope -> ThreadsConversationModel(app, route.url, seed, scope) }
    val fetch = model.fetch
    LaunchedEffect(fetch) { fetch.ensure() }
    val state by fetch.state.collectAsState()
    val kept by model.kept.collectAsState()
    val more = rememberKept("threads-post-more-${route.url}") { scope ->
        ThreadsPaging<ThreadsReplyThread>(scope, { it.posts.first().id }) { cursor ->
            val focus = fetch.state.value.value?.focus ?: seed
            app.nextPage { app.direct.moreReplyThreads(focus.url ?: route.url, focus.id, cursor) }
        }
    }
    val paged by more.state.collectAsState()
    val beside = rememberKept("threads-post-topic-${route.url}") { scope -> ThreadsTopicBeside(scope, app.reader::topicPosts) }
    val found by beside.state.collectAsState()
    LaunchedEffect(state.value) {
        state.value?.takeIf { it.loaded }?.let { read -> more.start(read.replies.map(::ThreadsReplyThread), read.repliesNext) }
    }
    val shown = ThreadsConversationView.shown(state.value, kept, seed)
    val options by app.options.collectAsState()
    val conversation = remember(shown, paged.items, options) { ThreadsConversationView.quieted(shown.withMore(paged.items), options) }
    val article = remember(conversation) { ThreadsArticles.of(conversation) }
    var asked by rememberSaveable { mutableStateOf(false) }
    var authorOnly by rememberSaveable { mutableStateOf(false) }
    var searchingReplies by rememberSaveable { mutableStateOf(false) }
    var replyQuery by rememberSaveable { mutableStateOf("") }
    val reading = ThreadsArticles.reading(asked, article)
    val shortcuts = Modifier.onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown || event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) return@onPreviewKeyEvent false
        if (searchingReplies) {
            if (event.key == Key.Escape) {
                searchingReplies = false
                replyQuery = ""
                return@onPreviewKeyEvent true
            }
            return@onPreviewKeyEvent false
        }
        when (event.key) {
            Key.A -> if (article != null) { asked = !reading; true } else false
            Key.F -> if (!reading && conversation.authorReplies.isNotEmpty()) { authorOnly = !authorOnly; true } else false
            Key.Slash -> if (!reading && conversation.replies.isNotEmpty()) { searchingReplies = true; true } else false
            else -> false
        }
    }
    PluginScaffold(
        title = pluginString(Strings.thread),
        onBack = {
            if (searchingReplies) {
                searchingReplies = false
                replyQuery = ""
            } else {
                app.host.back()
            }
        },
        actions = {
            if (article != null) ArticleSwitch(reading) { asked = !reading }
            if (conversation.loaded) {
                ReadAloudButton("${pluginString(Strings.thread)} · @${conversation.focus.handle}", text = { if (reading) article?.spokenText().orEmpty() else conversation.spokenText() })
            }
            conversation.focus.url?.let { url -> ThreadActions(app, url) }
        },
        modifier = shortcuts,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (reading && article != null) {
                ThreadsArticleView(app, article)
            } else {
                val onTopic = ThreadsOnTopic(beside, found, options.unhidden(found?.posts.orEmpty()))
                ConversationList(
                    app, conversation, state, ThreadsMoreReplies(more, paged), onTopic,
                    authorOnly = authorOnly,
                    onAuthorOnly = { authorOnly = !authorOnly },
                    searchingReplies = searchingReplies,
                    replyQuery = replyQuery,
                    onSearchToggle = {
                        if (searchingReplies) {
                            searchingReplies = false
                            replyQuery = ""
                        } else {
                            searchingReplies = true
                        }
                    },
                    onReplyQuery = { replyQuery = it },
                    onRetry = { fetch.load(force = true) },
                )
            }
            NoticeHost(app.notices)
        }
    }
}

/** The bar's switch between an author's thread read as one article ([ThreadsArticleView]) and the conversation with its replies. */
@Composable
private fun ArticleSwitch(reading: Boolean, onSwitch: () -> Unit) {
    IconTip(pluginString(if (reading) Strings.show_conversation else Strings.read_as_article)) { IconButton(onClick = onSwitch) {
        if (reading) {
            Icon(PostIcons.Forum, contentDescription = pluginString(Strings.show_conversation))
        } else {
            Icon(PostIcons.Article, contentDescription = pluginString(Strings.read_as_article))
        }
    } }
}

@Composable
private fun ThreadActions(app: ThreadsApp, url: String) {
    val share = rememberShareText()
    val outside = rememberOpenOutside()
    val copied = Strings.link_copied.get(currentLanguage())
    val clean = ThreadsLinks.cleanShareUrl(url)
    IconTip(pluginString(Strings.share_link)) { IconButton(onClick = { if (!share(clean)) app.notices.tell(copied) }) { Icon(Icons.Filled.Share, contentDescription = pluginString(Strings.share_link)) } }
    IconTip(pluginString(Strings.open_in_browser)) { IconButton(onClick = { outside(clean) }) { Icon(PostIcons.OpenInNew, contentDescription = pluginString(Strings.open_in_browser)) } }
}

/** The conversation's list; a picture opened in it is viewed among all the pictures shown in it. */
@Composable
private fun ConversationList(
    app: ThreadsApp,
    read: ThreadsConversation,
    state: Fetched<ThreadsConversation>,
    more: ThreadsMoreReplies,
    onTopic: ThreadsOnTopic,
    authorOnly: Boolean,
    onAuthorOnly: () -> Unit,
    searchingReplies: Boolean,
    replyQuery: String,
    onSearchToggle: () -> Unit,
    onReplyQuery: (String) -> Unit,
    onRetry: () -> Unit,
) {
    val order by app.replyOrder.collectAsState()
    var expanded by rememberSaveable { mutableStateOf(emptyList<String>()) }
    // The replies read in place under an unfinished thread, by the thread: only once Threads' own read of them is known.
    var deeper by remember(read.focus.id) { mutableStateOf(emptyMap<String, ThreadsReplyThread>()) }
    var loadingDeeper by remember(read.focus.id) { mutableStateOf(emptySet<String>()) }
    val conversation = remember(read, deeper) { read.withDeeper(deeper) }
    val scope = rememberCoroutineScope()
    val view = ThreadsThreadView(authorOnly, expanded.toSet(), order, query = replyQuery)
    val rows = remember(conversation, view) { conversation.replyRows(view) }
    val gallery = remember(conversation, rows) { conversation.ancestors + conversation.focus + conversation.continuation + rows.mapNotNull { (it as? ThreadsReplyRow.Post)?.post } }
    val list = rememberLazyListState()
    val searchFocus = remember { FocusRequester() }
    LaunchedEffect(searchingReplies) {
        if (!searchingReplies) return@LaunchedEffect
        val headerIndex = conversation.ancestors.size + 1 + conversation.continuation.size
        list.animateScrollToItem(headerIndex)
        runCatching { searchFocus.requestFocus() }
    }
    LandsOnFocus(list, conversation)
    ReadsMoreNear(list, more.paging, more.state)
    val scrolled = rememberReaderScrolled()
    AsksTopicAtTheEnd(list, conversation, scrolled.value, repliesPending = more.state.next != null, onTopic)
    CompositionLocalProvider(LocalThreadsGallery provides gallery) {
        RefreshableConversation(
            app, conversation, state, more, onTopic, list, Modifier.nestedScroll(scrolled.connection), view, rows, onRetry,
            onAuthorOnly = onAuthorOnly,
            searchingReplies = searchingReplies,
            searchFocus = searchFocus,
            loadingDeeper = loadingDeeper,
            onSearchToggle = onSearchToggle,
            onReplyQuery = onReplyQuery,
            onExpand = { chain -> expanded = expanded + chain.first().id },
            onCollapse = { chain -> expanded = expanded - chain.first().id },
            onContinue = { row ->
                val last = row.continuesAt
                val under = row.chain.first().id
                when {
                    last == null || under in loadingDeeper -> Unit
                    !app.direct.readsDeeperReplies -> app.openPost(last)
                    else -> {
                        loadingDeeper = loadingDeeper + under
                        scope.launch {
                            try {
                                val brought = attempt { app.nextPage { app.direct.deeperReplies(last) } }
                                val all = brought?.let { deeper[under]?.then(it) ?: it }
                                if (all != null && read.withDeeper(deeper).brings(all)) {
                                    deeper = deeper + (under to all)
                                    expanded = expanded + under
                                } else {
                                    app.openPost(last)
                                }
                            } finally {
                                loadingDeeper = loadingDeeper - under
                            }
                        }
                    }
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RefreshableConversation(
    app: ThreadsApp,
    conversation: ThreadsConversation,
    state: Fetched<ThreadsConversation>,
    more: ThreadsMoreReplies,
    onTopic: ThreadsOnTopic,
    list: LazyListState,
    scrolling: Modifier,
    view: ThreadsThreadView,
    rows: List<ThreadsReplyRow>,
    onRetry: () -> Unit,
    onAuthorOnly: () -> Unit,
    searchingReplies: Boolean,
    searchFocus: FocusRequester,
    loadingDeeper: Set<String>,
    onSearchToggle: () -> Unit,
    onReplyQuery: (String) -> Unit,
    onExpand: (List<ThreadsPost>) -> Unit,
    onCollapse: (List<ThreadsPost>) -> Unit,
    onContinue: (ThreadsReplyRow.OnWeb) -> Unit,
) {
    // Pulling shows its own spinner; what was kept shown while the page is read first says "updating" instead.
    val fresh = state.value?.loaded == true
    PullToRefreshBox(isRefreshing = state.loading && fresh, onRefresh = onRetry, modifier = Modifier.fillMaxSize()) {
        PluginReadingColumn(PaddingValues(bottom = 24.dp), list) { column -> LazyColumn(state = list, modifier = Modifier.fillMaxSize().then(scrolling), contentPadding = column) {
            threadRows(app, conversation)
            statusRows(conversation, state, onRetry)
            if (conversation.replies.isNotEmpty()) {
                item(key = "replies-header") { RepliesHeader(app, conversation, view, onAuthorOnly, searchingReplies, onSearchToggle) }
                if (searchingReplies) {
                    item(key = "replies-search") {
                        OutlinedTextField(
                            value = view.query,
                            onValueChange = onReplyQuery,
                            singleLine = true,
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            placeholder = { Text(pluginString(Strings.search_replies_hint)) },
                            trailingIcon = {
                                IconTip(pluginString(Strings.clear)) {
                                    IconButton(onClick = { if (view.query.isNotEmpty()) onReplyQuery("") else onSearchToggle() }) {
                                        Icon(Icons.Filled.Clear, contentDescription = pluginString(Strings.clear))
                                    }
                                }
                            },
                            keyboardOptions = ThreadsFilterKeys.options,
                            keyboardActions = ThreadsFilterKeys.actions(),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).focusRequester(searchFocus),
                        )
                    }
                }
                if (rows.isEmpty() && view.query.isNotBlank()) {
                    item(key = "replies-no-match") { MessageText(pluginString(Strings.empty_filter)) }
                } else {
                    replyRows(app, rows, onExpand, onCollapse, byAuthor = conversation::byAuthor, onContinue = onContinue, loadingDeeper = loadingDeeper)
                }
            }
            moreFoot("replies", more.state) { more.paging.retry() }
            if (conversation.moreReplies && (more.state.onWeb || !more.state.paged)) moreRepliesOnWeb(conversation.focus.url)
            fromAuthorRows(app, conversation.focus.handle, conversation.fromAuthor)
            ThreadsBeside.topicOf(conversation)?.let { topic ->
                onTopicRows(app, topic, onTopic.found, ThreadsBeside.onTopic(conversation, onTopic.posts)) { onTopic.beside.ask(topic) }
            }
        } }
        if (conversation.replies.isNotEmpty()) {
            ReloadStatus(
                state.loading,
                state.problem?.let { ThreadsFailures.post(it, currentLanguage()) },
                onRetry,
                updating = !fresh,
                retryAfter = state.problem?.let(ThreadsFailures::retryBlockedUntil),
            )
        }
    }
}

/** The reply threads after the page's own, and where reading them stands. */
private class ThreadsMoreReplies(val paging: ThreadsPaging<ThreadsReplyThread>, val state: ThreadsPagingState<ThreadsReplyThread>)

/** "More on …": what reads it, what it found, and the found posts the reader did not hide or mute. */
private class ThreadsOnTopic(val beside: ThreadsTopicBeside, val found: ThreadsTopicBeside.Found?, val posts: List<ThreadsPost>)

/** Whether the reader has scrolled the list themselves (a drag, a wheel), which landing on the opened post does not count as. */
private class ReaderScrolled {
    var value by mutableStateOf(false)
    val connection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (source == NestedScrollSource.UserInput && available != Offset.Zero) value = true
            return Offset.Zero
        }
    }
}

@Composable
private fun rememberReaderScrolled(): ReaderScrolled = remember { ReaderScrolled() }

/**
 * Reads "More on …" once the reader scrolled to its heading at the end of
 * the conversation ([ThreadsBeside.asksTopic]); opening a conversation, or
 * landing on its post, asks nothing.
 */
@Composable
private fun AsksTopicAtTheEnd(list: LazyListState, conversation: ThreadsConversation, scrolled: Boolean, repliesPending: Boolean, onTopic: ThreadsOnTopic) {
    val topic = ThreadsBeside.topicOf(conversation)
    if (topic == null || onTopic.found != null) return
    LaunchedEffect(list, topic, scrolled, repliesPending, conversation.loaded) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.any { it.key == ON_TOPIC_KEY } }
            .first { endShown -> ThreadsBeside.asksTopic(conversation, endShown, scrolled, repliesPending) }
        onTopic.beside.ask(topic)
    }
}

/** With posts above it, the opened post is brought to the top once, as X opens a reply. */
@Composable
private fun LandsOnFocus(list: LazyListState, conversation: ThreadsConversation) {
    var landed by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(conversation.ancestors.size) {
        if (!landed && conversation.ancestors.isNotEmpty()) {
            landed = true
            list.scrollToItem(conversation.ancestors.size)
        }
    }
}

/** The posts it answers, the post, and its author's continuation, joined by rails. */
private fun LazyListScope.threadRows(app: ThreadsApp, conversation: ThreadsConversation) {
    if (conversation.focusIsStub && !conversation.loaded) {
        item(key = "focus-loading") { PluginFeedSkeleton(count = 1) }
        return
    }
    val chain = conversation.ancestors + conversation.focus + conversation.continuation
    val focusAt = conversation.ancestors.size
    itemsIndexed(chain, key = { index, post -> "chain:$index:${post.id}" }, contentType = { _, _ -> "post" }) { index, post ->
        ThreadsPostCard(
            app,
            post,
            openOnTap = index != focusAt,
            focal = index == focusAt,
            connectTop = index > 0,
            connectBottom = index < chain.size - 1,
        )
    }
}

/** While there are no replies: reading, why the page could not be read, or that it has none, with the post on the web. With replies, [ReloadStatus] says it. */
private fun LazyListScope.statusRows(conversation: ThreadsConversation, state: Fetched<ThreadsConversation>, onRetry: () -> Unit) {
    val problem = state.problem
    when {
        conversation.replies.isNotEmpty() -> Unit
        state.loading -> item(key = "loading") { LoadingRow() }
        problem != null -> item(key = "problem") { RetryMessage(ThreadsFailures.post(problem, currentLanguage()), onRetry) }
        conversation.loaded -> item(key = "no-replies") { NoReplies(conversation.focus.url) }
    }
}

@Composable
private fun NoReplies(url: String?) {
    val outside = rememberOpenOutside()
    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        NoteText(pluginString(Strings.replies_empty))
        if (url != null) {
            TextButton(onClick = { outside(url) }) {
                Icon(PostIcons.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(pluginString(Strings.open_in_browser), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** "Replies", the author's own replies alone when there are any, the order, and a search toggle for loaded replies. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RepliesHeader(
    app: ThreadsApp,
    conversation: ThreadsConversation,
    view: ThreadsThreadView,
    onAuthorOnly: () -> Unit,
    searchingReplies: Boolean,
    onSearchToggle: () -> Unit,
) {
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            pluginString(Strings.replies),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.CenterVertically).semantics { heading() },
        )
        if (conversation.authorReplies.isNotEmpty()) {
            PluginFilterChip(pluginString(Strings.author_replies), selected = view.authorOnly, onClick = onAuthorOnly)
        }
        OrderMenu(view.order) { app.replyOrder.value = it }
        if (conversation.replyCount >= 4 || searchingReplies || view.query.isNotBlank()) {
            IconTip(pluginString(Strings.search_replies_hint)) {
                IconButton(onClick = onSearchToggle) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = pluginString(Strings.search_replies_hint),
                        tint = if (searchingReplies || view.query.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** The orders a Threads page's replies offer: Meta's own (Relevant), Recent and Oldest. */
@Composable
private fun OrderMenu(order: ThreadsReplyOrder, onOrder: (ThreadsReplyOrder) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val color = MaterialTheme.colorScheme.primary
    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.heightIn(min = 48.dp)) {
            Icon(orderIcon(order), contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
            Text(pluginString(orderLabel(order)), color = color, modifier = Modifier.padding(start = 6.dp))
            Icon(Icons.Filled.ArrowDropDown, contentDescription = pluginString(Strings.sort_order), tint = color)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ThreadsReplyOrder.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(pluginString(orderLabel(option))) },
                    leadingIcon = { Icon(orderIcon(option), contentDescription = null) },
                    trailingIcon = if (option == order) { { Icon(Icons.Filled.Check, contentDescription = null) } } else null,
                    onClick = {
                        open = false
                        if (option != order) onOrder(option)
                    },
                )
            }
        }
    }
}

private fun orderLabel(order: ThreadsReplyOrder): PluginText = when (order) {
    ThreadsReplyOrder.TOP -> Strings.sort_relevant
    ThreadsReplyOrder.NEWEST -> Strings.recent
    ThreadsReplyOrder.OLDEST -> Strings.sort_oldest
    ThreadsReplyOrder.MOST_LIKED -> Strings.sort_most_liked
}

private fun orderIcon(order: ThreadsReplyOrder): ImageVector = when (order) {
    ThreadsReplyOrder.TOP -> PostIcons.Sparkle
    ThreadsReplyOrder.NEWEST -> PostIcons.Schedule
    ThreadsReplyOrder.OLDEST -> PostIcons.History
    ThreadsReplyOrder.MOST_LIKED -> ThreadsHeart.Outlined
}

/** Which conversation the screen shows while its page is read. */
internal object ThreadsConversationView {
    /** The page as read; until then what was kept of it last time; else the tapped card (or the link's stub) alone. */
    fun shown(read: ThreadsConversation?, kept: ThreadsConversation?, seed: ThreadsPost): ThreadsConversation = when {
        read?.loaded == true -> read
        kept != null -> kept
        else -> read ?: ThreadsConversation.seed(seed)
    }

    /**
     * [conversation] without what the reader muted or hid on this device
     * ([ThreadsFeedOptions.replies]): among its replies and the posts Threads
     * suggests beside it. The post that was opened, what it answers and its
     * author's own thread stay whole: the reader asked for them.
     */
    fun quieted(conversation: ThreadsConversation, options: ThreadsFeedOptions): ThreadsConversation =
        if (!options.hidesSome) conversation else conversation.copy(replies = options.replies(conversation.replies), fromAuthor = options.unhidden(conversation.fromAuthor))
}
