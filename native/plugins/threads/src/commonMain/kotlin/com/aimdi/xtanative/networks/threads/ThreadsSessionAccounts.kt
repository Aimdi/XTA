package com.aimdi.xtanative.networks.threads

import com.aimdi.xtanative.networks.Page
import com.aimdi.xtanative.networks.threads.ThreadsFailure.NOT_CONFIGURED
import com.aimdi.xtanative.networks.threads.ThreadsFailure.NO_SUCH_FEED
import com.aimdi.xtanative.networks.threads.ThreadsFailure.UNREACHABLE
import kotlinx.serialization.json.JsonArray

/**
 * Accounts as the reader's session reads them ([ThreadsDirectClient.profile]
 * and the reads beside it): the one the cookies sign in as, people search,
 * an account's id, card and threads by the cookie API, and the accounts
 * Threads suggests the reader. Where a guest can read the same, the guest's
 * read comes first or stands in ([profiles]), so a dead session does not
 * empty an account. Each read is told where the client offers it.
 */
internal class ThreadsSessionAccounts(
    private val signedIn: ThreadsSessionRequests,
    private val api: ThreadsSessionApi,
    private val ids: ThreadsUserIds,
    private val profiles: ThreadsProfileReads,
    private val repairs: () -> ThreadsRepairs,
) {
    suspend fun currentUser(): ThreadsProfile {
        val current = signedIn.requireCookies()
        val url = ThreadsLinks.web("/api/v1/accounts/current_user/", listOf("edit" to "true"))
        return ThreadsParser.profile(signedIn.read(url, signedIn.cookieHeaders(current))["user"])
            ?: throw ThreadsException(UNREACHABLE, "current_user missing user", manual = true)
    }

    suspend fun resolveUserId(handle: String): String {
        val key = handle.lowercase()
        ids.known(key)?.let { return it }
        signedIn.requireCookies()
        return searchUserId(key).also { ids.remember(key, it) }
    }

    suspend fun searchUsers(query: String, count: Int = 10): Page<ThreadsProfile> {
        val current = signedIn.requireCookies()
        val words = query.trim().removePrefix("@")
        if (words.isEmpty()) return Page(emptyList(), null)
        val url = ThreadsLinks.web("/api/v1/users/search/", listOf("q" to words, "count" to "$count"))
        val body = api.remembered("search|${words.lowercase()}|$count", fresh = false) {
            signedIn.read(url, signedIn.cookieHeaders(current)).also { answer ->
                if (answer["users"].raw !is JsonArray) throw ThreadsException(UNREACHABLE, "$url: no users", manual = true)
            }
        }
        val users = body["users"].list.mapNotNull(ThreadsParser::profile)
        users.filter { it.pk.isNotEmpty() }.forEach { ids.remember(it.username.lowercase(), it.pk) }
        return Page(users, null)
    }

    suspend fun userIdFor(handle: String): String {
        val key = handle.trim().removePrefix("@").lowercase()
        ids.known(key)?.let { return it }
        val fromPage = try {
            profiles.guestProfile(key, force = false).pk.ifEmpty { null }
        } catch (e: Exception) {
            if (!e.isReadFailure() || !signedIn.current.hasCookies) throw e
            null
        }
        return fromPage ?: resolveUserId(key)
    }

    suspend fun profile(handle: String): ThreadsProfile {
        try {
            return profiles.guestProfile(handle, force = false)
        } catch (e: Exception) {
            val current = signedIn.current
            if (!e.isReadFailure() || !current.useSessionApis || !current.hasCookies) throw e
        }
        return sessionProfile(handle)
    }

    suspend fun sessionProfile(handle: String): ThreadsProfile {
        val current = signedIn.requireCookies()
        val id = resolveUserId(handle)
        val url = ThreadsLinks.web("/api/v1/users/$id/info/")
        return ThreadsParser.profile(signedIn.read(url, signedIn.cookieHeaders(current))["user"])
            ?: throw ThreadsException(NO_SUCH_FEED, "profile missing: @$handle", manual = true)
    }

    suspend fun userThreads(handle: String, count: Int): Page<ThreadsPost> {
        val current = signedIn.current
        if (current.useSessionApis && current.hasCookies) {
            val posts = try {
                cookieThreads(current, handle, count)
            } catch (e: Exception) {
                if (!e.isReadFailure()) throw e
                emptyList()
            }
            if (posts.isNotEmpty()) return Page(posts, null)
        }
        return profiles.guestAccount(handle)
    }

    suspend fun sessionThreads(handle: String, count: Int): Page<ThreadsPost> =
        Page(cookieThreads(signedIn.requireCookies(), handle, count), null)

    suspend fun suggestedPeople(routes: ThreadsSuggestedRoutes, fresh: Boolean): List<ThreadsSuggestedAccount> {
        val current = signedIn.current
        return when {
            routes.query && current.hasCookies -> {
                val docId = repairs().recommendedUsersDocId.ifEmpty { ThreadsSuggested.QUERY_DOC_ID }
                ThreadsSuggested.fromQuery(api.remembered("suggested|query|$docId", fresh) { signedIn.query(ThreadsSuggested.QUERY, docId, ThreadsSuggested.variables()) })
            }
            routes.path && current.hasDirectAuth -> ThreadsSuggested.fromRest(api.api("suggested", ThreadsSuggested.PATHS, ThreadsSuggested.params(), fresh = fresh))
            else -> throw ThreadsException(NOT_CONFIGURED, "no route for suggestions", manual = true)
        }
    }

    /** [handle]'s threads, at most [count], from the cookie API with [current]'s cookies. */
    private suspend fun cookieThreads(current: ThreadsSession, handle: String, count: Int): List<ThreadsPost> {
        val id = resolveUserId(handle)
        val url = ThreadsLinks.web("/api/v1/text_feed/$id/profile/", listOf("count" to "$count"))
        return ThreadsParser.feed(signedIn.read(url, signedIn.cookieHeaders(current)))
    }

    /** The id of the account people search finds under exactly [handle]; [NO_SUCH_FEED] when it finds none. */
    private suspend fun searchUserId(handle: String): String = searchUsers(handle).items
        .filter { it.username.lowercase() == handle.lowercase() }
        .firstNotNullOfOrNull { it.pk.ifEmpty { null } ?: it.id.ifEmpty { null } }
        ?: throw ThreadsException(NO_SUCH_FEED, "user not found: $handle", manual = true)
}
