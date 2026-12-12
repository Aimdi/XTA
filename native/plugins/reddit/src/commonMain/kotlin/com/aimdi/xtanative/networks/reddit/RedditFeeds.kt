package com.aimdi.xtanative.networks.reddit

import com.aimdi.xtanative.networks.NetworkFailure
import com.aimdi.xtanative.networks.NetworkRequestException
import com.aimdi.xtanative.networks.Page
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** One cached listing: a community read in one order and window. The page size is not part of it: every surface asks for the same page. */
data class RedditListingKey(val subreddit: String, val sort: RedditSort, val timeFilter: RedditTimeFilter?)

/**
 * The one place a listing is fetched (XTA's `RedditListingCache`), so the
 * surfaces showing Reddit posts read the same fetch instead of each paying
 * for their own. It holds the fetches rather than their results, so surfaces
 * that ask at the same moment join one request. A failure is remembered
 * briefly too: a private or throttled community fails the same way for all.
 */
class RedditListingCache(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val ttlMillis: Long = TTL_MILLIS,
    private val failureTtlMillis: Long = FAILURE_TTL_MILLIS,
    private val maxEntries: Int = MAX_ENTRIES,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /**
     * One fetch and when it settled. It settles inside the fetch itself, so
     * whoever sees the fetch done sees when it settled too: a completion
     * handler runs after an `await` can already have returned.
     */
    private inner class Entry(val fetch: Deferred<Page<RedditPost>>) {
        @Volatile var settledAt: Long? = null

        /** Kept only briefly: a failure, or an empty first page, which is what a passing refusal can look like. */
        @Volatile var failed = false

        /** Settled with a listing: what a forced read that fails can still answer with. */
        val answered: Boolean get() = settledAt != null && !failed

        fun settle(failed: Boolean) {
            this.failed = failed
            settledAt = clock()
        }
    }

    /** Least recently used first. */
    private val entries = LinkedHashMap<RedditListingKey, Entry>(16, 0.75f, true)

    val size: Int get() = synchronized(entries) { entries.size }

    /**
     * [key]'s listing, from a recent read when there is one. [forceRefresh],
     * a pull to refresh, goes past it: else the answer would forever be the
     * one already on screen. A forced read that fails answers with the
     * listing still held, which stays the cached one: Reddit throttles the
     * burst a pull is, and the posts of a minute ago say more than an error.
     */
    suspend fun listing(key: RedditListingKey, forceRefresh: Boolean = false, fetch: suspend () -> Page<RedditPost>): Page<RedditPost> {
        var held: Entry? = null
        val entry = synchronized(entries) {
            prune()
            val known = entries[key]
            if (forceRefresh) held = known?.takeIf { it.answered }
            known?.takeUnless { forceRefresh } ?: start(key, fetch)
        }
        val kept = held ?: return entry.fetch.await()
        return try {
            entry.fetch.await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            synchronized(entries) { if (entries[key] === entry) entries[key] = kept }
            kept.fetch.await()
        }
    }

    /**
     * Fetches any of [keys] not already cached or in flight through [fetchBatch]
     * while caching and coalescing each key individually. On [forceRefresh], any
     * key whose refresh fails falls back to its previously held listing.
     */
    internal suspend fun listings(
        keys: List<RedditListingKey>,
        forceRefresh: Boolean = false,
        fetchBatch: suspend (List<RedditListingKey>) -> Map<RedditListingKey, Result<Page<RedditPost>>>,
    ): Map<RedditListingKey, Result<Page<RedditPost>>> {
        if (keys.isEmpty()) return emptyMap()
        val ready = LinkedHashMap<RedditListingKey, Entry>(keys.size)
        val claimed = ArrayList<Triple<RedditListingKey, Entry, CompletableDeferred<Page<RedditPost>>>>()
        val held = HashMap<RedditListingKey, Entry>()
        synchronized(entries) {
            prune()
            for (key in keys) {
                val known = entries[key]
                if (!forceRefresh && known != null) {
                    ready[key] = known
                } else {
                    if (forceRefresh) known?.takeIf { it.answered }?.let { held[key] = it }
                    val deferred = CompletableDeferred<Page<RedditPost>>()
                    val entry = Entry(deferred)
                    putEntry(key, entry)
                    ready[key] = entry
                    claimed += Triple(key, entry, deferred)
                }
            }
        }
        if (claimed.isNotEmpty()) {
            scope.launch {
                try {
                    val fetched = fetchBatch(claimed.map { it.first })
                    for ((key, entry, deferred) in claimed) {
                        val result = fetched[key] ?: Result.failure(unreadable("No listing for r/${key.subreddit}"))
                        completeClaimed(key, entry, deferred, held[key], result)
                    }
                } catch (e: Throwable) {
                    for ((key, entry, deferred) in claimed) {
                        completeClaimed(key, entry, deferred, held[key], Result.failure(e))
                    }
                }
            }
        }
        return coroutineScope {
            keys.map { key ->
                async {
                    key to try {
                        Result.success(ready.getValue(key).fetch.await())
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Result.failure(e)
                    }
                }
            }.awaitAll().toMap()
        }
    }

    private suspend fun completeClaimed(
        key: RedditListingKey,
        entry: Entry,
        deferred: CompletableDeferred<Page<RedditPost>>,
        kept: Entry?,
        result: Result<Page<RedditPost>>,
    ) {
        val page = result.getOrNull()
        if (page != null) {
            entry.settle(failed = page.items.isEmpty())
            deferred.complete(page)
            return
        }
        val failure = result.exceptionOrNull()!!
        if (failure !is CancellationException && kept != null) {
            synchronized(entries) { if (entries[key] === entry) entries[key] = kept }
            try {
                val keptPage = kept.fetch.await()
                entry.settle(failed = keptPage.items.isEmpty())
                deferred.complete(keptPage)
                return
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Fall through to report the refresh failure if the kept entry cannot be read.
            }
        }
        entry.settle(failed = true)
        deferred.completeExceptionally(failure)
    }

    /**
     * Forgets the failures remembered for [keys], so the next read asks
     * again: when a whole read failed, the reader's retry must not be handed
     * the same failure back.
     */
    fun forgetFailures(keys: Collection<RedditListingKey>) = synchronized(entries) {
        keys.forEach { key -> if (entries[key]?.failed == true) entries.remove(key) }
    }

    private fun start(key: RedditListingKey, fetch: suspend () -> Page<RedditPost>): Entry {
        val deferred = CompletableDeferred<Page<RedditPost>>()
        val entry = Entry(deferred)
        putEntry(key, entry)
        scope.launch {
            try {
                val page = fetch()
                entry.settle(failed = page.items.isEmpty())
                deferred.complete(page)
            } catch (e: Throwable) {
                entry.settle(failed = true)
                deferred.completeExceptionally(e)
            }
        }
        return entry
    }

    private fun putEntry(key: RedditListingKey, entry: Entry) {
        entries[key] = entry
        while (entries.size > maxEntries) entries.remove(entries.keys.first())
    }

    /** A fetch in flight is never stale: joining it is the point. */
    private fun prune() {
        val now = clock()
        entries.values.removeAll { entry ->
            val settledAt = entry.settledAt
            settledAt != null && now - settledAt >= if (entry.failed) failureTtlMillis else ttlMillis
        }
    }

    /** Everything cached answered another question: the reader signed in or out, or chose another route. */
    fun clear() = synchronized(entries) { entries.clear() }

    companion object {
        /** Short: the point is that moving between surfaces does not fetch a community thrice, not a frozen feed. */
        const val TTL_MILLIS = 3 * 60 * 1000L

        /** How long a community that just failed is left alone. */
        const val FAILURE_TTL_MILLIS = 30 * 1000L

        const val MAX_ENTRIES = 128
    }
}

