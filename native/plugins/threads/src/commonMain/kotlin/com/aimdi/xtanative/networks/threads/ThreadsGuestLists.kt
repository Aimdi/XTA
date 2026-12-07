package com.aimdi.xtanative.networks.threads

import com.aimdi.xtanative.networks.Page
import com.aimdi.xtanative.networks.threads.ThreadsFailure.SIGN_IN_REQUIRED
import com.aimdi.xtanative.networks.threads.ThreadsFailure.UNREACHABLE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * The public lists a guest browses besides a profile's
 * ([ThreadsDirectClient.searchFound] and the reads beside it): what Threads'
 * search finds, a community's own page, and threads.com's front page, each
 * with the pages after its first. Each read is told where the client offers it.
 */
internal class ThreadsGuestLists(private val guest: ThreadsGuestRequests, private val paging: ThreadsGuestPaging) {
    suspend fun searchPosts(query: String, tag: Boolean, recent: Boolean): Page<ThreadsPost> =
        Page(ThreadsPages.searchResults(guest.page(ThreadsLinks.searchUrl(query, tag, recent)), query, tag), null)

    suspend fun searchFound(query: String, tag: Boolean, recent: Boolean): ThreadsSearchFound {
        val body = guest.page(ThreadsLinks.searchUrl(query, tag, recent))
        return withContext(Dispatchers.Default) {
            val refetch = paging.refetchBy(ThreadsRefetch.SEARCH) { query.trim().takeIf { !tag && !recent } }
            ThreadsSearchReading.read(body, query, tag).copy(next = ThreadsNextPages.first(body, refetch) { "Search" in it.query.orEmpty() }?.encoded())
        }
    }

    suspend fun moreFound(query: String, tag: Boolean, recent: Boolean, cursor: String): ThreadsMore<ThreadsPost> =
        paging.more(cursor, ThreadsLinks.searchUrl(query, tag, recent), ThreadsRefetch.SEARCH) { ThreadsPages.searchResults(ThreadsPages.chainsIn(it), query, tag) }

    suspend fun communityPage(url: String): ThreadsSearchFound {
        val page = communityUrl(url) ?: throw ThreadsException(UNREACHABLE, "not a threads.com page: $url")
        val body = guest.page(page)
        return withContext(Dispatchers.Default) {
            val posts = ThreadsPages.profileThreads(ThreadsPages.chains(body), "").distinctBy { it.id }
            ThreadsSearchFound(posts, ThreadsSearchReading.topics(posts, ThreadsSearchReading.marks(body)), ThreadsNextPages.first(body) { true }?.encoded())
        }
    }

    suspend fun moreCommunity(url: String, cursor: String): ThreadsMore<ThreadsPost> {
        val page = communityUrl(url) ?: return ThreadsMore(emptyList(), null, refused = true)
        return paging.more(cursor, page) { ThreadsPages.profileThreads(ThreadsPages.chainsIn(it), "") }
    }

    suspend fun guestForYou(): Page<ThreadsPost> {
        val page = try {
            guest.page(ThreadsLinks.web("/"))
        } catch (e: ThreadsException) {
            if (e.failure != SIGN_IN_REQUIRED) throw e
            return Page(emptyList(), null)
        }
        return withContext(Dispatchers.Default) {
            Page(ThreadsPages.recommended(page), ThreadsNextPages.first(page, paging.refetchBy(ThreadsRefetch.FRONT_PAGE) { null }, wanted = ::isFeed)?.encoded())
        }
    }

    suspend fun moreRecommended(cursor: String): ThreadsMore<ThreadsPost> =
        paging.more(cursor, ThreadsLinks.web("/"), ThreadsRefetch.FRONT_PAGE) { ThreadsPages.profileThreads(ThreadsPages.chainsIn(it), "") }

    private fun communityUrl(url: String): HttpUrl? = ThreadsCommunities.threadsPage(url)?.toHttpUrlOrNull()

    private fun isFeed(info: ThreadsPageInfo): Boolean = "Feed" in info.query.orEmpty()
}
