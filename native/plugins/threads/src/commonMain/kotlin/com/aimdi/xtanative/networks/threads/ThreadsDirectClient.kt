package com.aimdi.xtanative.networks.threads

import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.Page
import com.aimdi.xtanative.networks.threads.ThreadsFailure.NOT_CONFIGURED
import com.aimdi.xtanative.networks.threads.ThreadsFailure.NO_SUCH_FEED

/**
 * Reads Threads from Meta itself, as XTA's threads_direct_client.dart does:
 * public pages and guest GraphQL with no account, and, when the reader pasted
 * a session, the cookie API on threads.com and the Bearer API on
 * i.instagram.com. Read-only: nothing is posted, liked, reposted or followed.
 *
 * Requests leave one at a time, the gap of [pacing] apart ([ThreadsDepartures]).
 * Every session read passes [guard] first (ThreadsAccountGuard): one at a
 * time, human gaps and pauses, rolling budgets, a rest that grows with each
 * warning Meta gives, a session Meta signed out left alone, all kept in
 * [memory]; a page of a session list read in the last half hour is that page
 * again, asked of no one ([ThreadsSessionApi]). A session read is never sent
 * from [ThreadsBackground] unless the reader opted in
 * ([ThreadsSession.useSessionApis]). Public reads spend no session and
 * ignore all of it. A guest list goes on where its page names a cursor and
 * the query that read it ([ThreadsNextPages]): its [Page.next] is that
 * cursor, and the `more…` reads ask guest GraphQL for the page after it as
 * threads.com's own client does ([ThreadsGuestPaging]). Elsewhere
 * [Page.next] is null. Where that query names no doc id, is refused or
 * brings nothing, the list's refetch query stands in ([ThreadsRefetch]);
 * when it brings nothing either the list ends as it did.
 *
 * A guest request two screens send alike leaves once ([ThreadsGuestAnswers]):
 * one already on its way is joined, and what Home was just answered serves
 * a screen opened a moment later, and the other way round. A profile's card
 * is remembered as long as its threads, a post page for ten minutes.
 *
 * The reads are this class's; how a guest and a session ask Meta lives in
 * [ThreadsGuestRequests] and [ThreadsSessionRequests], and the reads that
 * keep something of their own in the parts named on each.
 */