/**
 * Followed communities as one feed (XTA's `RedditPostSource`): the first
 * page of each through the shared [cache], pinned posts dropped, newest
 * first. Reddit pages each listing on its own, so there is no cursor across
 * them; one page each, interleaved by date, is what makes one feed possible.
 */
class RedditFollowingFeed(
    private val client: RedditClient,
    private val cache: RedditListingCache = RedditListingCache(),
    private val feedBudgetMillis: Long = FEED_BUDGET_MILLIS,
) {
    @Volatile private var lastSession: RedditSession? = null

    /**
     * At most [limit] posts of each of [subreddits], newest first. One
     * unreachable community does not empty the feed of the others: it adds
     * nothing. An empty answer is a real one: a community that is gone takes
     * its posts with it. When none answers the failure is not kept, so a
     * retry reads again.
     */
    suspend fun posts(
        subreddits: Collection<String>,
        sort: RedditSort = RedditSort.HOT,
        timeFilter: RedditTimeFilter = RedditTimeFilter.DAY,
        hideNsfw: Boolean = false,
        limit: Int = RedditClient.PAGE_SIZE,
        forceRefresh: Boolean = false,
        session: RedditSession = RedditSession.ANONYMOUS,
    ): List<RedditPost> = read(subreddits, sort, timeFilter, hideNsfw, limit, forceRefresh, session).posts

    /** [posts], with why the communities that could not be read were not, so a feed missing some can say so. */
    suspend fun read(
        subreddits: Collection<String>,
        sort: RedditSort = RedditSort.HOT,
        timeFilter: RedditTimeFilter = RedditTimeFilter.DAY,
        hideNsfw: Boolean = false,
        limit: Int = RedditClient.PAGE_SIZE,
        forceRefresh: Boolean = false,
        session: RedditSession = RedditSession.ANONYMOUS,
    ): RedditFeedRead {
        val names = subreddits.distinct()
        if (names.isEmpty()) return RedditFeedRead(emptyList())
        forgetOnSessionChange(session)
        val window = timeFilter.takeIf { sort.usesTimeFilter }
        val keys = names.map { RedditListingKey(it, sort, window) }
        val fetched = cache.listings(keys, forceRefresh) { uncached ->
            fetchUncached(uncached, sort, timeFilter, session)
        }
        val pages = keys.map { key ->
            val raw = fetched.getValue(key)
            raw.map { page -> filterRedditPosts(page.items.filterNot { it.stickied }, hideNsfw).take(limit) }
        }
        // None of them could be read (offline, refused): that is a failed read to say so, not a feed with nothing new.
        if (pages.all { it.isFailure }) {
            cache.forgetFailures(keys)
            throw mostTelling(pages.mapNotNull { it.exceptionOrNull() })
        }
        val failures = names.zip(pages).mapNotNull { (name, page) -> page.exceptionOrNull()?.let { name to it } }.toMap()
        return RedditFeedRead(newestFirst(pages.flatMap { it.getOrDefault(emptyList()) }), failures)
    }

    private suspend fun fetchUncached(
        keys: List<RedditListingKey>,
        sort: RedditSort,
        timeFilter: RedditTimeFilter,
        session: RedditSession,
    ): Map<RedditListingKey, Result<Page<RedditPost>>> {
        val run: suspend () -> Map<RedditListingKey, Result<Page<RedditPost>>> = {
            val chunks = chunkSubreddits(keys)
            val results = coroutineScope {
                chunks.map { chunk -> async { fetchChunk(chunk, sort, timeFilter, session) } }.awaitAll()
            }
            buildMap { results.forEach(::putAll) }
        }
        // Keep multi-subreddit reads well within Home's 30 s plugin timeout so one stalled community never fails the whole timeline.
        return if (keys.size > 1) withinBudget(feedBudgetMillis, run) else run()
    }

    private suspend fun fetchChunk(
        chunk: List<RedditListingKey>,
        sort: RedditSort,
        timeFilter: RedditTimeFilter,
        session: RedditSession,
    ): Map<RedditListingKey, Result<Page<RedditPost>>> {
        if (chunk.size < 2 || !client.canMultiList(session)) {
            return fetchIndividually(chunk, sort, timeFilter, session)
        }
        return try {
            val page = client.multiListing(chunk.map { it.subreddit }, sort, timeFilter, session = session)
            val bySub = page.items.groupBy { it.subreddit.lowercase() }
            chunk.associateWith { key ->
                val canonical = (normaliseSubreddit(key.subreddit) ?: key.subreddit).lowercase()
                Result.success(Page(bySub[canonical].orEmpty(), null))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: NetworkRequestException) {
            // Do not fan an OAuth 429 (or a 429 with no WWW route left) out into N individual requests;
            // fall back when a batch itself is rejected or when anonymous WWW has not yet been tried.
            if (e.code == 429 && (!session.anonymous || !client.hasFreshWww())) {
                chunk.associateWith { Result.failure(e) }
            } else {
                fetchIndividually(chunk, sort, timeFilter, session)
            }
        } catch (e: Exception) {
            if (session.anonymous && client.hasFreshWww()) {
                fetchIndividually(chunk, sort, timeFilter, session)
            } else {
                chunk.associateWith { Result.failure(e) }
            }
        }
    }

    private suspend fun fetchIndividually(
        chunk: List<RedditListingKey>,
        sort: RedditSort,
        timeFilter: RedditTimeFilter,
        session: RedditSession,
    ): Map<RedditListingKey, Result<Page<RedditPost>>> = coroutineScope {
        chunk.map { key ->
            async {
                key to try {
                    Result.success(client.listing(key.subreddit, sort, timeFilter, session = session))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
        }.awaitAll().toMap()
    }

    /** The failure to report for all of [failures]: one that says when to come back, else the first. */
    private fun mostTelling(failures: List<Throwable>): Throwable =
        failures.firstOrNull { (it as? NetworkFailure)?.retryAt != null } ?: failures.first()

    /** Signing in or out and choosing the account-free route change which Reddit answers, so what was cached is not the answer. */
    private fun forgetOnSessionChange(session: RedditSession) {
        if (lastSession != session) cache.clear()
        lastSession = session
    }

    companion object {
        /** Max time a multi-subreddit read may spend in all, safely under Home's 30 s plugin feed timeout. */
        const val FEED_BUDGET_MILLIS = 22_000L

        /** Max communities combined into one `r/sub1+sub2+...` listing call. */
        const val MAX_MULTI_BATCH = 20

        /** Max length of the joined `sub1+sub2+...` path segment, keeping URLs well within host limits. */
        const val MAX_MULTI_LENGTH = 200

        /** Splits [keys] into multi-subreddit chunks obeying [MAX_MULTI_BATCH] and [MAX_MULTI_LENGTH]; invalid names stay solo. */
        internal fun chunkSubreddits(keys: List<RedditListingKey>): List<List<RedditListingKey>> {
            val chunks = ArrayList<List<RedditListingKey>>()
            val current = ArrayList<RedditListingKey>()
            var currentLength = 0
            fun flush() {
                if (current.isNotEmpty()) {
                    chunks += current.toList()
                    current.clear()
                    currentLength = 0
                }
            }
            for (key in keys) {
                val normalised = normaliseSubreddit(key.subreddit)
                if (normalised == null) {
                    flush()
                    chunks += listOf(key)
                    continue
                }
                val added = if (current.isEmpty()) normalised.length else normalised.length + 1
                if (current.size >= MAX_MULTI_BATCH || (current.isNotEmpty() && currentLength + added > MAX_MULTI_LENGTH)) {
                    flush()
                }
                currentLength += if (current.isEmpty()) normalised.length else normalised.length + 1
                current += key
            }
            flush()
            return chunks
        }
    }
}

/** The merged feed and the communities that could not be read into it, by name. */
data class RedditFeedRead(val posts: List<RedditPost>, val failures: Map<String, Throwable> = emptyMap()) {
    /** What to say about the communities missing: the first one's failure, or null when none is. */
    val failure: Throwable? get() = failures.values.firstOrNull()
}

/**
 * Newest first. A pair of which either has no date has no chronological
 * answer, so it falls back to score rather than inventing one. That order is
 * not total when dated and undated posts meet, which the JVM's sort may
 * throw on, so a merge sort that never throws keeps it.
 */
internal fun newestFirst(posts: List<RedditPost>): List<RedditPost> {
    if (posts.size < 2) return posts
    val half = posts.size / 2
    val left = newestFirst(posts.subList(0, half))
    val right = newestFirst(posts.subList(half, posts.size))
    val merged = ArrayList<RedditPost>(posts.size)
    var l = 0
    var r = 0
    while (l < left.size && r < right.size) merged += if (newer(right[r], left[l])) right[r++] else left[l++]
    return merged + left.drop(l) + right.drop(r)
}

/** Whether [a] goes strictly before [b]. */
private fun newer(a: RedditPost, b: RedditPost): Boolean {
    val first = a.createdAt
    val second = b.createdAt
    return if (first == null || second == null) a.score > b.score else first.isAfter(second)
}

/**
 * The pictures of gallery posts a listing carried without them (XTA's
 * `RedditGalleryLoader`), from the post's own JSON: one request per post,
 * remembered for the session, shared by two cards asking at once, and
 * bounded so it does not grow for the app's life. An empty answer is also
 * what a refusal looks like, so it is asked once more, a while later, before
 * it is taken as final: not again each time the card is drawn.
 */
class RedditGalleryLoader(
    private val fetch: suspend (String) -> List<String>,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    constructor(client: RedditClient, session: suspend () -> RedditSession = { RedditSession.ANONYMOUS }) :
        this({ permalink -> client.galleryImages(permalink, session()) })

    private val lock = Any()

    /** Answers by permalink, oldest first. */
    private val known = LinkedHashMap<String, List<String>>()
    private val emptyAnswers = LinkedHashMap<String, Int>()

    /** When each empty answer came. */
    private val emptyAt = HashMap<String, Long>()
    private val inFlight = HashMap<String, Deferred<List<String>>>()

    val size: Int get() = synchronized(lock) { known.size }

    /** What is already known about [permalink]'s gallery, without asking. */
    fun known(permalink: String): List<String>? = synchronized(lock) { known[permalink] }

    /** [permalink]'s pictures: remembered, from a fetch already in flight, or freshly asked for. */
    suspend fun images(permalink: String): List<String> {
        val fetching = synchronized(lock) {
            val answer = known[permalink]
            if (answer != null && (answer.isNotEmpty() || settledEmpty(permalink))) return answer
            inFlight[permalink] ?: start(permalink)
        }
        return fetching.await()
    }

    private fun start(permalink: String): Deferred<List<String>> {
        val job = scope.async(start = CoroutineStart.LAZY) {
            try {
                remember(permalink, fetch(permalink))
            } finally {
                // Settled or failed, the fetch leaves the map before anyone can see it done:
                // a failed one pinned there would refuse this post for good.
                val self = coroutineContext[Job]
                synchronized(lock) { if (inFlight[permalink] === self) inFlight.remove(permalink) }
            }
        }
        inFlight[permalink] = job
        job.start()
        return job
    }

    /** An empty answer stands: it was asked again already, or it is too recent to ask again. */
    private fun settledEmpty(permalink: String): Boolean =
        (emptyAnswers[permalink] ?: 0) >= EMPTY_RETRIES || clock() - (emptyAt[permalink] ?: 0L) < EMPTY_RETRY_AFTER_MILLIS

    private fun remember(permalink: String, images: List<String>): List<String> = synchronized(lock) {
        if (images.isEmpty()) {
            emptyAnswers[permalink] = (emptyAnswers.remove(permalink) ?: 0) + 1
            emptyAt[permalink] = clock()
            trim(emptyAnswers)
            emptyAt.keys.retainAll(emptyAnswers.keys)
        } else {
            emptyAnswers.remove(permalink)
            emptyAt.remove(permalink)
        }
        known.remove(permalink)
        known[permalink] = images
        trim(known)
        images
    }

    private fun trim(map: LinkedHashMap<String, *>) {
        while (map.size > CACHE_CAP) map.remove(map.keys.first())
    }

    companion object {
        /** A session's worth of scrolling, not the app's lifetime. */
        const val CACHE_CAP = 200

        /** How many empty answers make one final: one more ask, after [EMPTY_RETRY_AFTER_MILLIS], is enough for a refusal to pass. */
        const val EMPTY_RETRIES = 2

        /** How long an empty answer stands before it is asked again: not on every draw of the card. */
        const val EMPTY_RETRY_AFTER_MILLIS = 2 * 60 * 1000L
    }
}
