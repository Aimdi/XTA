package com.aimdi.xtanative.networks.threads

import com.aimdi.xtanative.networks.Page
import com.aimdi.xtanative.networks.threads.ThreadsFailure.NO_SUCH_FEED
import com.aimdi.xtanative.networks.threads.ThreadsFailure.PRIVATE_ACCOUNT
import com.aimdi.xtanative.networks.threads.ThreadsFailure.UNREACHABLE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * An account as a guest is shown it ([ThreadsDirectClient.guestProfile] and
 * the reads beside it): its card, its threads, its replies, reposts and
 * media tabs, the pages after each, and what "About this profile" says. Its
 * page is read once even when its card and its threads are asked together,
 * and its card is remembered as long as its threads. Each read is told
 * where the client offers it.
 */
internal class ThreadsProfileReads(
    private val guest: ThreadsGuestRequests,
    private val signedIn: ThreadsSessionRequests,
    private val paging: ThreadsGuestPaging,
    private val ids: ThreadsUserIds,
    private val repairs: () -> ThreadsRepairs,
    clock: () -> Long,
) {
    private val pages = SingleFlight<String>()
    private val cards = ThreadsRecent<ThreadsProfile>(KEPT, ThreadsDirectClient.CARD_TTL_MILLIS, clock)

    /** The cursor after the threads each profile's page showed when it was last read, for as long as it is among the [KEPT]. */
    private val cursors = ThreadsRecent<String?>(KEPT, Long.MAX_VALUE, clock)

    suspend fun guestProfile(handle: String, force: Boolean): ThreadsProfile {
        val key = handle.trim().lowercase()
        if (!force) cards[key]?.let { return it }
        val page = profilePage(key)
        val profile = withContext(Dispatchers.Default) { ThreadsProfileOwner.enrich(ThreadsPages.guestProfile(page, key), page, key) }
            ?: throw ThreadsException(NO_SUCH_FEED, "guest profile missing: @$key")
        if (profile.pk.isNotEmpty()) ids.remember(key, profile.pk)
        cards[key] = profile
        return profile
    }

    suspend fun guestAccount(handle: String): Page<ThreadsPost> {
        val key = handle.trim().lowercase()
        val knownId = ids.known(key)
        val lsd = guest.freshLsd()
        if (knownId != null && lsd != null) graphqlThreadsOrNull(key, knownId, lsd)?.let { return Page(it, null) }
        val page = profilePage(key)
        queriedFrom(page, key, knownId)?.let { return Page(it, null) }
        return Page(embeddedThreads(page, key), null)
    }

    fun profileNext(handle: String): String? = cursors[handle.trim().lowercase()]

    suspend fun guestReplies(handle: String): Page<ThreadsPost> {
        val key = handle.trim().lowercase()
        val page = guest.opened(ThreadsLinks.profileUrl(key, "replies"), signedIn)
        return withContext(Dispatchers.Default) {
            Page(ThreadsPages.replies(page, key), ThreadsNextPages.first(page) { "RepliesTab" in it.query.orEmpty() }?.encoded())
        }
    }

    suspend fun guestReposts(handle: String): Page<ThreadsPost> {
        val key = handle.trim().lowercase()
        val page = guest.opened(ThreadsLinks.profileUrl(key, "reposts"), signedIn)
        return withContext(Dispatchers.Default) {
            val refetch = paging.refetchBy(ThreadsRefetch.PROFILE_REPOSTS) { ThreadsPages.userId(page, key) }
            Page(ThreadsPages.reposts(ThreadsPages.chains(page), key), ThreadsNextPages.first(page, refetch) { "RepostsTab" in it.query.orEmpty() }?.encoded())
        }
    }

    suspend fun guestMedia(handle: String): Page<ThreadsPost> {
        val key = handle.trim().lowercase()
        val page = guest.opened(ThreadsLinks.profileUrl(key, "media"), signedIn)
        return withContext(Dispatchers.Default) {
            Page(ThreadsPages.media(ThreadsPages.chains(page), key), ThreadsNextPages.first(page) { "MediaTab" in it.query.orEmpty() }?.encoded())
        }
    }

    suspend fun moreThreads(handle: String, cursor: String): ThreadsMore<ThreadsPost> {
        val key = handle.trim().lowercase()
        return paging.more(cursor, ThreadsLinks.profileUrl(key), ThreadsRefetch.PROFILE_THREADS) { ThreadsPages.profileThreads(ThreadsPages.chainsIn(it), key) }
    }

    suspend fun moreReplies(handle: String, cursor: String): ThreadsMore<ThreadsPost> {
        val key = handle.trim().lowercase()
        return paging.more(cursor, ThreadsLinks.profileUrl(key, "replies")) { ThreadsPages.replies(ThreadsPages.chainsIn(it), key) }
    }

    suspend fun moreReposts(handle: String, cursor: String): ThreadsMore<ThreadsPost> {
        val key = handle.trim().lowercase()
        return paging.more(cursor, ThreadsLinks.profileUrl(key, "reposts"), ThreadsRefetch.PROFILE_REPOSTS) { ThreadsPages.reposts(ThreadsPages.chainsIn(it), key) }
    }

    suspend fun moreMedia(handle: String, cursor: String): ThreadsMore<ThreadsPost> {
        val key = handle.trim().lowercase()
        return paging.more(cursor, ThreadsLinks.profileUrl(key, "media")) { ThreadsPages.media(ThreadsPages.chainsIn(it), key) }
    }

    suspend fun aboutProfile(handle: String): ThreadsProfileAbout? {
        val values = repairs()
        if (values.aboutProfileDocId.isEmpty()) return null
        val key = ThreadsLinks.normaliseHandle(handle) ?: return null
        val id = guestProfile(key, force = false).pk.takeIf { it.isNotEmpty() && it.all(Char::isDigit) } ?: return null
        val variables = ThreadsBundleReads.variables(values.aboutProfileVariable, id)
        // Asked with no provided variable Meta said one was missing (run 195): every one seen goes with it.
        val roots = guest.bundleRead(values.aboutProfileDocId, ThreadsBundleReads.ABOUT_PROFILE, variables, ThreadsLinks.profileUrl(key)) ?: return null
        return ThreadsBundleReads.about(roots)
    }

    /**
     * A profile's page, read once even when its card and its threads are asked
     * for together. A screen's read never waits on Home's queued one: each
     * lane has its own, and the request itself is shared once it has left.
     */
    private suspend fun profilePage(handle: String): String {
        val key = handle.trim().lowercase()
        val lane = if (inBackground()) "background:" else "shown:"
        return pages.run(lane + key) { guest.page(ThreadsLinks.profileUrl(key)).also { page -> withContext(Dispatchers.Default) { rememberNext(key, page) } } }
    }

    private fun rememberNext(handle: String, page: String) {
        val refetch = paging.refetchBy(ThreadsRefetch.PROFILE_THREADS) { ThreadsPages.userId(page, handle) }
        cursors[handle] = ThreadsNextPages.first(page, refetch) { "ThreadsTab" in it.query.orEmpty() }?.encoded()
    }

    /** [handle]'s threads by guest GraphQL with the LSD token and user id its [page] carries; null when it lacks either or GraphQL brings none. */
    private suspend fun queriedFrom(page: String, handle: String, knownId: String?): List<ThreadsPost>? {
        val lsd = ThreadsPages.lsd(page)
        guest.rememberLsd(lsd)
        val userId = knownId ?: ThreadsPages.userId(page, handle)
        if (lsd == null || userId.isNullOrEmpty()) return null
        ids.remember(handle, userId)
        return graphqlThreadsOrNull(handle, userId, lsd)
    }

    /** The threads [page] itself embeds; a private account, else a missing one, when it embeds none. */
    private suspend fun embeddedThreads(page: String, handle: String): List<ThreadsPost> {
        val posts = withContext(Dispatchers.Default) { ThreadsPages.profileThreads(page, handle) }
        return when {
            posts.isNotEmpty() -> posts
            withContext(Dispatchers.Default) { isPrivate(page, handle) } -> throw ThreadsException(PRIVATE_ACCOUNT, "@$handle is private")
            else -> throw ThreadsException(NO_SUCH_FEED, "no posts for @$handle (GraphQL+SSR empty)")
        }
    }

    private suspend fun graphqlThreadsOrNull(handle: String, userId: String, lsd: String): List<ThreadsPost>? = try {
        graphqlThreads(handle, userId, lsd).ifEmpty { null }
    } catch (e: Exception) {
        // A rotated doc id or a token that aged out: the page is the fallback.
        if (!e.isReadFailure()) throw e
        null
    }

    /** Guest GraphQL's profile tab (`BarcelonaProfileThreadsTabQuery`), as threads.com's own page asks it. */
    private suspend fun graphqlThreads(handle: String, userId: String, lsd: String): List<ThreadsPost> {
        val values = repairs()
        val url = ThreadsLinks.web(ThreadsLinks.GRAPHQL)
        val query = GuestQuery(values.guestDocId, values.guestQueryName, buildJsonObject { put("userID", userId) })
        val response = guest.graphql(query, lsd, "/@$handle")
        when {
            response.code == 429 -> throw guest.throttled(url, response)
            response.code != 200 -> throw ThreadsException(UNREACHABLE, "$url: ${response.code}", response.code)
            // Guest GraphQL sometimes answers with the HTML shell when its headers are off; a post may well mention `<html>`.
            response.body.trimStart().startsWith("<") -> throw ThreadsException(UNREACHABLE, "$url: HTML instead of JSON", response.code)
        }
        return ThreadsParser.graphqlFeed(ThreadsAnswers.json(response, url))
    }

    private fun isPrivate(page: String, handle: String): Boolean =
        ThreadsProfileOwner.enrich(ThreadsPages.guestProfile(page, handle), page, handle)?.isPrivate == true

    private companion object {
        /** How many accounts' cards and cursors are kept. */
        const val KEPT = 40
    }
}
