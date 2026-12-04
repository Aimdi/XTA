package com.aimdi.xtanative.plugins.reddit

import com.aimdi.xtanative.networks.Page
import com.aimdi.xtanative.networks.reddit.RedditAuth
import com.aimdi.xtanative.networks.reddit.RedditComment
import com.aimdi.xtanative.networks.reddit.RedditCommentSort
import com.aimdi.xtanative.networks.reddit.RedditFeedRead
import com.aimdi.xtanative.networks.reddit.RedditPost
import com.aimdi.xtanative.networks.reddit.RedditReaders
import com.aimdi.xtanative.networks.reddit.RedditReading
import com.aimdi.xtanative.networks.reddit.RedditSearchSort
import com.aimdi.xtanative.networks.reddit.RedditSession
import com.aimdi.xtanative.networks.reddit.RedditSignIn
import com.aimdi.xtanative.networks.reddit.RedditSubredditAbout
import com.aimdi.xtanative.networks.reddit.RedditSubredditResult
import com.aimdi.xtanative.networks.reddit.RedditThread
import com.aimdi.xtanative.networks.reddit.RedditUserResult
import com.aimdi.xtanative.networks.reddit.normaliseSubreddit
import com.aimdi.xtanative.store.backup.NamedSubscriptionRow
import com.aimdi.xtanative.store.backup.XtaTime
import com.aimdi.xtanative.store.settings.RedditFeedMode
import com.aimdi.xtanative.store.settings.RedditPrefs
import com.aimdi.xtanative.store.settings.RedditSource
import com.aimdi.xtanative.store.settings.Settings
import com.aimdi.xtanative.ui.plugins.FeedKinds
import com.aimdi.xtanative.ui.plugins.MediaItem
import com.aimdi.xtanative.ui.plugins.NetworkPost
import com.aimdi.xtanative.ui.plugins.NetworkPostActions
import com.aimdi.xtanative.ui.plugins.PluginFeed
import com.aimdi.xtanative.ui.plugins.PluginFollowable
import com.aimdi.xtanative.ui.plugins.PluginHost
import com.aimdi.xtanative.ui.plugins.PluginPostMenu
import com.aimdi.xtanative.ui.plugins.PluginSubscription
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What the Reddit plugin's screens share while it runs: its readers under
 * the repairs in force, the session every read goes through, its
 * preferences (the app's settings, saved posts and thread visits among
 * them), what it keeps in its own folder (the credentials, the followed
 * communities, the upvotes), the merged feed, and where a tap leads.
 */