class ThreadsDirectClient(
    http: XHttp,
    private val session: () -> ThreadsSession = { ThreadsSession() },
    private val memory: ThreadsMemory = ThreadsMemory.InMemory(),
    private val repairs: () -> ThreadsRepairs = { ThreadsRepairs() },
    pacing: ThreadsPacing = ThreadsPacing(),
    private val clock: () -> Long = System::currentTimeMillis,
    limits: ThreadsGuardLimits = ThreadsGuardLimits(),
) {
    /** What everything kept in [memory] is changed under, the [guard]'s records included. */
    private val keeping = Any()

    /** What every session read asks first, and what Settings shows of the account. */
    val guard = ThreadsAccountGuard(memory, clock, limits, keeping)

    private val guestRest = ThreadsGuestRest(memory, keeping, clock)
    private val departures = ThreadsDepartures(pacing, clock, guard, guestRest)
    private val guest = ThreadsGuestRequests(http, repairs, memory, keeping, clock, departures, guestRest)
    private val signedIn = ThreadsSessionRequests(http, session, memory, keeping, repairs, clock, guard, departures)
    private val sessionApi = ThreadsSessionApi(signedIn, guard.limits.pageTtlMillis, clock)
    private val paging = ThreadsGuestPaging(guest, repairs)
    private val ids = ThreadsUserIds(memory, keeping)
    private val profiles = ThreadsProfileReads(guest, signedIn, paging, ids, repairs, clock)
    private val accounts = ThreadsSessionAccounts(signedIn, sessionApi, ids, profiles, repairs)
    private val conversations = ThreadsConversationReads(guest, signedIn, paging, repairs, clock)
    private val lists = ThreadsGuestLists(guest, paging)
    private val discovery = ThreadsDiscoveryReads(guest, ids, repairs, clock)
    private val ownFeeds = ThreadsOwnFeedReads(signedIn, sessionApi)
    private val home = ThreadsHomeTimeline(signedIn, clock)

    /** Until when guest reads rest after Meta limited one: kept in [memory] so restarts do not walk back into the limit. */
    val guestRestingUntil: Long? get() = guestRest.until

    /** The session as the reader pasted it, read afresh on every request. */
    val currentSession: ThreadsSession get() = session()

    /** Meta asked the session to stop (a throttle, `login_required`) and its cooldown has not ended. */
    val isSessionParked: Boolean get() = memory.kept.cooldownUntil?.let { clock() < it } ?: false

    /** How many guest requests were answered without being sent, shared with another screen's read of the same page or query. */
    val sharedAnswers: Int get() = guest.shared

    /** Confirms the pasted session: the username the cookies sign in as, else a one-post read with the Bearer. */
    suspend fun verify(): String {
        val current = session()
        return when {
            !current.hasDirectAuth -> throw ThreadsException(NOT_CONFIGURED, "no direct session")
            current.hasCookies -> currentUser().username
            else -> followingTimeline(limit = 1, fresh = true).items.firstOrNull()?.handle ?: "ok"
        }
    }

    /** The account the pasted cookies sign in as. */
    suspend fun currentUser(): ThreadsProfile = accounts.currentUser()

    /**
     * The numeric id behind [handle], remembered once known: finding it costs a
     * people search, and repeating the same search on every refresh both doubles
     * a read and looks exactly like a script.
     */
    suspend fun resolveUserId(handle: String): String = accounts.resolveUserId(handle)

    /** People search with the cookie session. A guest has none: open an exact `@handle` instead. */
    suspend fun searchUsers(query: String, count: Int = 10): Page<ThreadsProfile> = accounts.searchUsers(query, count)

    /**
     * One page of [list] ([ThreadsPeople]) for [target], a user's numeric id or
     * a post's media id, after [cursor], with Meta's own search for [query]
     * where the list has one. A session read: the cookies on threads.com when
     * the reader gave them, else the Bearer on the app API; with neither,
     * [NOT_CONFIGURED]. A read only: no one is followed or liked.
     */
    suspend fun people(list: ThreadsPeopleList, target: String, cursor: String? = null, query: String? = null, fresh: Boolean = false): Page<ThreadsProfile> {
        val id = numeric(target) ?: throw ThreadsException(NO_SUCH_FEED, "no id for $list")
        return ThreadsPeople.page(sessionApi.api("people:$list", ThreadsPeople.paths(list, id), ThreadsPeople.params(list, cursor, query), paging = cursor != null, fresh = fresh))
    }

    /**
     * One page of the posts that quote the post Meta keeps under [mediaId]
     * ([ThreadsQuotes]), after [cursor]: a session read as [people] is, with
     * neither cookies nor a Bearer [NOT_CONFIGURED]. A read only: nothing is
     * quoted or reposted.
     */
    suspend fun quotes(mediaId: String, cursor: String? = null, fresh: Boolean = false): Page<ThreadsPost> {
        val id = numeric(mediaId) ?: throw ThreadsException(NO_SUCH_FEED, "no media id for quotes")
        return ThreadsQuotes.page(sessionApi.api("quotes", ThreadsQuotes.paths(id), ThreadsQuotes.params(cursor), paging = cursor != null, fresh = fresh), id)
    }

    /**
     * The words of the post Meta keeps under [mediaId] (its caption's own id
     * [captionId] where Meta gave one) in [target], a BCP 47 tag, as Meta
     * translates them ([ThreadsTranslation]); null when Meta answered with
     * none. A session read as [people] is, with neither cookies nor a Bearer
     * [NOT_CONFIGURED]; [NO_SUCH_FEED] when no path answers. A read only.
     */
    suspend fun translation(mediaId: String, captionId: String?, target: String): String? {
        val id = numeric(mediaId) ?: throw ThreadsException(NO_SUCH_FEED, "no media id for a translation")
        return ThreadsTranslation.text(sessionApi.api("translation", ThreadsTranslation.paths(id), ThreadsTranslation.params(id, captionId), ThreadsTranslation.acceptLanguage(target)))
    }

    /**
     * One page of the signed-in reader's own [feed] ([ThreadsOwnFeeds]): the
     * Following feed, or the posts they saved or liked on Threads, after
     * [cursor]. A session read as [people] is, with neither cookies nor a
     * Bearer [NOT_CONFIGURED]; [NO_SUCH_FEED] when no path answers. An answer
     * that cannot be the Following feed ([ThreadsOwnFeeds.isFollowing]) is
     * taken for a path that does not serve it. A read only: nothing is
     * followed, saved, liked or marked seen.
     */
    suspend fun ownFeed(feed: ThreadsOwnFeed, cursor: String? = null, fresh: Boolean = false): Page<ThreadsPost> = ownFeeds.ownFeed(feed, cursor, fresh)

    /**
     * The reader's own For you as threads.com's front page shows it to their
     * cookies: for a session signed in with on the sign-in page, which has
     * no Bearer for the app's timeline. A read only, through the guard; a
     * page after the first is asked by the [cursor] the one before gave.
     */
    suspend fun webForYou(cursor: String? = null): Page<ThreadsPost> = ownFeeds.webForYou(cursor)

    /**
     * One page of the signed-in reader's activity ([ThreadsActivity]), the
     * part [filter] names, after [cursor]: a session read as [people] is.
     * Asked never to mark anything seen; nothing is answered or followed.
     */
    suspend fun activity(filter: ThreadsActivityFilter = ThreadsActivityFilter.ALL, cursor: String? = null, fresh: Boolean = false): Page<ThreadsActivityItem> =
        ThreadsActivity.page(sessionApi.api("activity", ThreadsActivity.PATHS, ThreadsActivity.params(filter, cursor), paging = cursor != null, fresh = fresh))

    /**
     * One page of the community named [name] as the signed-in reader is shown
     * it ([ThreadsCommunityFeed]), after [cursor]: a session read as [people]
     * is, through the guard, for a community the reader opened. Never asked
     * while [ThreadsCommunityFeed.PATH_KNOWN] is off; a read only.
     */
    suspend fun communityFeed(name: String, cursor: String? = null, fresh: Boolean = false): Page<ThreadsPost> {
        if (name.isBlank()) throw ThreadsException(NO_SUCH_FEED, "no community name", manual = true)
        return ThreadsCommunityFeed.page(sessionApi.api("community", ThreadsCommunityFeed.paths(name), ThreadsCommunityFeed.params(name, cursor), paging = cursor != null, fresh = fresh))
    }

    /**
     * The accounts Threads suggests the signed-in reader ([ThreadsSuggested]):
     * the recommended-users query with the cookies where [routes] allows it,
     * else the app API's likely paths, tried in turn; a session read through
     * the guard as [people] is, kept half an hour and never sent from
     * [ThreadsBackground] unless the reader opted in. With no route for the
     * session, [NOT_CONFIGURED] and nothing asked. A read only: no one is
     * followed or dismissed on Threads.
     */
    suspend fun suggestedPeople(routes: ThreadsSuggestedRoutes = ThreadsSuggestedRoutes.SHIPPED, fresh: Boolean = false): List<ThreadsSuggestedAccount> =
        accounts.suggestedPeople(routes, fresh)

    /**
     * The accounts the last Bearer For you page read carried between its
     * posts, with when it was read; null when none did. Asks nothing.
     */
    fun timelineSuggestions(): Pair<Long, List<ThreadsSuggestedAccount>>? = home.suggestions()

    /**
     * The reader pasted, signed in with or cleared a session: what the old one
     * read is no answer for the new, which is not signed out and is sent the
     * headers in force now ([ThreadsAccountGuard.sessionChanged]).
     */
    fun sessionChanged() {
        sessionApi.forget()
        home.forget()
        guard.sessionChanged()
    }

    /**
     * [handle]'s numeric id for its lists: remembered, else from its public
     * page, else (with cookies) from people search.
     */
    suspend fun userIdFor(handle: String): String = accounts.userIdFor(handle)

    /** [handle]'s profile card: its public page, else the cookie API when the reader opted in to session reads. */
    suspend fun profile(handle: String): ThreadsProfile = accounts.profile(handle)

    /** [handle]'s profile card from the cookie API. */
    suspend fun sessionProfile(handle: String): ThreadsProfile = accounts.sessionProfile(handle)

    /**
     * [handle]'s profile card from its public `threads.com/@handle` page, no
     * login. Remembered for [CARD_TTL_MILLIS], as an account's threads are,
     * so a profile opened again asks Meta nothing; [force] reads the page again.
     */
    suspend fun guestProfile(handle: String, force: Boolean = false): ThreadsProfile = profiles.guestProfile(handle, force)

    /**
     * [handle]'s threads. Guest GraphQL by default; the cookie API only when the
     * reader opted in, and even then the guest read stands in when it fails or
     * comes back empty, so a dead session does not empty the account.
     */
    suspend fun userThreads(handle: String, count: Int = POSTS_PER_ACCOUNT): Page<ThreadsPost> = accounts.userThreads(handle, count)

    /**
     * The first page of the Bearer session's For you timeline, at most
     * [limit] threads: the one read in the last [CARD_TTL_MILLIS] unless
     * [fresh], as an account's threads are held, so coming back to Home
     * spends the account nothing.
     */
    suspend fun followingTimeline(limit: Int = 40, fresh: Boolean = false): Page<ThreadsPost> = home.followingTimeline(limit, fresh)

    /**
     * One page of the Bearer session's For you timeline, as the Threads app
     * reads its home: the first page, or with [cursor] (the `next_max_id` of
     * the page before) the one after it. [Page.next] is null once Meta says
     * there is no more. A read only: `feed_view_info` is sent empty, so no
     * post is reported as seen.
     */
    suspend fun forYouTimeline(cursor: String? = null): Page<ThreadsPost> = home.forYouTimeline(cursor)

    /**
     * What threads.com's front page shows a logged-out browser: the threads
     * Meta recommends to everyone. One page, since Meta names no cursor a
     * guest can follow; empty when it shows a guest its sign-in page instead.
     * It spends no session, and its LSD token serves the next profile read.
     */
    suspend fun guestForYou(): Page<ThreadsPost> = lists.guestForYou()

    /** The front page's threads after [cursor], as [guestForYou]'s list goes on. */
    suspend fun moreRecommended(cursor: String): ThreadsMore<ThreadsPost> = lists.moreRecommended(cursor)

    /** [handle]'s threads after [cursor], the cursor [profileNext] gave. */
    suspend fun moreThreads(handle: String, cursor: String): ThreadsMore<ThreadsPost> = profiles.moreThreads(handle, cursor)

    /** [handle]'s replies after [cursor], the cursor [guestReplies] gave. */
    suspend fun moreReplies(handle: String, cursor: String): ThreadsMore<ThreadsPost> = profiles.moreReplies(handle, cursor)

    /** [handle]'s reposts after [cursor], the cursor [guestReposts] gave. */
    suspend fun moreReposts(handle: String, cursor: String): ThreadsMore<ThreadsPost> = profiles.moreReposts(handle, cursor)

    /** [handle]'s media after [cursor], the cursor [guestMedia] gave. */
    suspend fun moreMedia(handle: String, cursor: String): ThreadsMore<ThreadsPost> = profiles.moreMedia(handle, cursor)

    /**
     * A community's own page as a guest is shown it ([ThreadsCommunities.url]):
     * the first post of each thread it carries, the topics they are filed
     * under with their marks, and the cursor after them when the page names
     * one. Read off the caller's thread.
     */
    suspend fun communityPage(url: String): ThreadsSearchFound = lists.communityPage(url)

    /** A community page's posts after [cursor], the cursor [communityPage] gave. */
    suspend fun moreCommunity(url: String, cursor: String): ThreadsMore<ThreadsPost> = lists.moreCommunity(url, cursor)

    /** What a search found after [cursor], the cursor [searchFound] gave. */
    suspend fun moreFound(query: String, tag: Boolean, recent: Boolean, cursor: String): ThreadsMore<ThreadsPost> =
        lists.moreFound(query, tag, recent, cursor)

    /** The reply threads under the post [targetId] at [postUrl] after [cursor], the cursor its [postPage] gave. */
    suspend fun moreReplyThreads(postUrl: String, targetId: String, cursor: String): ThreadsMore<ThreadsReplyThread> =
        conversations.moreReplyThreads(postUrl, targetId, cursor)

    /** The cursor after the threads [handle]'s page showed when it was last read; null when it named none. */
    fun profileNext(handle: String): String? = profiles.profileNext(handle)

    /**
     * [handle]'s public threads without a session: guest GraphQL with the LSD
     * token and user id its page carries, else the threads the page itself
     * embeds. A known id and a fresh token skip the page: one request, not two.
     */
    suspend fun guestAccount(handle: String): Page<ThreadsPost> = profiles.guestAccount(handle)

    /**
     * A post page as [ThreadsPostPage] reads it: the post, what it answers,
     * its replies and the posts Threads suggests beside it. Remembered for ten
     * minutes and shared while in flight, so opening the same post again asks
     * Meta nothing; [force] asks again.
     */
    suspend fun postPage(postUrl: String, force: Boolean = false): ThreadsPostPage = conversations.postPage(postUrl, force)

    /** A post page's chains: the conversation leading to the post, then each reply thread. */
    suspend fun postChains(postUrl: String, force: Boolean = false): List<List<ThreadsPost>> = postPage(postUrl, force).conversationChains

    /** Every post of a post page, root and replies; empty when Meta embedded none. */
    suspend fun postThread(postUrl: String): List<ThreadsPost> = postChains(postUrl).flatten()

    /** [handle]'s replies, from the public `/@handle/replies` page; empty when Meta did not embed them for a guest. */
    suspend fun guestReplies(handle: String): Page<ThreadsPost> = profiles.guestReplies(handle)

    /**
     * What [handle] reposted, from the public `/@handle/reposts` page: the
     * profile's own page does not carry its reposts. Empty when Meta embedded
     * none for a guest; the cursor after them when the page named one.
     */
    suspend fun guestReposts(handle: String): Page<ThreadsPost> = profiles.guestReposts(handle)

    /**
     * [handle]'s posts with a picture or a video, from the public
     * `/@handle/media` page (Threads' own Media tab): its threads and its
     * replies alike, without the posts of others they are shown under.
     * Empty when Meta embedded none for a guest; the cursor after them when
     * the page named one.
     */
    suspend fun guestMedia(handle: String): Page<ThreadsPost> = profiles.guestMedia(handle)

    /**
     * [handle]'s threads as the reader's own account is shown them, for a
     * profile a guest is shown nothing of (a private account the reader
     * follows on Threads): asked only when its profile is opened, whatever
     * the switch for background reads says, through the guard as every
     * session read. Empty when Meta gives the account none.
     */
    suspend fun sessionThreads(handle: String, count: Int = POSTS_PER_ACCOUNT): Page<ThreadsPost> = accounts.sessionThreads(handle, count)

    /**
     * What Threads' public search finds for [query], as a logged-out browser sees
     * it: the top posts, the most recent with [recent], or with [tag] the posts
     * filed under that topic.
     */
    suspend fun searchPosts(query: String, tag: Boolean = false, recent: Boolean = false): Page<ThreadsPost> = lists.searchPosts(query, tag, recent)

    /** [searchPosts] with the topics its posts are filed under, the page read off the caller's thread. */
    suspend fun searchFound(query: String, tag: Boolean = false, recent: Boolean = false): ThreadsSearchFound = lists.searchFound(query, tag, recent)

    /**
     * Meta's trending topics, as threads.com's empty search page shows a
     * guest ([ThreadsTrends]): one public page, no session. Remembered for
     * [TRENDS_TTL_MILLIS] so the search page asks once however often it is
     * opened; [force] reads again. Empty when the page carries none or sends
     * a guest to sign in. Read off the caller's thread. A page without
     * trends is followed by the query its client asks them with
     * ([ThreadsBundleReads.TRENDING_TOPICS]) once that read's doc id is
     * known; until then nothing more is asked.
     */
    suspend fun trends(force: Boolean = false): List<ThreadsTrend> = discovery.trends(force)

    /** The trends read in the last [TRENDS_TTL_MILLIS], asking Meta nothing; null when there are none that fresh. */
    fun knownTrends(): List<ThreadsTrend>? = discovery.knownTrends()

    /** Whether the replies under a reply can be read in place ([deeperReplies]): only once that read's doc id is known. */
    val readsDeeperReplies: Boolean get() = repairs().inlineRepliesDocId.isNotEmpty()

    /**
     * The replies Meta holds under the reply [post] beyond what its
     * conversation's page carried ([ThreadsBundleReads.INLINE_REPLIES]), as
     * one thread: a guest read, asked as the post's own page asks it. Null,
     * with nothing asked, while the read is off ([readsDeeperReplies]) or the
     * post has no link or media id; null too when Meta refuses or answers in
     * a shape not understood, and the thread goes on at the post's own page
     * as before. A throttle or a server that failed is thrown. It is asked
     * with every variable the query declares ([ThreadsBundleReads.inlineReplies]):
     * the post whose page carried the reply and where its thread's rest
     * starts are those of the conversation it was read in, when it was.
     */
    suspend fun deeperReplies(post: ThreadsPost): ThreadsReplyThread? = conversations.deeperReplies(post)

    /** Whether what Threads says about a profile can be read ([aboutProfile]): only once that read's doc id is known. */
    val readsAboutProfile: Boolean get() = repairs().aboutProfileDocId.isNotEmpty()

    /**
     * What Threads' "About this profile" says of [handle]
     * ([ThreadsBundleReads.ABOUT_PROFILE]): a guest read, asked as the
     * profile's page asks it, the account's id taken from its card. Null,
     * with nothing asked, while the read is off ([readsAboutProfile]); null
     * too when the account's id is not known, Meta refuses, or the answer
     * says nothing this reads. A throttle or a server that failed is thrown.
     */
    suspend fun aboutProfile(handle: String): ThreadsProfileAbout? = profiles.aboutProfile(handle)

    /** Whether a guest's people search can be asked ([guestPeople]): only once that read's doc id is known. */
    val readsGuestPeople: Boolean get() = repairs().searchUsersDocId.isNotEmpty()

    /**
     * The accounts Threads' people search finds a guest for [query]
     * ([ThreadsBundleReads.SEARCH_USERS]), asked as its search page asks
     * it. Null, with nothing asked, while the read is off
     * ([readsGuestPeople]) or the words are blank; null too when Meta
     * refuses, and empty when its answer names no account. A throttle or a
     * server that failed is thrown. A read only: no one is followed.
     */
    suspend fun guestPeople(query: String): List<ThreadsProfile>? = discovery.guestPeople(query)

    /** Whether the accounts Threads recommends a guest can be asked ([recommendedPeople]): only once that read's doc id is known. */
    val readsRecommendedPeople: Boolean get() = repairs().recommendedUsersDocId.isNotEmpty()

    /**
     * The accounts Threads recommends a guest on its search page
     * ([ThreadsBundleReads.RECOMMENDED_USERS]). Empty, with nothing asked,
     * while the read is off ([readsRecommendedPeople]); empty too when Meta
     * refuses or fails, since a suggestion is never worth an error.
     * Remembered as the trends are. A read only: no one is followed.
     */
    suspend fun recommendedPeople(): List<ThreadsProfile> = discovery.recommendedPeople()

    /** One guest GraphQL query, as a logged-out threads.com page at [referer] asks it with its [lsd] token; paced as a guest read. */
    internal suspend fun guestQuery(query: GuestQuery, lsd: String, referer: String, path: String = ThreadsLinks.GRAPHQL): XResponse =
        guest.graphql(query, lsd, referer, path)

    /** [text] trimmed when it is a numeric id, as Meta keeps users and media under; null otherwise. */
    private fun numeric(text: String): String? = text.trim().takeIf { it.isNotEmpty() && it.all(Char::isDigit) }

    companion object {
        /** How many posts one account's read brings into a feed (XTA's threadsPostsPerAccount). */
        const val POSTS_PER_ACCOUNT = 20

        /** How long a profile's card is reused: as long as its threads ([ThreadsReader.CACHE_TTL_MILLIS]). */
        internal const val CARD_TTL_MILLIS = 10 * 60 * 1000L

        /** How long Meta's trending topics are kept: they move through the day, not by the minute. */
        internal const val TRENDS_TTL_MILLIS = 30 * 60 * 1000L

        /** How many handles' ids are remembered: the ones learnt last, so a reader's searches never grow the settings without end. */
        internal const val USER_IDS_KEPT = 400
    }
}
