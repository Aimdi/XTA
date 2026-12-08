package com.aimdi.xtanative.networks.hackernews

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XRequestBudget
import com.aimdi.xtanative.core.x.http.withRequestBudget
import com.aimdi.xtanative.networks.NetworkRequestException
import com.aimdi.xtanative.networks.Page
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl

/**
 * Hacker News read as a guest, as XTA's plugin reads it: Algolia's search
 * for the lists, search, submissions and threads; Firebase for Best and for
 * users. No login, vote, comment or submission.
 *
 * Lists come 50 stories a page; a page's `next` is the next page's number,
 * to pass back as `cursor`.
 */
class HackerNewsClient(
    private val http: XHttp,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private data class BestSnapshot(val ids: List<Long>, val fetchedAt: Long)

    private data class CachedStories(val stories: List<HnStory>, val fetchedAt: Long)

    private data class CachedItem(val story: HnStory?, val fetchedAt: Long)

    private sealed interface StoriesOutcome {
        class Loaded(val stories: List<HnStory>) : StoriesOutcome
        class Failed(val error: Exception) : StoriesOutcome
        data object Cancelled : StoriesOutcome
    }

    private sealed interface ItemOutcome {
        class Loaded(val story: HnStory?) : ItemOutcome
        class Failed(val error: Exception) : ItemOutcome
        data object Cancelled : ItemOutcome
    }

    @Volatile
    private var bestSnapshot: BestSnapshot? = null

    /** Per-host 429 cooldown deadlines (epoch millis), keeping Algolia and Firebase limits separate. */
    private val hostLimitedUntil = ConcurrentHashMap<String, Long>()
    private val authorCache = LinkedHashMap<String, CachedStories>(16, 0.75f, true)
    private val inFlightAuthors = ConcurrentHashMap<String, CompletableDeferred<StoriesOutcome>>()
    private val authorAsks = ConcurrentHashMap<String, Int>()
    private val itemCache = LinkedHashMap<Long, CachedItem>(64, 0.75f, true)
    private val inFlightItems = ConcurrentHashMap<Long, CompletableDeferred<ItemOutcome>>()
    /** One page of [feed]: the first when [cursor] is null. */
    suspend fun feed(feed: HnFeed, cursor: String? = null): Page<HnStory> {
        val page = pageOf(cursor)
        return when (feed) {
            HnFeed.BEST -> best(page)
            HnFeed.TOP -> algolia(SEARCH, "front_page", page)
            HnFeed.NEWEST -> algolia(SEARCH_BY_DATE, "story", page)
            HnFeed.ASK -> algolia(SEARCH, "ask_hn", page)
            HnFeed.SHOW -> algolia(SEARCH, "show_hn", page)
            HnFeed.JOBS -> algolia(SEARCH_BY_DATE, "job", page)
        }
    }

    /** Stories matching [query], most relevant first. */
    suspend fun search(query: String, cursor: String? = null): Page<HnStory> =
        algolia(SEARCH, "story", pageOf(cursor), query)

    /** The stories [author] submitted, newest first: what following an HN account reads. */
    suspend fun submissions(author: String, cursor: String? = null): Page<HnStory> =
        algolia(SEARCH_BY_DATE, "story,author_${author.trim()}", pageOf(cursor))

    /**
     * The latest stories submitted by any of [authors], batched into Algolia
     * OR-tag queries (`tags=story,(author_a,author_b,...)`), cached for
     * [AUTHORS_TTL_MILLIS] with in-flight deduplication unless [force] is true.
     */
    suspend fun submissionsOf(authors: List<String>, force: Boolean = false): List<HnStory> {
        val cleaned = authors.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (cleaned.isEmpty()) return emptyList()
        val key = cleaned.sorted().joinToString("\n")
        while (true) {
            if (!force) {
                cachedAuthors(key)?.takeIf { clock() - it.fetchedAt < AUTHORS_TTL_MILLIS }?.let { return it.stories }
                val existing = inFlightAuthors[key]
                if (existing != null) {
                    when (val outcome = existing.await()) {
                        is StoriesOutcome.Loaded -> return outcome.stories
                        is StoriesOutcome.Failed -> throw outcome.error
                        StoriesOutcome.Cancelled -> {
                            coroutineContext.ensureActive()
                            continue
                        }
                    }
                }
            }
            val mine = CompletableDeferred<StoriesOutcome>()
            if (force) {
                inFlightAuthors[key] = mine
            } else if (inFlightAuthors.putIfAbsent(key, mine) != null) {
                continue
            }
            val ask = authorAsks.merge(key, 1) { old, one -> old + one }
            return try {
                val stories = fetchAuthorsBatched(cleaned)
                if (authorAsks[key] == ask) rememberAuthors(key, stories)
                inFlightAuthors.remove(key, mine)
                mine.complete(StoriesOutcome.Loaded(stories))
                stories
            } catch (e: CancellationException) {
                inFlightAuthors.remove(key, mine)
                mine.complete(StoriesOutcome.Cancelled)
                throw e
            } catch (e: Exception) {
                inFlightAuthors.remove(key, mine)
                mine.complete(StoriesOutcome.Failed(e))
                throw e
            } finally {
                inFlightAuthors.remove(key, mine)
                if (!mine.isCompleted) mine.complete(StoriesOutcome.Cancelled)
            }
        }
    }

    private suspend fun fetchAuthorsBatched(authors: List<String>): List<HnStory> {
        val chunks = chunkAuthors(authors)
        val gate = Semaphore(ITEMS_AT_ONCE)
        val results = coroutineScope {
            chunks.map { chunk ->
                async {
                    gate.withPermit {
                        val tags = if (chunk.size == 1) {
                            "story,author_${chunk.single()}"
                        } else {
                            chunk.joinToString(prefix = "story,(", separator = ",", postfix = ")") { "author_$it" }
                        }
                        attempt { algolia(SEARCH_BY_DATE, tags, page = 0).items }
                    }
                }
            }.awaitAll()
        }
        if (results.none { it.isSuccess }) {
            results.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { throw it }
        }
        val seen = HashSet<Long>()
        return results.flatMap { it.getOrNull().orEmpty() }
            .filter { seen.add(it.id) }
            .sortedByDescending { it.createdAt ?: Instant.MIN }
    }

    private fun cachedAuthors(key: String): CachedStories? = synchronized(authorCache) { authorCache[key] }

    private fun rememberAuthors(key: String, stories: List<HnStory>) = synchronized(authorCache) {
        authorCache[key] = CachedStories(stories, clock())
        while (authorCache.size > MAX_AUTHOR_CACHE) authorCache.remove(authorCache.keys.first())
    }

    /**
     * Story [id] with its comment tree. An object without an item's `id`, as Algolia's
     * `{"status": 404, "error": "Not Found"}`, is no story with no comments.
     */
    suspend fun thread(id: Long): HnThread {
        val address = url(ALGOLIA).addPathSegments("api/v1/items").addPathSegment("$id").build()
        val body = read(address)
        return parsing { HnParser.thread(answer(body, address) { it.raw is JsonObject && it["id"].long != null }) }
    }

    /** The account [id]. Firebase answers an unknown one with `null`: that is a 404 here. */
    suspend fun user(id: String): HnUser {
        val address = url(FIREBASE).addPathSegments("v0/user").addPathSegment("${id.trim()}.json").build()
        val body = read(address)
        return parsing { HnParser.user(answer(body, address, ::objectOrNull), id) }
            ?: throw NetworkRequestException(NETWORK, 404, "No Hacker News user $id")
    }

    /**
     * Best has no search: Firebase's ranked ids, then each story of the page,
     * [ITEMS_AT_ONCE] at a time, all within one [BEST_MILLIS] budget. A story
     * that fails or runs out of time is left out; the page fails only when
     * none of its stories could be read.
     */
    private suspend fun best(page: Int): Page<HnStory> = withContext(XRequestBudget(BEST_MILLIS)) {
        val ids = bestIds(page)
        val start = page * PAGE_SIZE
        if (start >= ids.size) return@withContext Page(emptyList(), next = null)
        val gate = Semaphore(ITEMS_AT_ONCE)
        val reads = coroutineScope {
            ids.drop(start).take(PAGE_SIZE).map { id -> async { gate.withPermit { attempt { withRequestBudget(ITEM_MILLIS, "Hacker News item $id") { firebaseStory(id) } } } } }.awaitAll()
        }
        val stories = reads.mapNotNull { it.getOrNull() }
        if (stories.isEmpty()) {
            reads.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { throw it }
        }
        Page(stories, next = if (start + PAGE_SIZE < ids.size) "${page + 1}" else null)
    }

    private suspend fun bestIds(page: Int): List<Long> {
        if (page > 0) {
            bestSnapshot?.takeIf { clock() - it.fetchedAt < BEST_IDS_TTL_MILLIS }?.let { return it.ids }
        }
        val address = url(FIREBASE).addPathSegments("v0/beststories.json").build()
        val ids = HnParser.ids(answer(read(address), address) { it.raw is JsonArray })
        bestSnapshot = BestSnapshot(ids, clock())
        return ids
    }

    private suspend fun firebaseStory(id: Long): HnStory? {
        while (true) {
            cachedItem(id)?.takeIf { clock() - it.fetchedAt < ITEM_TTL_MILLIS }?.let { return it.story }
            val existing = inFlightItems[id]
            if (existing != null) {
                when (val outcome = existing.await()) {
                    is ItemOutcome.Loaded -> return outcome.story
                    is ItemOutcome.Failed -> throw outcome.error
                    ItemOutcome.Cancelled -> {
                        coroutineContext.ensureActive()
                        continue
                    }
                }
            }
            val mine = CompletableDeferred<ItemOutcome>()
            if (inFlightItems.putIfAbsent(id, mine) != null) continue
            return try {
                val address = url(FIREBASE).addPathSegments("v0/item").addPathSegment("$id.json").build()
                val body = read(address)
                val story = parsing { HnParser.firebaseStory(answer(body, address, ::objectOrNull), id) }
                rememberItem(id, story)
                inFlightItems.remove(id, mine)
                mine.complete(ItemOutcome.Loaded(story))
                story
            } catch (e: CancellationException) {
                inFlightItems.remove(id, mine)
                mine.complete(ItemOutcome.Cancelled)
                throw e
            } catch (e: Exception) {
                inFlightItems.remove(id, mine)
                mine.complete(ItemOutcome.Failed(e))
                throw e
            } finally {
                inFlightItems.remove(id, mine)
                if (!mine.isCompleted) mine.complete(ItemOutcome.Cancelled)
            }
        }
    }

    private fun cachedItem(id: Long): CachedItem? = synchronized(itemCache) { itemCache[id] }

    private fun rememberItem(id: Long, story: HnStory?) = synchronized(itemCache) {
        itemCache[id] = CachedItem(story, clock())
        while (itemCache.size > MAX_ITEM_CACHE) itemCache.remove(itemCache.keys.first())
    }

    private suspend fun algolia(path: String, tags: String, page: Int, query: String? = null): Page<HnStory> {
        val address = url(ALGOLIA).addPathSegments(path)
            .addQueryParameter("tags", tags)
            .addQueryParameter("page", "$page")
            .addQueryParameter("hitsPerPage", "$PAGE_SIZE")
            .apply { query?.trim()?.takeIf { it.isNotEmpty() }?.let { addQueryParameter("query", it) } }
            .build()
        val body = read(address)
        return parsing { HnParser.searchPage(answer(body, address) { it["hits"].raw is JsonArray }, page) }
    }

    /**
     * [body] as JSON when it has the [shape] [url] answers with; else an
     * answer that could not be used (a 200 of [NETWORK]): a maintenance page,
     * a portal's sign-in, a reshaped API, which would otherwise read as a
     * list with nothing new in it.
     */
    private fun answer(body: String, url: HttpUrl, shape: (J) -> Boolean): J =
        J.parse(body).takeIf(shape) ?: throw NetworkRequestException(NETWORK, 200, "Hacker News answered ${url.encodedPath} with something it cannot read")

    /** Firebase's item or user, or its `null` for one it does not have. */
    private fun objectOrNull(json: J): Boolean = json.raw is JsonObject || json.raw is JsonNull

    /** The body of [url]: anything but 200 is a [NetworkRequestException], as XTA treats it. */
    private suspend fun read(url: HttpUrl): String {
        val host = url.host
        val parkedUntil = hostLimitedUntil[host]
        if (parkedUntil != null && parkedUntil > clock()) {
            throw NetworkRequestException(
                NETWORK,
                429,
                "Hacker News ($host) rate limited",
                retryAt = Instant.ofEpochMilli(parkedUntil),
            )
        }
        val response = http.get(url, HEADERS, followRedirects = true)
        if (response.code == 429) {
            val now = clock()
            val asked = retryAfterMillis(response.header("retry-after"), now)
            val waitMillis = asked?.coerceIn(MIN_RETRY_MILLIS, MAX_RETRY_MILLIS) ?: DEFAULT_RETRY_MILLIS
            val until = hostLimitedUntil.merge(host, now + waitMillis, ::maxOf)!!
            throw NetworkRequestException(
                NETWORK,
                429,
                "Hacker News answered 429",
                retryAt = Instant.ofEpochMilli(until),
            )
        }
        if (response.code != 200) throw NetworkRequestException(NETWORK, response.code, "Hacker News answered ${response.code}")
        return response.body
    }

    private fun retryAfterMillis(value: String?, now: Long): Long? {
        val raw = value?.trim()?.ifEmpty { null } ?: return null
        val millis = raw.toLongOrNull()?.times(1000L)
            ?: runCatching { ZonedDateTime.parse(raw, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli() - now }.getOrNull()
        return millis?.takeIf { it >= 0 }
    }

    private fun url(host: String) = HttpUrl.Builder().scheme("https").host(host)

    private fun pageOf(cursor: String?): Int = cursor?.toIntOrNull()?.coerceAtLeast(0) ?: 0

    /** Threads can hold thousands of comments: they are read away from the caller's thread, which may be the UI's. */
    private suspend fun <T> parsing(block: () -> T): T = withContext(Dispatchers.Default) { block() }

    companion object {
        /** How the network names itself in a [NetworkRequestException]. */
        const val NETWORK = "hackernews"
        const val ALGOLIA = "hn.algolia.com"
        const val FIREBASE = "hacker-news.firebaseio.com"
        const val PAGE_SIZE = 50

        /** How many Firebase items, or followed author batches, are asked at once. */
        const val ITEMS_AT_ONCE = 6

        /** How many followed authors fit in one Algolia OR-tag request. */
        const val AUTHOR_BATCH_SIZE = 20

        /** Maximum length of an Algolia `tags=` query value to stay safely within URL limits. */
        const val MAX_TAGS_LENGTH = 1_000

        /** How long a batched author-submissions result is reused unless forced. */
        const val AUTHORS_TTL_MILLIS = 5 * 60_000L

        private const val MAX_AUTHOR_CACHE = 32

        /** How long a Best page may take in all, and one of its stories. */
        const val BEST_MILLIS = 20_000L
        const val ITEM_MILLIS = 8_000L

        /** How long a page-0 `beststories.json` snapshot is reused for subsequent pages. */
        const val BEST_IDS_TTL_MILLIS = 2 * 60_000L

        /** How long a Firebase item is cached in memory across Best revisits and overlapping pages. */
        const val ITEM_TTL_MILLIS = 10 * 60_000L

        /** Maximum number of Firebase items kept in the in-memory LRU cache. */
        const val MAX_ITEM_CACHE = 512

        /** Bounds and fallback for per-host 429 parking. */
        const val MIN_RETRY_MILLIS = 10_000L
        const val DEFAULT_RETRY_MILLIS = 60_000L
        const val MAX_RETRY_MILLIS = 30 * 60_000L
        const val USER_AGENT = "XTA Hacker News plugin"

        private const val SEARCH = "api/v1/search"
        private const val SEARCH_BY_DATE = "api/v1/search_by_date"
        private val HEADERS = mapOf("User-Agent" to USER_AGENT, "Accept" to "application/json")

        /** Splits [authors] into chunks bounded by both [maxPerChunk] and [maxTagsLength]. */
        internal fun chunkAuthors(
            authors: List<String>,
            maxPerChunk: Int = AUTHOR_BATCH_SIZE,
            maxTagsLength: Int = MAX_TAGS_LENGTH,
        ): List<List<String>> {
            val chunks = ArrayList<List<String>>()
            var current = ArrayList<String>()
            var length = "story,()".length
            for (author in authors) {
                val added = "author_".length + author.length + if (current.isEmpty()) 0 else 1
                if (current.isNotEmpty() && (current.size >= maxPerChunk || length + added > maxTagsLength)) {
                    chunks += current
                    current = ArrayList()
                    length = "story,()".length
                }
                current += author
                length += "author_".length + author.length + if (current.size == 1) 0 else 1
            }
            if (current.isNotEmpty()) chunks += current
            return chunks
        }
    }
}

/** [block]'s value or its failure; a cancellation is not a failure and goes on up. */
internal suspend fun <T> attempt(block: suspend () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}