internal class RedditApp(val host: PluginHost) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val auth = RedditAuth(host.http)
    private val sessions = RedditSignIn(auth)
    private val readers = RedditReaders(host.http, session = ::session, onUserTokenRejected = sessions::rejected) { host.repairs.value }

    val prefs = RedditPreferences(host.settings.state) { change -> host.settings.update(change) }
    val credentials = RedditCredentials(host.store.file("credentials.json"))
    val subscriptions = RedditSubscriptions(host.store.file("subscriptions.json"), prefs)
    val votes = RedditVotes(host.store.file("votes.json"))
    val icons = RedditIcons(RedditIconCache(host.store.file("icons.json")), scope) { name -> reading().client.icon(name, session()) }
    val feed = RedditFeed(scope, read = ::readFeed)

    val choices: StateFlow<RedditChoices> = prefs.state.map { RedditChoices.of(it ?: Settings()) }.stateIn(scope, SharingStarted.Eagerly, RedditChoices.of(Settings()))
    val home: StateFlow<RedditHomeSource> = prefs.state.map { RedditHomeSource.of(it ?: Settings()) }.stateIn(scope, SharingStarted.Eagerly, RedditHomeSource())
    val saved: StateFlow<List<RedditPost>> = prefs.state.map { (it ?: Settings())[RedditPrefs.savedPosts] }.distinctUntilChanged()
        .map(RedditPostJson::list).stateIn(scope, SharingStarted.Eagerly, emptyList())
    val followed: StateFlow<List<String>> = subscriptions.state.map(RedditSubscriptions::names).stateIn(scope, SharingStarted.Eagerly, emptyList())

    private val changes = MutableStateFlow(0)

    /** Grows each time what a listing reads changes (the sort, the route, the sign-in, the NSFW display): open listings read again. */
    val generation: StateFlow<Int> = changes.asStateFlow()

    private val shelf = RedditShelf { it.permalink }

    /** The posts the app's timelines drew lately, by id, so their card ([drawnPost]), bookmark and menu have the post itself: as many as a timeline holds of them. */
    private val drawn = RedditShelf(SHARED_KEPT) { it.id }

    init {
        launch {
            prefs.load()
            credentials.load()
            votes.load()
            val names = RedditSubscriptions.names(subscriptions.load())
            prefs.update { RedditHomeSource.reconciled(it, names) }
        }
    }

    fun reading(): RedditReading = readers.current()

    /**
     * How reads reach Reddit now (XTA's `RedditReadSession.resolve`): the
     * account-free route when asked for, the sign-in when there is one, else
     * the client id. Reddit ending the sign-in signs the reader out.
     */
    suspend fun session(): RedditSession {
        val signedIn = credentials.load()
        val resolved = sessions.resolve(
            clientId = signedIn[RedditPrefs.clientId].trim(),
            refreshToken = signedIn[RedditPrefs.refreshToken].trim().ifEmpty { null },
            preferPublic = prefs.load()[RedditPrefs.source] == RedditSource.PUBLIC,
        )
        if (resolved.signedOut) credentials.set(RedditPrefs.refreshToken, "")
        return resolved.session
    }

    /** Runs [block] beyond the screen that asked for it: a follow, a setting. */
    fun launch(block: suspend () -> Unit) {
        scope.launch { attempt { block() } }
    }

    fun close() = scope.cancel()

    private suspend fun readFeed(names: List<String>, force: Boolean): RedditFeedRead {
        val choices = RedditChoices.of(prefs.load())
        return reading().feed.read(
            names,
            sort = choices.sort.listing(),
            timeFilter = choices.window.listing(),
            hideNsfw = choices.hidesNsfw,
            forceRefresh = force,
            session = session(),
        )
    }

    suspend fun listing(subreddit: String, after: String?): Page<RedditPost> {
        val choices = RedditChoices.of(prefs.load())
        return shownPage(after, choices::shown) { cursor ->
            reading().client.listing(subreddit, choices.sort.listing(), choices.window.listing(), cursor, session = session())
        }
    }

    suspend fun userPosts(user: String, after: String?): Page<RedditPost> {
        val choices = RedditChoices.of(prefs.load())
        return shownPage(after, choices::shown) { cursor -> reading().client.userPosts(user, cursor) }
    }

    suspend fun thread(permalink: String, sort: RedditCommentSort): RedditThread = reading().client.thread(permalink, sort, session())

    suspend fun post(permalink: String): RedditPost? = reading().client.post(permalink, session())

    suspend fun moreComments(stub: RedditComment): List<RedditComment> = reading().client.moreComments(stub)

    suspend fun about(subreddit: String): RedditSubredditAbout = reading().client.about(subreddit, session())

    suspend fun galleryImages(permalink: String): List<String> = reading().galleries.images(permalink)

    suspend fun searchPosts(query: String, subreddit: String?, sort: RedditSearchSort): Page<RedditPost> {
        val page = reading().client.searchPosts(query, subreddit, sort, session())
        return Page(RedditChoices.of(prefs.load()).shown(page.items), null)
    }

    suspend fun searchSubreddits(query: String): Page<RedditSubredditResult> = reading().client.searchSubreddits(query, session())

    suspend fun searchUsers(query: String): Page<RedditUserResult> = reading().client.searchUsers(query, session())

    /** When [permalink] was opened before, noting that it is open now. */
    suspend fun visit(permalink: String): Instant? {
        var last: Instant? = null
        prefs.update { settings ->
            val visits = settings[RedditPrefs.threadVisits]
            last = RedditVisits.last(visits, permalink)
            settings.with(RedditPrefs.threadVisits, RedditVisits.recorded(visits, permalink, Instant.now()))
        }
        return last
    }

    fun follow(subreddit: String, follow: Boolean) = launch {
        if (follow) subscriptions.add(subreddit) else unfollowNow(subreddit)
        val names = RedditSubscriptions.names(subscriptions.load())
        // A community open in the tab that was just unfollowed is no longer open there.
        prefs.update { RedditHomeSource.reconciled(it, names) }
        feed.refresh(names)
    }

    /** [subreddit] no longer followed here and out of the app's groups, as XTA's RedditSubredditsStore.remove takes it out of them. */
    private suspend fun unfollowNow(subreddit: String) {
        subscriptions.remove(subreddit)
        host.unfollowed((normaliseSubreddit(subreddit) ?: subreddit).lowercase())
    }

    /** The communities followed here as the app's Subscriptions list shows them (XTA's RedditSubscription): "r/name", a tap opens it. */
    val listed: Flow<List<PluginSubscription>> = subscriptions.state.onStart { subscriptions.load() }.filterNotNull().map { rows -> rows.map(::subscriptionOf) }

    private fun subscriptionOf(row: NamedSubscriptionRow) = PluginSubscription(
        id = row.id,
        name = row.name,
        subtitle = "r/${row.name}",
        route = RedditRoutes.subreddit(row.name),
        followedAt = XtaTime.parse(row.createdAt)?.toEpochMilli() ?: 0,
        unfollow = {
            unfollowNow(row.name)
            feed.refresh(RedditSubscriptions.names(subscriptions.load()))
        },
    )

    /** A backup's followed communities in place of these, and the feed read for them. */
    suspend fun restoreSubscriptions(text: String) {
        subscriptions.import(text)
        feed.refresh(RedditSubscriptions.names(subscriptions.load()))
    }

    fun toggleVote(id: String) = launch { votes.toggle(id) }

    /** The device's upvote of [post], mirrored in the archive's likes as XTA's syncRedditLikeToArchive does. Reddit is never told. */
    fun upvote(post: RedditPost) {
        val upvoted = post.id !in votes.state.value
        toggleVote(post.id)
        host.setLiked(RedditArchive.of(post), upvoted)
    }

    /**
     * The bookmark (XTA's fileRedditPost and unfileRedditPost): [post] filed
     * in the app's Saved where a plain tap files, or taken out; the plugin's
     * own saved list follows.
     */
    fun toggleSaved(post: RedditPost) {
        val filed = RedditArchive.id(post) !in host.saved.value
        host.toggleSaved(RedditArchive.of(post))
        mirrorSaved(post, filed)
    }

    /** The app's save sheet for [post] (XTA's pickRedditPostFolder); once it is filed, the plugin's saved list has it too. */
    fun chooseFolder(post: RedditPost) {
        host.chooseFolder(RedditArchive.of(post))
        launch { withTimeoutOrNull(FILING_WAIT_MILLIS) { host.saved.first { RedditArchive.id(post) in it } }?.let { mirrorSaved(post, filed = true) } }
    }

    /** The note on [post] in the app's Saved. */
    fun editNote(post: RedditPost) = host.editNote(RedditArchive.of(post))

    /** [subreddit] in the app's groups, followed here first, as XTA's addRedditSubredditToGroup does. */
    fun addToGroup(subreddit: String) {
        val name = normaliseSubreddit(subreddit) ?: subreddit
        host.addToGroup(name.lowercase()) { followNow(name) }
    }

    /** [text] as a subreddit for a group's add box ("r/name"), followed here and named as the groups hold it; null when it names none. */
    fun followable(text: String): PluginFollowable? {
        val name = normaliseSubreddit(text) ?: return null
        return PluginFollowable("r/$name") {
            followNow(name)
            name.lowercase()
        }
    }

    private suspend fun followNow(name: String) {
        if (followed.value.follows(name)) return
        subscriptions.add(name)
        feed.refresh(RedditSubscriptions.names(subscriptions.load()))
    }

    private fun mirrorSaved(post: RedditPost, filed: Boolean) =
        launch { prefs.update { RedditSaved.with(it, RedditSaved.mirrored(RedditSaved.posts(it), post, filed)) } }

    /** The post [shown] names, as the app drew it lately; null for one not drawn lately. */
    fun drawnPost(shown: NetworkPost): RedditPost? = drawn.get(shown.id)

    /** [post] as the app's shared row draws it, its community's picture when it is known. */
    fun shown(post: RedditPost, iconUrl: String? = null): NetworkPost {
        drawn.put(post)
        return RedditShared.post(post, iconUrl, choices.value, host.language)
    }

    /** Where a post the app draws leads: its thread, its community, the viewer; its bookmark and the shared menu. */
    val actions = NetworkPostActions(
        open = { shown -> drawn.get(shown.id)?.let(::openThread) ?: shown.url?.let(host::openLink) },
        openAuthor = { shown -> openSubreddit(shown.authorId) },
        openMention = { who -> openUser(who.removePrefix("u/")) },
        openTag = { query -> host.openSearch(query) },
        openMedia = { shown, index -> host.openMedia(shown.media, index, null, RedditMediaRules.sourceName(drawn.get(shown.id))) },
        archive = { shown -> drawn.get(shown.id)?.let(RedditArchive::of) },
        more = { shown -> drawn.get(shown.id)?.let { host.openPostMenu(menuOf(it)) } },
    )

    private fun menuOf(post: RedditPost) =
        PluginPostMenu(RedditArchive.of(post), RedditThreadRules.postUrl(post), author = post.subreddit.lowercase()) { followNow(post.subreddit) }

    /** The followed communities in Home's timelines and the groups' (XTA's loadRedditInterleaved). */
    val shared: PluginFeed = SharedFeed()

    private inner class SharedFeed : PluginFeed() {
        override suspend fun followed(): List<String> = RedditSubscriptions.names(subscriptions.load())

        /** Through the tab's listings and their cache: the newest [RedditShared.PER_COMMUNITY] of each, [RedditShared.IN_ALL] at most. */
        override suspend fun posts(accounts: List<String>, kinds: FeedKinds, force: Boolean): List<NetworkPost> {
            val choices = RedditChoices.of(prefs.load())
            val posts = RedditShared.share(
                reading().feed.posts(
                    accounts,
                    sort = choices.sort.listing(),
                    timeFilter = choices.window.listing(),
                    hideNsfw = choices.hidesNsfw,
                    limit = RedditShared.PER_COMMUNITY,
                    forceRefresh = force,
                    session = session(),
                ),
            )
            val faces = iconsOf(posts.map { it.subreddit.lowercase() }.distinct())
            return posts.map { shown(it, faces[it.subreddit.lowercase()]) }
        }
    }

    /** The communities' pictures, as far as they come quickly: a row without one shows the plain circle. */
    private suspend fun iconsOf(names: List<String>): Map<String, String?> = coroutineScope {
        names.map { name -> async { name to withTimeoutOrNull(ICON_WAIT_MILLIS) { attempt { icons.icon(name) }.getOrNull() } } }.awaitAll().toMap()
    }

    fun selectMode(mode: RedditFeedMode) = launch { prefs.update { RedditHomeSource.selectingMode(it, mode) } }

    fun selectSubreddit(name: String) = launch { prefs.update { RedditHomeSource.selectingSubreddit(it, name) } }

    /** Changes what listings read, and has the open ones and the feed read again. */
    fun change(edit: (Settings) -> Settings) = launch {
        prefs.update(edit)
        identityChanged()
        reread()
    }

    /** Changes how what is read is shown. */
    fun store(edit: (Settings) -> Settings) = launch { prefs.update(edit) }

    fun setClientId(clientId: String) = launch {
        credentials.set(RedditPrefs.clientId, clientId)
        credentialsChanged()
    }

    /** Trades the code Reddit's sign-in came back with for the sign-in kept here, its one long-lived credential. */
    suspend fun signIn(clientId: String, code: String) {
        credentials.set(RedditPrefs.refreshToken, auth.exchangeCode(clientId, code))
        credentialsChanged()
    }

    /** The sign-in is the refresh token alone: forgetting it signs out, whatever comes after. */
    suspend fun signOut() {
        credentials.set(RedditPrefs.refreshToken, "")
        credentialsChanged()
    }

    /**
     * Whose the sign-in is (XTA's `RedditIdentityStore`), read while the
     * settings are open and kept nowhere; never asked on the account-free
     * route, whose point is that Reddit is not told who reads.
     */
    suspend fun accountName(): String? {
        val signedIn = credentials.load()
        val token = signedIn[RedditPrefs.refreshToken]
        val asks = token.isNotBlank() && signedIn[RedditPrefs.clientId].isNotBlank() &&
            prefs.load()[RedditPrefs.source] != RedditSource.PUBLIC
        if (!asks) return null
        // Asked once per sign-in while the app runs: the shell shows it each time Reddit is opened.
        knownName?.takeIf { it.first == token }?.let { return it.second }
        val name = attempt { session().userToken?.let { auth.accountName(it) } }.getOrNull()
        if (name != null) knownName = token to name
        return name
    }

    /** The name [accountName] found, with the refresh token it was found for; held in memory only. */
    @Volatile
    private var knownName: Pair<String, String>? = null

    private val identityTurns = MutableStateFlow(0)

    /** Turns each time whose Reddit is read as may have changed (a sign-in, a sign-out, the source), so [accountName] is asked again. */
    val identity: StateFlow<Int> = identityTurns

    private fun identityChanged() = identityTurns.update { it + 1 }

    /** After the credentials changed: the cached tokens were someone else's. */
    fun credentialsChanged() {
        knownName = null
        identityChanged()
        sessions.forget()
        reading().client.forgetToken()
        launch { reread() }
    }

    private suspend fun reread() {
        changes.update { it + 1 }
        feed.refresh(RedditSubscriptions.names(subscriptions.load()), force = true)
    }

    private companion object {
        /** The posts of the app's timelines kept to be drawn as cards: several reads' worth ([RedditShared.IN_ALL] each). */
        const val SHARED_KEPT = 400
        const val ICON_WAIT_MILLIS = 3_000L

        /** How long a save sheet opened for a post waits to see it filed before the plugin's saved list stops following it. */
        const val FILING_WAIT_MILLIS = 10 * 60 * 1000L
    }

    /** Opens [post]'s thread with all a list knew of it. */
    fun openThread(post: RedditPost) {
        shelf.put(post)
        host.open(RedditRoutes.thread(post.permalink))
    }

    /** The post a thread opens with: as its list had it, else as its link names it. */
    fun postFor(route: RedditRoute.Thread): RedditPost = shelf.get(route.permalink) ?: route.stub()

    fun openSubreddit(name: String) = host.open(RedditRoutes.subreddit(name))

    fun openUser(name: String) = host.open(RedditRoutes.user(name))

    /** Pictures in the app's viewer, where one saved is named after who posted [post], as a long press names it (XTA's sourceName). */
    fun openPictures(urls: List<String>, start: Int, post: RedditPost? = null) =
        host.openMedia(urls.map { MediaItem(imageUrl = it) }, start, null, RedditMediaRules.sourceName(post))

    /**
     * The picture at [url] saved through the app's downloads, as a long press
     * on a post's, a gallery's or a comment's picture saves it (XTA's
     * downloadRedditImage), named after who posted [post].
     */
    fun savePicture(url: String, post: RedditPost? = null) = host.download(MediaItem(url), fileName = RedditMediaRules.fileName(url, post))

    /** A video in the app's viewer, played there on Android and, through libmpv, on the desktop; a desktop without libmpv opens the post on the web. */
    fun openVideo(post: RedditPost, stream: String) = host.openMedia(
        listOf(
            MediaItem(
                imageUrl = post.cardPreviewImage.orEmpty(),
                kind = MediaItem.Kind.VIDEO,
                videoUrl = stream,
                aspectRatio = RedditMediaRules.aspectRatio(post.videoAspectRatio).toFloat(),
                webUrl = RedditThreadRules.postUrl(post),
            ),
        ),
        0,
        null,
        RedditMediaRules.sourceName(post),
    )
}

