package com.aimdi.xtanative.networks.threads

import com.aimdi.xtanative.networks.threads.ThreadsFailure.UNREACHABLE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A post's conversation as a guest is shown it ([ThreadsDirectClient.postPage]
 * and the reads beside it): its page, read once while in flight and
 * remembered ten minutes; the reply threads after the page's; and the
 * replies under a reply its page did not carry, asked where that reply was
 * read. Each read is told where the client offers it.
 */
internal class ThreadsConversationReads(
    private val guest: ThreadsGuestRequests,
    private val signedIn: ThreadsSessionRequests,
    private val paging: ThreadsGuestPaging,
    private val repairs: () -> ThreadsRepairs,
    clock: () -> Long,
) {
    private val reads = SingleFlight<ThreadsPostPage>()
    private val pages = ThreadsRecent<ThreadsPostPage>(PAGES_KEPT, TTL_MILLIS, clock)

    /** Where each reply read sits: the post whose page carried its thread, and where Meta says the thread's rest starts. */
    private val replyPlaces = LinkedHashMap<String, ReplyPlace>()

    suspend fun postPage(postUrl: String, force: Boolean): ThreadsPostPage {
        val url = ThreadsLinks.canonicalPostUrl(postUrl) ?: throw ThreadsException(UNREACHABLE, "not a threads url: $postUrl")
        val key = ThreadsLinks.shortcode(url.toString()) ?: url.toString()
        if (!force) pages[key]?.let { return it }
        return reads.run(key) {
            val body = guest.opened(url, signedIn)
            // A post's page is a megabyte of scripts: read off the caller's thread, which is a screen's.
            withContext(Dispatchers.Default) { read(body).also { remember(key, it) } }
        }
    }

    suspend fun moreReplyThreads(postUrl: String, targetId: String, cursor: String): ThreadsMore<ThreadsReplyThread> {
        val url = ThreadsLinks.canonicalPostUrl(postUrl) ?: return ThreadsMore(emptyList(), null, refused = true)
        val permalink = ThreadsLinks.shortcode(url.toString())?.let(ThreadsPeople::idOfShortcode)
        return paging.more(cursor, url, ThreadsRefetch.REPLIES) { roots -> ThreadsPostPageReader.replyThreads(roots, targetId).also { rememberReplyPlaces(it, permalink) } }
    }

    suspend fun deeperReplies(post: ThreadsPost): ThreadsReplyThread? {
        val values = repairs()
        if (values.inlineRepliesDocId.isEmpty()) return null
        val url = post.url?.let(ThreadsLinks::canonicalPostUrl) ?: return null
        val media = ThreadsPeople.mediaId(post) ?: return null
        val place = synchronized(replyPlaces) { replyPlaces[post.id] }
        val variables = ThreadsBundleReads.inlineReplies(values.inlineRepliesVariable, media, place?.permalink, place?.pagingToken, values.inlineRepliesExpansion)
        val roots = guest.bundleRead(values.inlineRepliesDocId, ThreadsBundleReads.INLINE_REPLIES, variables, url) ?: return null
        return withContext(Dispatchers.Default) { ThreadsPostPageReader.deeper(roots, post.id) }
            ?.also { rememberReplyPlaces(listOf(it), place?.permalink) }
    }

    /** A post page's [body] read, with the cursor after its replies; where each reply sits is kept. */
    private fun read(body: String): ThreadsPostPage {
        val read = ThreadsPostPage.read(body)
        val permalink = read.target?.let(ThreadsPeople::mediaId)
        val next = ThreadsNextPages.first(body, paging.refetchBy(ThreadsRefetch.REPLIES) { permalink }) { it.path.endsWith(REPLIES_PAGE_INFO) }?.encoded()
        rememberReplyPlaces(read.replies, permalink)
        return read.copy(repliesNext = next)
    }

    /** Keeps [page] as [key]'s when it carries a conversation: an empty one is asked again. */
    private fun remember(key: String, page: ThreadsPostPage) {
        if (page.conversationChains.isNotEmpty()) pages[key] = page
    }

    /** Keeps where each post of [threads] sits, for [deeperReplies]: the post whose page carried it and its thread's token. */
    private fun rememberReplyPlaces(threads: List<ThreadsReplyThread>, permalink: String?) {
        if (threads.isEmpty()) return
        synchronized(replyPlaces) {
            threads.forEach { thread -> thread.posts.forEach { replyPlaces[it.id] = ReplyPlace(permalink, thread.pagingToken) } }
            while (replyPlaces.size > REPLY_PLACES_KEPT) replyPlaces.remove(replyPlaces.keys.first())
        }
    }

    /** Where a reply read sits: the media id of the post whose page carried it, and its thread's paging token, each when known. */
    private data class ReplyPlace(val permalink: String?, val pagingToken: String?)

    private companion object {
        const val REPLIES_PAGE_INFO = "media.text_post_app_info.direct_replies.page_info"
        const val TTL_MILLIS = 10 * 60 * 1000L
        const val PAGES_KEPT = 40
        const val REPLY_PLACES_KEPT = 2_000
    }
}
