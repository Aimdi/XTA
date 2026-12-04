package com.aimdi.xtanative.plugins.instagram

import com.aimdi.xtanative.core.feed.MemberCache
import com.aimdi.xtanative.core.feed.Rotation
import com.aimdi.xtanative.core.x.http.withRequestBudget
import com.aimdi.xtanative.networks.instagram.InstagramAuthor
import com.aimdi.xtanative.networks.instagram.InstagramClient
import com.aimdi.xtanative.networks.instagram.InstagramGuardKept
import com.aimdi.xtanative.networks.instagram.InstagramPost
import com.aimdi.xtanative.networks.instagram.InstagramProfile
import com.aimdi.xtanative.networks.instagram.InstagramReadGuard
import com.aimdi.xtanative.networks.instagram.InstagramRepairs
import com.aimdi.xtanative.store.backup.InstagramSubscriptionRow
import com.aimdi.xtanative.store.backup.XtaTime
import com.aimdi.xtanative.store.settings.InstagramPrefs
import com.aimdi.xtanative.store.settings.Settings
import com.aimdi.xtanative.ui.plugins.DrawnPosts
import com.aimdi.xtanative.ui.plugins.FeedKinds
import com.aimdi.xtanative.ui.plugins.MergedFeed
import com.aimdi.xtanative.ui.plugins.NetworkPost
import com.aimdi.xtanative.ui.plugins.NetworkPostActions
import com.aimdi.xtanative.ui.plugins.PluginFeed
import com.aimdi.xtanative.ui.plugins.PluginHost
import com.aimdi.xtanative.ui.plugins.PluginNotices
import com.aimdi.xtanative.ui.plugins.PluginPostMenu
import com.aimdi.xtanative.ui.plugins.PluginSubscription
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * What the Instagram plugin's screens share while it runs: the guest-first
 * client with XTA's published repairs in force and its cookies kept where
 * XTA keeps them (never backed up), the accounts followed and the posts
 * liked on this device, the Following feed and the followed accounts' part
 * of the app's groups, the preferences and where a tap leads. Nothing is
 * liked, followed or commented on Instagram.
 */