/** The posts a list showed lately, by [keyOf] (a thread's permalink, a row's id), so what opens or files them has all the list knew. */
internal class RedditShelf(private val capacity: Int = 200, private val keyOf: (RedditPost) -> String) {
    private val posts = LinkedHashMap<String, RedditPost>()

    @Synchronized
    fun put(post: RedditPost) {
        val key = keyOf(post)
        posts.remove(key)
        posts[key] = post
        while (posts.size > capacity) posts.remove(posts.keys.first())
    }

    @Synchronized
    fun get(key: String): RedditPost? = posts[key]
}

/**
 * The page at [after] as [shown] leaves it. A page [shown] empties entirely
 * (all NSFW or hidden) while Reddit names a next one is skipped past, a few
 * pages at most: handed on empty, it would end the list as if Reddit had no
 * more.
 */
internal suspend fun <T> shownPage(after: String?, shown: (List<T>) -> List<T>, read: suspend (String?) -> Page<T>): Page<T> {
    var cursor = after
    repeat(SKIPPED_PAGES) {
        val page = read(cursor)
        val kept = shown(page.items)
        val next = page.next?.ifEmpty { null }
        if (kept.isNotEmpty() || page.items.isEmpty() || next == null || next == cursor) return Page(kept, page.next)
        cursor = next
    }
    return read(cursor).let { Page(shown(it.items), it.next) }
}

/** How many pages in a row may be all hidden before one is handed on empty. */
private const val SKIPPED_PAGES = 3
