package com.aimdi.xtanative.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.aimdi.xtanative.core.feed.MergedTimeline
import com.aimdi.xtanative.core.feed.TimelineSource
import com.aimdi.xtanative.core.feed.moreAfterFailure
import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.session.ProfileRefresh
import com.aimdi.xtanative.core.session.Session
import com.aimdi.xtanative.core.x.model.XThread
import com.aimdi.xtanative.core.x.model.XTimelinePage
import com.aimdi.xtanative.core.x.model.XUser
import com.aimdi.xtanative.data.AppGraph
import com.aimdi.xtanative.data.Problem
import com.aimdi.xtanative.store.follows.RememberedFollows
import com.aimdi.xtanative.store.offline.KeptProfile
import com.aimdi.xtanative.store.saved.ArchiveFilter
import com.aimdi.xtanative.store.saved.ProfileFilters
import com.aimdi.xtanative.store.saved.XtaTweetJson
import com.aimdi.xtanative.store.saved.profileArchive
import com.aimdi.xtanative.store.settings.GeneralPrefs
import com.aimdi.xtanative.store.settings.ProfileTab as StoredTab
import com.aimdi.xtanative.ui.history.HistoryRecorder
import com.aimdi.xtanative.ui.media.MediaGridItem
import com.aimdi.xtanative.ui.media.MediaGridItems
import com.aimdi.xtanative.ui.post.cached
import com.aimdi.xtanative.ui.post.page
import com.aimdi.xtanative.ui.saved.KeepNotice
import com.aimdi.xtanative.ui.saved.KeepNotices
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TabUi(
    val threads: List<XThread> = emptyList(),
    /** The media grid's tiles, for the Media tab. */
    val tiles: List<MediaGridItem> = emptyList(),
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val problem: Problem? = null,
    val loadingMore: Boolean = false,
    val moreProblem: Problem? = null,
    val hasMore: Boolean = false,
)

data class ProfileUi(
    val user: XUser? = null,
    /** Read from X, not only what a post said of its author. */
    val complete: Boolean = false,
    val loading: Boolean = true,
    val problem: Problem? = null,
    /** What X said of a profile it will not show: the page, as a retry cannot change it. */
    val failure: ProfileFailure? = null,
    val tab: ProfileTab = ProfileTab.POSTS,
    val tabs: Map<ProfileTab, TabUi> = emptyMap(),
    /** The pinned post, above the others in Posts. */
    val pinned: List<XThread> = emptyList(),
    val postsFilter: PostsFilter = PostsFilter.ALL,
    val mediaFilter: MediaFilter = MediaFilter.ALL,
    val archiveFilter: ArchiveFilter = ArchiveFilter.ALL,
    /** The reader's private note on the account. */
    val note: String = "",
    val filters: ProfileFilters = ProfileFilters(),
    /** A pull is reading the profile again from X. */
    val refreshing: Boolean = false,
) {
    fun of(tab: ProfileTab): TabUi = tabs[tab] ?: TabUi()

    val repostsHidden: Boolean get() = user?.let { filters.repostsHidden(it.id) } == true
    val repliesHidden: Boolean get() = user?.let { filters.repliesHidden(it.id) } == true
}

/** How the account is followed here: in XTA Native alone, never on X; its feed cap; who of the follows follows it. */
data class FollowUi(
    val followed: Boolean = false,
    val inFeed: Boolean = true,
    /** XTA's "Max posts per feed load" for it, when followed. */
    val maxPosts: Int? = null,
    val followedBy: FollowedBy = FollowedBy(),
) {
    companion object {
        fun of(session: Session, userId: String?, screenName: String, remembered: Map<String, RememberedFollows> = emptyMap()): FollowUi {
            val account = userId?.let(session::followed) ?: session.following.firstOrNull { it.screenName.equals(screenName, ignoreCase = true) }
            return FollowUi(
                followed = account != null,
                inFeed = account?.inFeed ?: true,
                maxPosts = account?.let { QuietAccount.choiceOf(session.postCaps[it.id]) },
                followedBy = userId?.let { FollowedBy.of(it, remembered, session.following) } ?: FollowedBy(),
            )
        }
    }
}

