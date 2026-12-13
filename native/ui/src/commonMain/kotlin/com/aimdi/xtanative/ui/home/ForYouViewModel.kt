package com.aimdi.xtanative.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aimdi.xtanative.core.feed.FeedKeys
import com.aimdi.xtanative.core.feed.FeedStops
import com.aimdi.xtanative.core.feed.FirstPageAction
import com.aimdi.xtanative.core.feed.ForYou
import com.aimdi.xtanative.core.feed.ForYouPage
import com.aimdi.xtanative.core.feed.HomeReads
import com.aimdi.xtanative.core.feed.ReadPosition
import com.aimdi.xtanative.core.x.XAccount
import com.aimdi.xtanative.core.x.model.XThread
import com.aimdi.xtanative.data.AppGraph
import com.aimdi.xtanative.data.Problem
import com.aimdi.xtanative.store.settings.AccountPrefs
import com.aimdi.xtanative.store.settings.PostsPrefs
import com.aimdi.xtanative.ui.feed.FeedTrail
import com.aimdi.xtanative.ui.group.GroupFeedPaging
import com.aimdi.xtanative.ui.group.ReadMarks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Cached For you state shared across Home and Deck within one run of the app so switching surfaces does not re-fetch every account's HomeTimeline. */
class ForYouSessionCache(
    private val ttlMillis: Long = TTL_MILLIS,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    data class Kept(
        val key: String,
        val threads: List<XThread>,
        val cursor: String?,
        val stops: FeedStops,
        val at: Long,
    )

    @Volatile
    private var kept: Kept? = null

    fun read(key: String): Kept? {
        val current = kept ?: return null
        if (current.key != key) return null
        if (clock() - current.at !in 0 until ttlMillis) return null
        return current
    }

    fun keep(key: String, threads: List<XThread>, cursor: String?, stops: FeedStops) {
        kept = Kept(key, threads, cursor, stops, clock())
    }

    fun clear() {
        kept = null
    }

    companion object {
        const val TTL_MILLIS = 2 * 60_000L
    }
}

data class ForYouUi(
    val threads: List<XThread> = emptyList(),
    val refreshing: Boolean = false,
    val loadingMore: Boolean = false,
    val hasMore: Boolean = false,
    /** Nothing to show, and why. */
    val problem: Problem? = null,
    /** A refresh failed over what is shown. */
    val notice: Problem? = null,
    val moreProblem: Problem? = null,
    /** There is no X account to read For you with: XTA's missing-account state. */
    val noAccount: Boolean = false,
    /** X has answered since the tab opened. */
    val answered: Boolean = false,
    /** Zen mode stopped the feed after its pages: "That's everything for now". */
    val paused: Boolean = false,
    /** Grows when a refresh the reader asked for put new posts on top: back to the top then. */
    val toTop: Int = 0,
    /** Settings › Posts › Remember reading position: the timeline keeps where the reader left off. */
    val tracks: Boolean = false,
    /** The last read post as the timeline opened: the divider stays where it was for the whole visit. */
    val lastSeen: ReadPosition? = null,
    /** Back to the last read post, once, when the first page has posts above it: the divider's row. */
    val jump: Int? = null,
    /** The posts a refresh brought while the reader was down the list, which wait for them: what the new-posts pill counts. */
    val newPosts: Int = 0,
) {
    /** Where "You're caught up" goes: above the first read post, when something new sits above it. */
    val divider: Int? get() = GroupFeedPaging.dividerIndex(threads, lastSeen, tracks, catchUp = false)
}

/**
 * For you (XTA's `x` source, its X timeline): the home timelines of the X
 * accounts left on in Home feed accounts, merged newest first, without
 * replies and without the posts of the groups kept off the home feeds, and in
 * zen mode paused after its pages. It mixes in no other network: the plugins'
 * home-timeline posts join Following alone. With Settings › Posts › Remember
 * reading position it keeps where the reader left off (_for_you.dart): the
 * divider over the posts read before, the timeline opened at it, and the
 * newest post read from the top recorded, whose mark the unread dot compares.
 */
