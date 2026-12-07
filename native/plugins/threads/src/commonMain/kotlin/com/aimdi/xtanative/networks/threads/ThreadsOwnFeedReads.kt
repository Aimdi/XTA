package com.aimdi.xtanative.networks.threads

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.networks.Page
import com.aimdi.xtanative.networks.threads.ThreadsFailure.NO_SUCH_FEED
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The signed-in reader's own feeds ([ThreadsDirectClient.ownFeed] and
 * [ThreadsDirectClient.webForYou]): the Following feed, the posts they
 * saved or liked, and the For you threads.com shows their cookies, read
 * from the page Meta has for each where it has one, else from the API.
 * Each read is told where the client offers it.
 */
internal class ThreadsOwnFeedReads(private val signedIn: ThreadsSessionRequests, private val api: ThreadsSessionApi) {
    suspend fun ownFeed(feed: ThreadsOwnFeed, cursor: String?, fresh: Boolean): Page<ThreadsPost> {
        ThreadsNextPage.decode(cursor)?.let { return ownMore(it) }
        if (cursor != null || !signedIn.current.hasCookies) return ownApi(feed, cursor, fresh)
        // The saved posts' API path is known to be there; the liked ones' and the Following feed's are not, their pages are.
        // The liked posts' page is their one read: every API guess was a 404, and is not asked again.
        if (feed == ThreadsOwnFeed.LIKED) return ownPage(ThreadsOwnFeeds.webPage(feed))
        if (feed == ThreadsOwnFeed.FOLLOWING) attemptOwnPage(feed)?.let { return it }
        return try {
            ownApi(feed, null, fresh)
        } catch (e: ThreadsException) {
            if (e.failure != NO_SUCH_FEED || feed != ThreadsOwnFeed.SAVED) throw e
            attemptOwnPage(feed) ?: throw e
        }
    }

    suspend fun webForYou(cursor: String?): Page<ThreadsPost> =
        ThreadsNextPage.decode(cursor)?.let { ownMore(it) } ?: ownPage("/")

    /** [feed]'s page on threads.com, read with the cookies; null when Meta has no such page, so that the API is asked. */
    private suspend fun attemptOwnPage(feed: ThreadsOwnFeed): Page<ThreadsPost>? = try {
        // A page with no post in it may be one that embeds none: the API is asked then.
        ownPage(ThreadsOwnFeeds.webPage(feed)).takeIf { it.items.isNotEmpty() }
    } catch (e: ThreadsException) {
        if (e.failure != NO_SUCH_FEED) throw e
        null
    }

    /**
     * The posts a signed-in page of threads.com embeds, each thread's first,
     * and the cursor after them when the page names one for its own list.
     */
    private suspend fun ownPage(path: String): Page<ThreadsPost> {
        val body = signedIn.page(ThreadsLinks.web(path))
        return withContext(Dispatchers.Default) {
            val posts = ThreadsPages.profileThreads(ThreadsPages.chains(body), "")
            Page(posts, ThreadsNextPages.first(body) { ThreadsOwnFeeds.isOwnList(it.query) }?.encoded().takeIf { posts.isNotEmpty() })
        }
    }

    /** The page after one a signed-in page named, asked as its client asks it: the page's own query, with the cookies. */
    private suspend fun ownMore(asked: ThreadsNextPage): Page<ThreadsPost> {
        val root = signedIn.query(asked.query, asked.docId, asked.requestVariables).raw ?: return Page(emptyList(), null)
        return withContext(Dispatchers.Default) {
            val posts = ThreadsPages.profileThreads(ThreadsPages.chainsIn(listOf(root)), "")
            Page(posts, ThreadsNextPages.after(asked, root)?.encoded().takeIf { posts.isNotEmpty() })
        }
    }

    /** [feed] from the API behind Threads; an answer that cannot be the Following feed is taken for a path that does not serve it. */
    private suspend fun ownApi(feed: ThreadsOwnFeed, cursor: String?, fresh: Boolean): Page<ThreadsPost> {
        val accepts: (J) -> Boolean = if (feed == ThreadsOwnFeed.FOLLOWING) ThreadsOwnFeeds::isFollowing else { _ -> true }
        val body = api.api("own:$feed", ThreadsOwnFeeds.paths(feed), ThreadsOwnFeeds.params(feed, cursor, signedIn.deviceId()), accepts = accepts, paging = cursor != null, fresh = fresh)
        return ThreadsOwnFeeds.page(body)
    }
}