internal class InstagramApp(val host: PluginHost) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val making = Mutex()
    private var made: InstagramClient? = null

    @Volatile
    private var keptCookies: String? = null

    val follows = InstagramFollows(host.store.file("follows.json"))
    val notices = PluginNotices()

    /** Each followed account's newest posts, a dozen of each, two read at once, kept ten minutes (instagram_store.dart). */
    private val members = MemberCache<InstagramPost>(dateOf = { it.createdAt }, perMember = 12, concurrency = MEMBER_CONCURRENCY)

    val following = MergedFeed(scope) { force, partial -> readFollowing(force, partial) }

    private val failedMembers = MutableStateFlow<Set<String>>(emptySet())

    /** The followed accounts the last Following read could not read; what they said before stays in the feed. */
    val followingFailed: StateFlow<Set<String>> = failedMembers.asStateFlow()

    /** Where the rests and the session's budgets are kept between starts; no cookie is in it. */
    private val guardFile = host.store.file("guard.json")
    private val guardWrite = Mutex()

    val prefs: StateFlow<Settings> = host.settings.state.map { it ?: Settings() }.stateIn(scope, SharingStarted.Eagerly, Settings())

    fun current(): Settings = host.settings.state.value ?: Settings()

    suspend fun settings(): Settings = host.settings.state.filterNotNull().first()

    /** The client, made once the app's settings are read, with the cookies kept from the last start. */
    suspend fun client(): InstagramClient = making.withLock {
        made ?: InstagramClient(
            http = host.http,
            cookies = settings()[InstagramPrefs.cookies].also { keptCookies = it },
            onCookies = ::keepCookies,
            repairs = { InstagramRepairs.published(host.repairs.value) },
            guard = guard(),
        ).also { made = it }
    }

    private suspend fun guard(): InstagramReadGuard {
        val kept = try {
            InstagramGuardKept.decode(guardFile.read())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            InstagramGuardKept()
        }
        lateinit var guard: InstagramReadGuard
        guard = InstagramReadGuard(kept, onChange = {
            launch {
                guardWrite.withLock { guardFile.write(guard.kept.encode()) }
            }
        })
        return guard
    }

    /** Whether a whole session is held, read from the cookies kept. */
    fun hasSession(settings: Settings): Boolean = InstagramClient.hasSession(settings[InstagramPrefs.cookies])

    /** Every change of the jar is kept for the next start, as XTA keeps it after each answer. */
    private fun keepCookies(header: String) {
        if (header == keptCookies) return
        keptCookies = header
        update { it.with(InstagramPrefs.cookies, header) }
    }

    /** Runs [block] beyond the screen that asked for it: a follow, a like, a setting. */
    fun launch(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // What was kept stays as it was; the next change tries again.
            }
        }
    }

    fun update(edit: (Settings) -> Settings) = launch { host.settings.update(edit) }

    fun close() = scope.cancel()

    /**
     * Following: the accounts that failed last time first, then those asked
     * least recently, so every followed account gets its turn; at most
     * [FOLLOWS_PER_LOAD] asked (fewer with a session, whose reads are
     * budgeted), each within its share of [Rotation.SOURCE_MILLIS]. Those
     * that fail are kept in [followingFailed].
     */
    private suspend fun readFollowing(force: Boolean, onPartial: (List<InstagramPost>) -> Unit): List<InstagramPost> {
        val keys = follows.load().map { it.id }
        val client = client()
        val perLoad = if (client.hasSession) SESSION_FOLLOWS_PER_LOAD else FOLLOWS_PER_LOAD
        val ordered = InstagramRotation.ordered(keys, failedMembers.value, members::prioritize)
        val failed = ConcurrentHashMap.newKeySet<String>()
        val rows = try {
            members.merge(ordered, forceRefresh = force, maxFetches = perLoad, onPartial = onPartial, fetch = budgeted(client, perLoad, failed))
        } catch (e: CancellationException) {
            // A read given up for a newer one: the failures noted before stay first for it.
            throw e
        } catch (e: Exception) {
            failedMembers.value = failed.toSet()
            throw e
        }
        failedMembers.value = failed.toSet()
        return rows
    }

    /** One account's posts within its share of the read's time; a failure is noted in [failed] and thrown on. */
    private fun budgeted(client: InstagramClient, fetches: Int, failed: MutableSet<String>? = null): suspend (String) -> List<InstagramPost> {
        val budget = Rotation.memberBudgetMillis(fetches, MEMBER_CONCURRENCY)
        return { key ->
            try {
                withRequestBudget(budget, "instagram @$key") { client.profileMedia(key).items }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed?.add(key)
                throw e
            }
        }
    }

    /** Following read again, the accounts that failed asked first. */
    fun retryFailed() = following.refresh()

    fun follow(profile: InstagramProfile) = launch {
        follows.follow(profile)
        following.refresh()
    }

    fun follow(author: InstagramAuthor) = launch {
        follows.follow(author)
        following.refresh()
    }

    fun unfollow(handle: String) = launch { unfollowNow(handle) }

    /** [handle] no longer followed here and out of the app's groups (XTA's InstagramFollowsStore.unfollow); Following read without it. */
    private suspend fun unfollowNow(handle: String) {
        follows.unfollow(handle)
        host.unfollowed(handle.trim().lowercase())
        following.refresh()
    }

    /** The accounts followed here as the app's Subscriptions list shows them (XTA's instagram subscriptions): a tap opens the profile. */
    val subscriptions: Flow<List<PluginSubscription>> = follows.state.onStart { follows.load() }.filterNotNull().map { rows -> rows.map(::subscriptionOf) }

    private fun subscriptionOf(row: InstagramSubscriptionRow) = PluginSubscription(
        id = row.id,
        name = row.name,
        avatarUrl = row.avatarUrl,
        route = InstagramRoutes.profile(row.id),
        followedAt = XtaTime.parse(row.createdAt)?.toEpochMilli() ?: 0,
        unfollow = { unfollowNow(row.id) },
    )

    /** [handle] followed here unless it is, with what its profile says, as putting it in a group follows it first (XTA's addInstagramToGroup). */
    suspend fun ensureFollowed(handle: String) {
        if (InstagramFollows.follows(follows.load(), handle)) return
        follows.follow(client().profile(handle))
        following.refresh()
    }

    /** [handle] in the app's groups, followed here first once a group is picked. */
    fun addToGroup(handle: String) = host.addToGroup(handle.trim().lowercase()) { ensureFollowed(handle) }

    /** A backup's followed accounts in place of these, and the feed read for them. */
    suspend fun restoreFollows(text: String) {
        follows.import(text)
        following.refresh()
    }

    fun toggleLike(id: String) = update { InstagramLikes.toggled(it, id) }

    fun remember(query: String) = update { it.with(InstagramPrefs.searchHistory, InstagramSearchHistory.remembered(it[InstagramPrefs.searchHistory], query)) }

    fun clearHistory() = update { it.with(InstagramPrefs.searchHistory, emptyList()) }

    suspend fun setCookies(raw: String) = client().setCookies(raw)

    suspend fun clearSession() = client().clearSession()

    /** Reads with the Instagram-family session pasted in Threads, as XTA copies it; false when Threads has none. */
    suspend fun importThreadsCookies(): Boolean {
        val raw = InstagramThreadsSession.of(settings()) ?: return false
        setCookies(raw)
        return true
    }

    fun openProfile(handle: String) = host.open(InstagramRoutes.profile(handle))

    fun openPhotos(post: InstagramPost, index: Int) = host.openMedia(InstagramMedia.photos(post), index)

    // ---- the app's groups, Saved and the post sheet ----

    /** The posts the app's shared rows drew lately, by id: what their taps and menu find again. */
    private val drawn = DrawnPosts<InstagramPost> { it.id }

    /** [post] as the app's shared row draws it, kept so that its taps and menu find it again. */
    fun shown(post: InstagramPost): NetworkPost = InstagramShared.post(drawn.put(post))

    /** The post behind [shown], for its own card where the app draws it; null for one drawn too long ago. */
    fun drawnPost(shown: NetworkPost): InstagramPost? = drawn[shown.id]

    /**
     * Where a post the app draws leads, as XTA's card: its author's profile
     * here, its pictures in the viewer, a video and the post itself on
     * instagram.com; a long press, the app's post sheet. Like XTA's card it
     * has no bookmark of its own: the sheet saves it.
     */
    val actions = NetworkPostActions(
        open = { shown -> shown.url?.let(host::openLink) },
        openAuthor = { shown -> openProfile(shown.authorId) },
        openMention = ::openProfile,
        openTag = { query -> host.openSearch(query) },
        openMedia = { shown, index ->
            val post = drawn[shown.id]
            if (post == null || post.isVideo) shown.url?.let(host::openLink) else openPhotos(post, index)
        },
        more = { shown -> drawn[shown.id]?.let(::openMenu) },
    )

    /** XTA's one post sheet for [post] as a link it keeps (showPluginLinkPostActions): Saved, its note, its link. */
    fun openMenu(post: InstagramPost) = host.openPostMenu(PluginPostMenu(InstagramShared.archive(post), post.url))

    /** The accounts followed here in the app's groups (XTA's loadInstagramGroupPosts); XTA mixes none into Home's timelines. */
    val shared: PluginFeed = SharedFeed()

    private inner class SharedFeed : PluginFeed() {
        override suspend fun followed(): List<String> = follows.load().map { it.id }

        /** Through Following's pages and their ten minutes; an account that cannot be read adds nothing. */
        override suspend fun posts(accounts: List<String>, kinds: FeedKinds, force: Boolean): List<NetworkPost> {
            val client = client()
            val perLoad = if (client.hasSession) SESSION_FOLLOWS_PER_LOAD else FOLLOWS_PER_LOAD
            val ordered = members.prioritize(accounts)
            return members.merge(ordered, forceRefresh = force, maxFetches = perLoad, fetch = budgeted(client, perLoad)).map(::shown)
        }
    }

    companion object {
        const val NETWORK = "Instagram"

        /** How many followed accounts one load asks (instagramMaxFollowsPerLoad). */
        const val FOLLOWS_PER_LOAD = 20

        /** With a session each account read is a signed-in read: fewer per load, so a load stays well inside the session's five-minute budget. */
        const val SESSION_FOLLOWS_PER_LOAD = 10

        private const val MEMBER_CONCURRENCY = 2
    }
}
