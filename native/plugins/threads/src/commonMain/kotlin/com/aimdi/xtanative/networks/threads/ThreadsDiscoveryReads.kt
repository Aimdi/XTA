package com.aimdi.xtanative.networks.threads

import com.aimdi.xtanative.networks.threads.ThreadsFailure.SIGN_IN_REQUIRED
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement

/**
 * What threads.com's search page shows a guest besides posts
 * ([ThreadsDirectClient.trends] and the reads beside it): Meta's trending
 * topics, the accounts it recommends, and the accounts its people search
 * finds. Trends and recommendations are read once however many screens ask,
 * and remembered for [ThreadsDirectClient.TRENDS_TTL_MILLIS]. Each read is
 * told where the client offers it.
 */
internal class ThreadsDiscoveryReads(
    private val guest: ThreadsGuestRequests,
    private val ids: ThreadsUserIds,
    private val repairs: () -> ThreadsRepairs,
    clock: () -> Long,
) {
    private val trendReads = SingleFlight<List<ThreadsTrend>>()
    private val trendsRead = ThreadsRecent<List<ThreadsTrend>>(1, ThreadsDirectClient.TRENDS_TTL_MILLIS, clock)
    private val recommendedReads = SingleFlight<List<ThreadsProfile>>()
    private val recommendedRead = ThreadsRecent<List<ThreadsProfile>>(1, ThreadsDirectClient.TRENDS_TTL_MILLIS, clock)

    suspend fun trends(force: Boolean): List<ThreadsTrend> {
        if (!force) knownTrends()?.let { return it }
        return trendReads.run(TRENDS) {
            val body = try {
                guest.page(ThreadsLinks.web("/search"))
            } catch (e: ThreadsException) {
                if (e.failure != SIGN_IN_REQUIRED) throw e
                ""
            }
            withContext(Dispatchers.Default) { ThreadsTrends.read(body) }.ifEmpty { askedTrends() }
                .also { trendsRead[TRENDS] = it }
        }
    }

    fun knownTrends(): List<ThreadsTrend>? = trendsRead[TRENDS]

    suspend fun recommendedPeople(): List<ThreadsProfile> {
        val docId = repairs().recommendedUsersDocId
        if (docId.isEmpty()) return emptyList()
        recommendedRead[RECOMMENDED]?.let { return it }
        return recommendedReads.run(RECOMMENDED) {
            try {
                people(guest.bundleRead(docId, ThreadsBundleReads.RECOMMENDED_USERS, ThreadsBundleReads.people(null, null), ThreadsLinks.web("/search"))).orEmpty()
                    .also { found -> if (found.isNotEmpty()) recommendedRead[RECOMMENDED] = found }
            } catch (e: Exception) {
                if (!e.isReadFailure()) throw e
                emptyList()
            }
        }
    }

    suspend fun guestPeople(query: String): List<ThreadsProfile>? {
        val values = repairs()
        val words = query.trim().removePrefix("@").trim()
        if (values.searchUsersDocId.isEmpty() || words.isEmpty()) return null
        val variables = ThreadsBundleReads.people(values.searchUsersVariable, words)
        return people(guest.bundleRead(values.searchUsersDocId, ThreadsBundleReads.SEARCH_USERS, variables, ThreadsLinks.searchUrl(words, tag = false, recent = false)))
    }

    /** The trends guest GraphQL names when the search page carried none; none while the read is off, without a token, or refused. */
    private suspend fun askedTrends(): List<ThreadsTrend> = try {
        guest.bundleRead(repairs().trendingTopicsDocId, ThreadsBundleReads.TRENDING_TOPICS, ThreadsBundleReads.TRENDING_VARIABLES, ThreadsLinks.web("/search"), readPage = false, provided = ThreadsBundleReads.TRENDING_PROVIDED)
            ?.let(ThreadsTrends::fromRoots).orEmpty()
    } catch (e: Exception) {
        if (!e.isReadFailure()) throw e
        emptyList()
    }

    /** The accounts a people read's answers name, their ids remembered; null when Meta refused. */
    private suspend fun people(roots: List<JsonElement>?): List<ThreadsProfile>? {
        val found = withContext(Dispatchers.Default) { roots?.let(ThreadsGuestPeople::users) } ?: return null
        found.forEach { ids.remember(it.username.lowercase(), it.pk) }
        return found
    }

    private companion object {
        const val TRENDS = "trends"
        const val RECOMMENDED = "recommended"
    }
}