/**
 * A profile (profile.dart): its name and picture at once from the feed, then
 * the rest from X; four tabs read as they are opened, each with its filter,
 * the device's Saved among them; the reader's note and feed filters for it.
 * Posts holds what it posted and what it reposted, in time order, as XTA
 * shows them; X keeps the two apart.
 *
 * The account is read by [userId] when the caller knows it, so a renamed
 * account still opens, else by [screenName]; the copy kept on the device
 * shows with its tabs at once while X is asked again. [openingTab] is the
 * tab a link named, before the reader's default.
 */
internal class ProfileViewModel(
    private val graph: AppGraph,
    private val screenName: String,
    private val userId: String? = null,
    private val openingTab: ProfileTab? = null,
    private val reads: ProfileReads = graph.client.profileReads(),
    /** Whether opening it adds it to History: a Deck column showing its posts is not opening it. */
    private val records: Boolean = true,
) : ViewModel() {
    private val state = MutableStateFlow(ProfileUi(user = graph.posts.user(screenName)?.takeIf { userId == null || it.id == userId }))
    val ui: StateFlow<ProfileUi> = state.asStateFlow()

    val follow: StateFlow<FollowUi> =
        combine(graph.sessions.state.filterNotNull(), state.map { it.user?.id ?: userId }.distinctUntilChanged()) { session, id ->
            FollowUi.of(session, id, screenName, graph.follows.remembered())
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            // From the session already read, so Follow never flashes before Following.
            FollowUi.of(graph.sessions.state.value ?: Session(), state.value.user?.id ?: userId, screenName),
        )

    private var posts: MergedTimeline? = null
    private val tabLock = Any()
    private val cursors = HashMap<ProfileTab, String?>()
    private val seenTiles = HashSet<String>()
    private val jobs = HashMap<ProfileTab, Job>()
    private val tabRuns = HashMap<ProfileTab, Int>()

    @Volatile
    private var pinned: List<XThread> = emptyList()

    /** The ids X names as pinned on the profile: a kept first page no longer says which they are. */
    @Volatile
    private var pinnedIds: Set<String> = emptySet()

    /** A pull reads X again, past the pages kept on the device. */
    @Volatile
    private var bypassCache = false

    /** Which load is the current one: a late answer to an older load changes nothing. */
    private var loadRun = 0

    init {
        viewModelScope.launch {
            val opening = openingTab ?: ProfileTab.opening(runCatching { graph.settings.get(GeneralPrefs.defaultProfileTab) }.getOrNull() ?: StoredTab.POSTS)
            state.update { it.copy(tab = opening) }
            load()
        }
        viewModelScope.launch { graph.profileFilters.filters().let { filters -> state.update { it.copy(filters = filters) } } }
    }

    /** The profile and its tab read again from X, as a pull asks. */
    fun refresh() {
        if (state.value.refreshing) return
        bypassCache = true
        state.update { it.copy(refreshing = true) }
        load()
    }

    /**
     * The profile from X. Opened for the first time, the copy kept on the
     * device shows first with its tabs; when X then fails, that copy stays
     * with the problem above its tabs.
     */
    fun load() {
        val run = ++loadRun
        viewModelScope.launch {
            state.update { it.copy(loading = true, problem = null, failure = null) }
            val kept = if (state.value.complete) null else kept()
            if (run != loadRun) return@launch
            if (kept != null) show(kept.user, kept.pinned, reloadTabs = true)
            try {
                val (user, pins) = if (userId != null) reads.profileById(userId) else reads.profile(screenName)
                if (run != loadRun) return@launch
                graph.keep { graph.keptProfiles.remember(user, pins) }
                refreshFollowed(user)
                show(user, pins, reloadTabs = kept?.user?.id != user.id)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                if (run != loadRun) return@launch
                val failure = ProfileFailure.of(error)
                bypassCache = false
                state.update {
                    when {
                        it.complete -> it.copy(loading = false, refreshing = false, problem = Problem.of(error))
                        else -> it.copy(loading = false, refreshing = false, failure = failure, problem = if (failure == null) Problem.of(error) else null)
                    }
                }
            }
        }
    }

    private suspend fun kept(): KeptProfile? = runCatching {
        if (userId != null) graph.keptProfiles.byId(userId) else graph.keptProfiles.byName(screenName)
    }.getOrNull()

    /** [user] on the page; with [reloadTabs], its tabs read afresh, else the ones shown stay. */
    private suspend fun show(user: XUser, pins: List<String>, reloadTabs: Boolean) {
        pinnedIds = pins.toSet()
        graph.posts.remember(user)
        if (records) HistoryRecorder.profile(graph, user)
        val note = runCatching { graph.profileNotes.of(user.id)?.note }.getOrNull().orEmpty()
        if (!reloadTabs) {
            state.update { it.copy(user = user, note = note, complete = true, loading = false) }
            return
        }
        synchronized(tabLock) {
            jobs.values.forEach { it.cancel() }
            jobs.clear()
            cursors.clear()
            tabRuns.clear()
        }
        posts = null
        state.update { it.copy(user = user, note = note, complete = true, loading = false, tabs = emptyMap()) }
        val initialTab = state.value.tab
        val current = state.value.of(initialTab)
        if (!current.loaded && !current.loading) loadTab(initialTab)
    }

    /** A followed account's handle, name and picture as X now gives them (subscriptions.refreshProfiles). */
    private suspend fun refreshFollowed(user: XUser) {
        val session = graph.sessions.state.value ?: return
        if (ProfileRefresh.refreshed(session.following, listOf(user)).isNotEmpty()) graph.sessions.update { it.withProfilesFrom(listOf(user)) }
    }

    fun select(tab: ProfileTab) {
        state.update { it.copy(tab = tab) }
        val now = state.value.of(tab)
        if (!now.loaded && !now.loading) loadTab(tab)
    }

    fun selectPosts(filter: PostsFilter) = refilter(ProfileTab.POSTS) { it.copy(postsFilter = filter) }

    fun selectMedia(filter: MediaFilter) = refilter(ProfileTab.MEDIA) { it.copy(mediaFilter = filter) }

    fun selectArchive(filter: ArchiveFilter) = refilter(ProfileTab.SAVED) { it.copy(archiveFilter = filter) }

    private fun refilter(tab: ProfileTab, change: (ProfileUi) -> ProfileUi) {
        state.update { change(it).copy(tabs = it.tabs - tab) }
        if (tab == ProfileTab.POSTS) posts = null
        loadTab(tab)
    }

    /** Posts and reposts, merged; the pinned post is kept apart for the top. */
    private fun postsOf(userId: String) = MergedTimeline(
        listOf(
            TimelineSource("posts") { cursor -> ownPosts(userId, cursor) },
            TimelineSource("reposts") { cursor -> reposts(userId, cursor) },
        ),
    )

    private suspend fun ownPosts(userId: String, cursor: String?): XTimelinePage {
        val page = firstOrNext(ProfileCache.Timeline.POSTS, userId, cursor) { reads.userPosts(userId, it) }
        val pins = page.pinnedIds + pinnedIds
        if (cursor == null) pinned = page.threads.filter { it.id in pins }
        return page.copy(threads = page.threads.filterNot { it.id in pins })
    }

    private suspend fun reposts(userId: String, cursor: String?): XTimelinePage =
        firstOrNext(ProfileCache.Timeline.REPOSTS, userId, cursor) { reads.userReposts(userId, it) }

    private suspend fun replies(userId: String, cursor: String?): XTimelinePage =
        firstOrNext(ProfileCache.Timeline.REPLIES, userId, cursor) { reads.userReplies(userId, it) }

    /**
     * A page of one of the profile's timelines: the first from the device
     * when it was read in the last fifteen minutes, else from X and kept, and
     * at any age when X gives nothing; the others from X.
     */
    private suspend fun firstOrNext(timeline: ProfileCache.Timeline, userId: String, cursor: String?, read: suspend (String?) -> XTimelinePage): XTimelinePage {
        if (cursor != null) return read(cursor)
        val cache = graph.timelineCache
        val key = ProfileCache.key(userId, timeline)
        if (!bypassCache) cache.read(key, ProfileCache.MAX_AGE_MS)?.let { return it.page() }
        return try {
            read(null).also { cache.write(key, it.cached()) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            cache.readStale(key)?.page() ?: throw error
        }
    }

    private fun loadTab(tab: ProfileTab) {
        val user = state.value.user?.takeIf { state.value.complete } ?: return
        val run = synchronized(tabLock) {
            jobs[tab]?.cancel()
            cursors.remove(tab)
            val next = (tabRuns[tab] ?: 0) + 1
            tabRuns[tab] = next
            next
        }
        setTab(tab) { it.copy(loading = true, problem = null, moreProblem = null) }
        val job = viewModelScope.launch {
            try {
                when (tab) {
                    ProfileTab.POSTS -> loadPosts(user, run)
                    ProfileTab.REPLIES -> {
                        val (threads, more) = readThreads(tab, run, start = null, known = emptySet(), accepts = { true }) { replies(user.id, it) }
                        if (!isCurrentRun(tab, run)) return@launch
                        setTab(tab) { it.copy(threads = threads, hasMore = more, loading = false, loaded = true) }
                    }
                    ProfileTab.MEDIA -> {
                        seenTiles.clear()
                        val (tiles, more) = mediaPage(user, run, null)
                        if (!isCurrentRun(tab, run)) return@launch
                        setTab(tab) { it.copy(tiles = tiles, hasMore = more, loading = false, loaded = true) }
                    }
                    ProfileTab.SAVED -> {
                        val threads = archive(user)
                        if (!isCurrentRun(tab, run)) return@launch
                        setTab(tab) { it.copy(threads = threads, loading = false, loaded = true) }
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Failed) {
                if (isCurrentRun(tab, run)) setTab(tab) { it.copy(loading = false, problem = error.problem) }
            } catch (error: Throwable) {
                if (isCurrentRun(tab, run)) setTab(tab) { it.copy(loading = false, problem = Problem.of(error)) }
            } finally {
                if (isCurrentRun(tab, run)) {
                    // A pull reads past the kept pages of the tab it was made on; the next tab opened is kept again.
                    bypassCache = false
                    state.update { if (it.refreshing) it.copy(refreshing = false) else it }
                }
            }
        }
        synchronized(tabLock) { if (tabRuns[tab] == run) jobs[tab] = job }
    }

    /** The Posts tab under its filter: all of it merged, the own posts alone, or the reposts alone. */
    private suspend fun loadPosts(user: XUser, run: Int) {
        val filter = state.value.postsFilter
        val (threads, more) = when (filter) {
            PostsFilter.ALL -> postsOf(user.id).also { posts = it }.first().let { page ->
                if (page.threads.isEmpty() && pinned.isEmpty()) Problem.of(page.failures)?.let { throw Failed(it) }
                page.threads to page.hasMore
            }
            PostsFilter.POSTS -> readThreads(ProfileTab.POSTS, run, start = null, known = emptySet(), accepts = filter::accepts) { ownPosts(user.id, it) }
            PostsFilter.REPOSTS -> readThreads(ProfileTab.POSTS, run, start = null, known = emptySet(), accepts = filter::accepts) { reposts(user.id, it) }
        }
        if (!isCurrentRun(ProfileTab.POSTS, run)) return
        graph.posts.remember(threads + pinned)
        state.update { it.copy(pinned = if (filter == PostsFilter.REPOSTS) emptyList() else pinned) }
        setTab(ProfileTab.POSTS) { it.copy(threads = threads, hasMore = more, loading = false, loaded = true) }
    }

    fun loadMore() {
        val tab = state.value.tab
        val now = state.value.of(tab)
        val user = state.value.user ?: return
        val retry = now.moreProblem != null
        if (!now.loaded || now.loading || now.loadingMore || (!now.hasMore && !retry)) return
        val run = synchronized(tabLock) { tabRuns[tab] ?: 0 }
        setTab(tab) { it.copy(loadingMore = true, moreProblem = null) }
        val job = viewModelScope.launch {
            try {
                if (tab == ProfileTab.MEDIA) {
                    val (tiles, more) = mediaPage(user, run, cursorOf(tab))
                    if (!isCurrentRun(tab, run)) return@launch
                    setTab(tab) { it.copy(tiles = it.tiles + tiles, hasMore = more, loadingMore = false) }
                    return@launch
                }
                val filter = state.value.postsFilter
                val known = now.threads.mapTo(HashSet()) { thread -> thread.id }
                val (threads, more) = when {
                    tab == ProfileTab.POSTS && filter == PostsFilter.ALL -> {
                        val timeline = posts ?: run {
                            setTab(tab) { it.copy(loadingMore = false, hasMore = false) }
                            return@launch
                        }
                        moreAll(timeline, retry)
                    }
                    tab == ProfileTab.POSTS && filter == PostsFilter.POSTS ->
                        readThreads(tab, run, cursorOf(tab), known, filter::accepts) { ownPosts(user.id, it) }
                    tab == ProfileTab.POSTS ->
                        readThreads(tab, run, cursorOf(tab), known, filter::accepts) { reads.userReposts(user.id, it) }
                    else ->
                        readThreads(tab, run, cursorOf(tab), known, { true }) { reads.userReplies(user.id, it) }
                }
                if (!isCurrentRun(tab, run)) return@launch
                graph.posts.remember(threads)
                setTab(tab) {
                    val existing = it.threads.mapTo(HashSet()) { thread -> thread.id }
                    val fresh = threads.filter { thread -> thread.id !in existing && (tab != ProfileTab.POSTS || filter.accepts(thread)) }
                    it.copy(threads = it.threads + fresh, hasMore = more, loadingMore = false)
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Failed) {
                if (isCurrentRun(tab, run)) setTab(tab) { it.copy(loadingMore = false, moreProblem = error.problem) }
            } catch (error: Throwable) {
                if (isCurrentRun(tab, run)) setTab(tab) { it.copy(loadingMore = false, moreProblem = Problem.of(error)) }
            }
        }
        synchronized(tabLock) { if (tabRuns[tab] == run) jobs[tab] = job }
    }

    /** The next page of Posts (All): retries failed sources when asked, and surfaces failures instead of silently ending the tab. */
    private suspend fun moreAll(timeline: MergedTimeline, retry: Boolean): Pair<List<XThread>, Boolean> {
        val page = if (retry) timeline.moreAfterFailure() else timeline.more()
        if (page.threads.isEmpty()) Problem.of(page.failures)?.let { throw Failed(it) }
        return page.threads to page.hasMore
    }

    /**
     * One timeline tab's next threads, stepping past a few pages that yielded
     * nothing fresh (pinned-only, filtered or overlapping pages) before ending.
     */
    private suspend fun readThreads(
        tab: ProfileTab,
        run: Int,
        start: String?,
        known: Set<String>,
        accepts: (XThread) -> Boolean,
        read: suspend (String?) -> XTimelinePage,
    ): Pair<List<XThread>, Boolean> {
        var cursor = start
        var fresh = emptyList<XThread>()
        var looked = 0
        do {
            val page = read(cursor)
            if (!isCurrentRun(tab, run)) return emptyList<XThread>() to false
            graph.posts.remember(page.threads)
            fresh = page.threads.filter { it.id !in known && accepts(it) }
            cursor = page.bottomCursor?.takeIf { it.isNotEmpty() && it != cursor }
            synchronized(tabLock) { if (tabRuns[tab] == run) cursors[tab] = cursor }
            looked++
        } while (fresh.isEmpty() && cursor != null && looked < MAX_EMPTY_PAGES)
        return fresh to (cursor != null && (fresh.isNotEmpty() || looked < MAX_EMPTY_PAGES))
    }

    /**
     * The grid's next tiles. Media posts are sparse, so a few more pages are
     * read before the grid says there are none; broadcasts are found among
     * the profile's posts, the rest in its media timeline.
     */
    private suspend fun mediaPage(user: XUser, run: Int, cursor: String?): Pair<List<MediaGridItem>, Boolean> {
        val filter = state.value.mediaFilter
        var next = cursor
        var tiles = emptyList<MediaGridItem>()
        var looked = 0
        do {
            val page = if (filter.readsPosts) {
                firstOrNext(ProfileCache.Timeline.POSTS, user.id, next) { reads.userPosts(user.id, it) }
            } else {
                firstOrNext(ProfileCache.Timeline.MEDIA, user.id, next) { reads.userMedia(user.id, it) }
            }
            if (!isCurrentRun(ProfileTab.MEDIA, run)) return emptyList<MediaGridItem>() to false
            graph.posts.remember(page.threads)
            tiles = MediaGridItems.unseen(MediaGridItems.of(page.threads).filter(filter::accepts), seenTiles)
            next = page.bottomCursor?.takeIf { it.isNotEmpty() && it != next }
            synchronized(tabLock) { if (tabRuns[ProfileTab.MEDIA] == run) cursors[ProfileTab.MEDIA] = next }
            looked++
        } while (tiles.isEmpty() && next != null && looked <= filter.lookahead)
        return tiles to (next != null)
    }

    /** The account's posts saved and liked on this device, under the Saved tab's filter. */
    private suspend fun archive(user: XUser): List<XThread> {
        val items = profileArchive(graph.saved.library().posts, graph.likes.likes(), user.id, state.value.archiveFilter)
        val threads = items.mapNotNull { item -> item.content?.let { XtaTweetJson.decode(J(it)) }?.let { XThread(it.id, listOf(it)) } }
        graph.posts.remember(threads)
        return threads
    }

    fun saveNote(note: String) {
        val user = state.value.user ?: return
        viewModelScope.launch {
            if (!written { graph.profileNotes.set(user.id, note) }) return@launch
            state.update { it.copy(note = note.trim()) }
        }
    }

    fun hideReposts(hidden: Boolean) = changeFilters { user -> graph.profileFilters.setRepostsHidden(user.id, user.screenName, hidden) }

    fun hideReplies(hidden: Boolean) = changeFilters { user -> graph.profileFilters.setRepliesHidden(user.id, user.screenName, hidden) }

    /** Whether [write] went through; one the disk refused (full, or a file that could not be read) is said, not thrown. */
    private suspend fun written(write: suspend () -> Unit): Boolean = try {
        write()
        true
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        KeepNotices.show(KeepNotice.SomethingWentWrong)
        false
    }

    private fun changeFilters(change: suspend (XUser) -> Unit) {
        val user = state.value.user ?: return
        viewModelScope.launch {
            if (!written { change(user) }) return@launch
            val filters = graph.profileFilters.filters()
            state.update { it.copy(filters = filters) }
        }
    }

    /** XTA's "Max posts per feed load": off, or a cap on the account's posts in each group feed load. */
    fun capPosts(max: Int?) = changeFollow { user, session -> session.withPostCap(user.id, max) }

    private fun changeFollow(change: (XUser, Session) -> Session) {
        val user = state.value.user ?: return
        viewModelScope.launch { graph.sessions.update { change(user, it) } }
    }

    private fun isCurrentRun(tab: ProfileTab, run: Int): Boolean =
        synchronized(tabLock) { tabRuns[tab] == run }

    private fun cursorOf(tab: ProfileTab): String? =
        synchronized(tabLock) { cursors[tab] }

    private fun setTab(tab: ProfileTab, change: (TabUi) -> TabUi) =
        state.update { it.copy(tabs = it.tabs + (tab to change(it.of(tab)))) }

    private class Failed(val problem: Problem) : Exception()

    private companion object {
        const val MAX_EMPTY_PAGES = 3
    }
}
