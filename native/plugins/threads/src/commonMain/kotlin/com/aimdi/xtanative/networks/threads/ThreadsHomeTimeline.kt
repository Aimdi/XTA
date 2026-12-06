package com.aimdi.xtanative.networks.threads

import com.aimdi.xtanative.networks.Page
import com.aimdi.xtanative.networks.threads.ThreadsFailure.NOT_CONFIGURED
import okhttp3.HttpUrl

/**
 * The Bearer session's For you timeline, as the Threads app reads its home
 * ([ThreadsDirectClient.forYouTimeline] and the reads beside it): its first
 * page held as long as an account's threads, so coming back to Home spends
 * the account nothing, and the accounts its last page carried between its
 * posts. Each read is told where the client offers it.
 */
internal class ThreadsHomeTimeline(private val signedIn: ThreadsSessionRequests, private val clock: () -> Long) {
    private val firstPage = ThreadsRecent<List<ThreadsPost>>(1, ThreadsDirectClient.CARD_TTL_MILLIS, clock)

    /** The accounts the last page read carried between its posts, and when ([suggestions]). */
    private var suggested: Pair<Long, List<ThreadsSuggestedAccount>>? = null

    suspend fun followingTimeline(limit: Int, fresh: Boolean): Page<ThreadsPost> {
        if (!fresh) firstPage[HOME]?.let { return Page(it.take(limit), null) }
        val items = forYouTimeline(null).items
        firstPage[HOME] = items
        return Page(items.take(limit), null)
    }

    suspend fun forYouTimeline(cursor: String?): Page<ThreadsPost> {
        val token = signedIn.current.bearerToken ?: throw ThreadsException(NOT_CONFIGURED, "no bearer")
        val device = signedIn.deviceId()
        val after = cursor?.trim()?.ifEmpty { null }
        val body = signedIn.read(timelineUrl(device, after), signedIn.bearerHeaders(token, device), paging = after != null)
        ThreadsSuggested.fromTimeline(body).takeIf { it.isNotEmpty() }?.let { found -> synchronized(this) { suggested = clock() to found } }
        val next = (body["next_max_id"].string ?: body["next_max_id"].integer?.toString())?.trim()?.ifEmpty { null }
        return Page(ThreadsParser.feed(body), next.takeIf { body["more_available"].boolean != false })
    }

    fun suggestions(): Pair<Long, List<ThreadsSuggestedAccount>>? = synchronized(this) { suggested }

    /** A new session: the old one's first page is no answer for it. */
    fun forget() = firstPage.clear()

    /** The timeline's page after [after], or its first; the parameters threads-go's HomeTimeline sends, since `pagination_source` alone now answers 404. */
    private fun timelineUrl(device: String, after: String?): HttpUrl = ThreadsLinks.address(
        ThreadsLinks.INSTAGRAM,
        "/api/v1/feed/text_post_app_timeline/",
        listOfNotNull(
            "feed_type" to "for_you",
            "feed_view_info" to "[]",
            "reason" to (if (after == null) "cold_start_fetch" else "pagination"),
            "client_session_id" to device,
            "pagination_source_module" to "feed_unit",
            after?.let { "max_id" to it },
        ),
    )

    private companion object {
        const val HOME = "home"
    }
}