class ForYouViewModel(
    private val graph: AppGraph,
    private val reads: HomeReads = HomeReads { account, cursor, count -> graph.client.homeTimeline(account, cursor, count) },
) : ViewModel() {
    private val state = MutableStateFlow(ForYouUi())
    val ui: StateFlow<ForYouUi> = state.asStateFlow()

    private data class Shape(val accounts: List<XAccount>, val off: Set<String>, val excluded: Set<String>, val pageCap: Int?, val tracks: Boolean) {
        val cacheKey: String
            get() = listOf(
                accounts.map { it.id }.sorted().joinToString(","),
                off.sorted().joinToString(","),
                excluded.sorted().joinToString(","),
                pageCap?.toString().orEmpty(),
            ).joinToString("|")
    }

    private val marks = ReadMarks(graph.feedCache(ReadMarks.key(FeedKeys.FOR_YOU)))
    private var shape: Shape? = null
    private var cursor: String? = null
    private var stops = FeedStops()
    private var refreshJob: Job? = null
    private var pending: Job? = null
    private var resets = 0

    /** The divider is placed once per visit, on the first page that has posts above the last read one. */
    private var placed = false
    private var atTop = true

    /** A first page read while the reader was down the list with posts on screen: shown once they are back at the top or ask for it. */
    private var held: ForYouPage? = null

    init {
        viewModelScope.launch { retryWhenBackOnline() }
        viewModelScope.launch {
            state.update { it.copy(lastSeen = marks.position()) }
            combine(graph.sessions.state.filterNotNull(), graph.settings.settings) { session, settings ->
                Shape(
                    accounts = session.accounts,
                    off = settings[AccountPrefs.disabledAccountIds].toSet(),
                    excluded = session.excludedFromFollowing,
                    pageCap = ForYouRules.pageCap(settings[PostsPrefs.zenMode], settings[PostsPrefs.zenPageCap]),
                    tracks = settings[PostsPrefs.rememberReadingPosition],
                )
            }.distinctUntilChanged().collect { next ->
                val first = shape == null
                shape = next
                state.update { it.copy(tracks = next.tracks) }
                // A burst of toggles (disabling/enabling several accounts) makes one reload, never held.
                if (first) {
                    val kept = graph.forYouSession.read(next.cacheKey)
                    if (kept != null) {
                        reuse(kept, next)
                    } else {
                        reload(byReader = false, mayHold = false)
                    }
                } else {
                    pending?.cancel()
                    pending = viewModelScope.launch {
                        delay(CHANGE_DEBOUNCE_MILLIS)
                        reload(byReader = false, mayHold = false)
                    }
                }
            }
        }
    }

    /** Reads again once the connection is back, when For you said there was none. */
    private suspend fun retryWhenBackOnline() {
        graph.online.collect { online ->
            if (!online) return@collect
            refreshJob?.join()
            val now = state.value
            if (now.problem == Problem.Offline || now.notice == Problem.Offline) refresh(byReader = false)
        }
    }

    /**
     * The newest page, in place of what is shown; [byReader] is a pull, which
     * also goes back to the top. One the reader did not ask for, while they
     * are down the list, waits for them ([showNew]), so nothing moves under
     * their eyes, as Following holds what its plugins bring.
     */
    fun refresh(byReader: Boolean = true) {
        if (state.value.refreshing) return
        reload(byReader, mayHold = !byReader)
    }

    private fun reuse(kept: ForYouSessionCache.Kept, shape: Shape) {
        stops = kept.stops
        cursor = kept.cursor
        placed = true
        graph.posts.remember(kept.threads)
        state.update {
            it.copy(
                threads = kept.threads,
                refreshing = false,
                answered = true,
                hasMore = kept.cursor != null && kept.stops.pause == null,
                paused = kept.stops.pause != null,
                tracks = shape.tracks,
            )
        }
    }

    /** [refresh]; [mayHold] lets a page read while the reader is down the
     * list wait for them. Until a page is shown ([show]), the next pages
     * under what is shown still load and are kept.
     */
    private fun reload(byReader: Boolean, mayHold: Boolean) {
        val shape = shape ?: return
        // A pull always reads the network. Keep the last working page until show() replaces it.
        pending?.cancel()
        refreshJob?.cancel()
        held = null
        state.update { it.copy(newPosts = 0) }
        if (shape.accounts.isEmpty()) {
            resets++
            state.value = ForYouUi(noAccount = true, answered = true)
            return
        }
        refreshJob = viewModelScope.launch {
            state.update { it.copy(refreshing = true, problem = null, notice = null, moreProblem = null, noAccount = false) }
            val page = try {
                read(shape, null)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                val problem = Problem.of(error)
                state.update { it.copy(refreshing = false, problem = problem.takeIf { _ -> it.threads.isEmpty() }, notice = problem.takeIf { _ -> it.threads.isNotEmpty() }) }
                return@launch
            }
            if (mayHold && !atTop && state.value.threads.isNotEmpty()) {
                held = page
                state.update { it.copy(refreshing = false, newPosts = ForYouRules.newCount(it.threads, page.threads)) }
                return@launch
            }
            show(page, shape, byReader)
        }
    }

    /** [page] as the first page, in place of what is shown; [byReader] goes back to the top. */
    private suspend fun show(page: ForYouPage, shape: Shape, byReader: Boolean) {
        // A next page still on its way belongs under what this replaces: dropped.
        resets++
        val step = FeedStops(pageCap = shape.pageCap).page(page.threads, first = true, isSeen = null, hasMore = page.next != null)
        stops = step.stops
        cursor = page.next
        graph.posts.remember(step.shown)
        graph.forYouSession.keep(shape.cacheKey, step.shown, page.next, stops)
        val action = firstPageAction(step.shown, shape.tracks)
        state.update {
            it.copy(
                threads = step.shown,
                refreshing = false,
                loadingMore = false,
                moreProblem = null,
                answered = true,
                hasMore = page.next != null && stops.pause == null,
                paused = stops.pause != null,
                toTop = if (byReader) it.toTop + 1 else it.toTop,
                jump = (action as? FirstPageAction.RestoreToBoundary)?.index ?: it.jump,
            )
        }
        if (shape.tracks) step.shown.firstOrNull()?.let { marks.noteNewest(it) }
        if (action is FirstPageAction.RecordPosition) marks.record(action.thread, System.currentTimeMillis())
    }

    /**
     * What a refresh held while the reader was down the list, shown at the
     * top of the list: the new-posts pill tapped, or the reader back at the
     * top, where the posts kept in view would otherwise hide the new ones above.
     */
    fun showNew() {
        val page = held ?: return
        val shape = shape ?: return
        held = null
        state.update { it.copy(newPosts = 0, loadingMore = false) }
        refreshJob = viewModelScope.launch { show(page, shape, byReader = true) }
    }

    /** What a first page does with the read position: back to the divider once per visit, else a record while the reader is at the top. */
    private fun firstPageAction(threads: List<XThread>, tracks: Boolean): FirstPageAction? {
        if (!tracks) return null
        val action = FirstPageAction.of(threads, state.value.lastSeen, placed, sessionOffset = null, atTop = atTop)
        placed = true
        return action
    }

    /** The next page under what is shown, stepping past a few filtered or overlapping pages before ending. */
    fun loadMore() {
        val shape = shape ?: return
        val from = cursor
        val now = state.value
        if (from == null || now.loadingMore || !now.hasMore || now.refreshing) return
        val run = resets
        viewModelScope.launch {
            state.update { it.copy(loadingMore = true, moreProblem = null) }
            val known = now.threads.mapTo(HashSet()) { it.id }
            var currentCursor: String? = from
            var lastPage = ForYouPage(emptyList(), null)
            var fresh = emptyList<XThread>()
            var looked = 0
            try {
                do {
                    val page = read(shape, currentCursor)
                    if (run != resets) return@launch
                    lastPage = page
                    fresh = page.threads.filter { it.id !in known }
                    val next = page.next?.takeIf { it.isNotEmpty() && it != currentCursor }
                    currentCursor = next
                    cursor = next
                    looked++
                } while (fresh.isEmpty() && currentCursor != null && looked < MAX_EMPTY_PAGES)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                if (run == resets) state.update { it.copy(loadingMore = false, moreProblem = Problem.of(error)) }
                return@launch
            }
            val next = currentCursor
            val step = stops.page(lastPage.threads, first = false, isSeen = null, hasMore = next != null)
            stops = step.stops
            cursor = next
            graph.posts.remember(step.shown)
            state.update {
                val threads = ForYouRules.appended(it.threads, step.shown)
                val grew = threads.size > it.threads.size
                it.copy(
                    threads = threads,
                    loadingMore = false,
                    hasMore = (grew || looked < MAX_EMPTY_PAGES) && next != null && stops.pause == null,
                    paused = stops.pause != null,
                )
            }
            graph.forYouSession.keep(shape.cacheKey, state.value.threads, next, stops)
        }
    }

    /** Zen mode's "Load more anyway": past the pause, then on reading. */
    fun readOn() {
        if (!stops.canContinue) return
        val step = stops.resume()
        stops = step.stops
        state.update { it.copy(threads = ForYouRules.appended(it.threads, step.shown), paused = false, hasMore = cursor != null) }
        loadMore()
    }

    /** Whether the reader is at the top: back there, everything loaded counts as read. */
    fun atTop(top: Boolean) {
        if (top == atTop) return
        atTop = top
        if (top) showNew()
        val now = state.value
        if (!top || !now.tracks) return
        ReadPosition.newestRecordable(now.threads)?.let { viewModelScope.launch { marks.record(it, System.currentTimeMillis()) } }
    }

    fun jumped() = state.update { it.copy(jump = null) }

    /** Puts the reader at the thread showing post [id] when the list shows again: the post a walk through the timeline from an opened one ended on. */
    fun showOnReturn(id: String) = state.update { now -> FeedTrail.threadOf(now.threads, id)?.let { now.copy(jump = it) } ?: now }

    fun dismissNotice() = state.update { it.copy(notice = null) }

    private suspend fun read(shape: Shape, cursor: String?): ForYouPage {
        val page = ForYou.page(shape.accounts, shape.off, cursor, reads, ForYouRules.PAGE_SIZE, shape.excluded)
        return page.copy(threads = ForYouRules.withoutReplies(page.threads))
    }

    companion object {
        /** Coalesces rapid account or settings toggles into a single For you reload. */
        const val CHANGE_DEBOUNCE_MILLIS = 600L
        private const val MAX_EMPTY_PAGES = 3
    }
}
