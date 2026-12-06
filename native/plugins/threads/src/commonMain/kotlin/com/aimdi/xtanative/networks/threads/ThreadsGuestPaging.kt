package com.aimdi.xtanative.networks.threads

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl

/**
 * The pages after a guest list's first, asked of guest GraphQL as
 * threads.com's own client asks them: the query a page names with its
 * cursor ([ThreadsNextPages]), and, where that query names no doc id, is
 * refused or brings nothing, the list's refetch query ([ThreadsRefetch]).
 */
internal class ThreadsGuestPaging(private val guest: ThreadsGuestRequests, private val repairs: () -> ThreadsRepairs) {
    /**
     * The page after [cursor] of the list [page] shows, as threads.com's
     * client asks it, its posts read by [read]. A throttle or a server that
     * failed is thrown, to be retried; an answer in a shape not understood
     * (a refusal, HTML, errors and nothing else) is [ThreadsMore.refused],
     * and the list's rest is left to threads.com. Where the list's own query
     * is refused or brings nothing and names no page after, the list's
     * [refetch] query is asked for the same page once, and what it brings is
     * the page; when it brings nothing either, the answer is the first one.
     */
    suspend fun <T> more(cursor: String, page: HttpUrl, refetch: ThreadsRefetch? = null, read: (List<JsonElement>) -> List<T>): ThreadsMore<T> {
        val asked = ThreadsNextPage.decode(cursor) ?: return refused()
        val lsd = guest.freshLsd() ?: ThreadsPages.lsd(guest.page(page)) ?: return refused()
        val own = morePage(asked, lsd, page, read)
        if (own.items.isNotEmpty() || own.next != null) return own
        val other = refetched(asked, refetch) ?: return own
        val fallen = try {
            morePage(other, lsd, page, read)
        } catch (e: Exception) {
            // The fallback failing is no news: the list ends as it would have without it.
            if (!e.isReadFailure()) throw e
            return own
        }
        return if (fallen.items.isNotEmpty()) fallen else own
    }

    /** [refetch] as a first page's fallback ([ThreadsNextPages.first]), started from [id] where the page preloaded no variables. */
    fun refetchBy(refetch: ThreadsRefetch, id: () -> String?): ThreadsRefetchBy =
        ThreadsRefetchBy(refetch.query, repairs().refetchDocId(refetch)) { refetch.seed(id()) }

    /** One next page asked and read: [asked]'s query with its cursor, a refetch query with Relay's provided variables beside its own. */
    private suspend fun <T> morePage(asked: ThreadsNextPage, lsd: String, page: HttpUrl, read: (List<JsonElement>) -> List<T>): ThreadsMore<T> {
        val variables = if (ThreadsRefetch.named(asked.query) == null) asked.requestVariables else ThreadsRelayProviders.with(asked.requestVariables, guest.providers())
        val answers = guest.answered(GuestQuery(asked.docId, asked.query, variables, GuestQuery.relayForm(asked.query)), lsd, page) ?: return refused()
        val roots = answers.filter { (it as? JsonObject)?.get("data") is JsonObject }
        if (roots.isEmpty()) return refused()
        val items = withContext(Dispatchers.Default) { read(roots) }
        val next = roots.firstNotNullOfOrNull { ThreadsNextPages.after(asked, it) }?.encoded()
        val failed = items.isEmpty() && next == null && answers.any { (it as? JsonObject)?.get("errors") is JsonArray }
        return ThreadsMore(items, next, refused = failed)
    }

    /**
     * The same page as [asked], asked by [refetch]'s query instead: null when
     * the list has none, its doc id is empty ([ThreadsRepairs.refetchDocId]),
     * or [asked] is that query already.
     */
    private fun refetched(asked: ThreadsNextPage, refetch: ThreadsRefetch?): ThreadsNextPage? {
        if (refetch == null || asked.query == refetch.query) return null
        val docId = repairs().refetchDocId(refetch).ifEmpty { return null }
        return asked.copy(query = refetch.query, docId = docId)
    }

    private fun <T> refused() = ThreadsMore<T>(emptyList(), null, refused = true)
}
