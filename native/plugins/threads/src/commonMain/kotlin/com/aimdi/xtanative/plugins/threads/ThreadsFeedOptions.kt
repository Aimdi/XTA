package com.aimdi.xtanative.plugins.threads

import com.aimdi.xtanative.core.feed.MutedKeywords
import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.networks.threads.ThreadsPost
import com.aimdi.xtanative.networks.threads.ThreadsTextFragment
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Which posts of the merged feed the tab shows. */
internal enum class ThreadsFeedContent { ALL, MEDIA, LINKS }

/** How the merged Home feed orders the posts it keeps. */
internal enum class ThreadsFeedSort { RECENT, MOST_LIKED, MOST_DISCUSSED }

/**
 * What the reader chose to see in the tab (threads_feed_options.dart),
 * applied to what is loaded: nothing here changes what Meta is asked. Kept
 * in XTA's `plugin.threads.feed_options` as XTA writes it, with the words
 * muted on this device beside XTA's keys when there are some. The muted
 * words hide a post in Home and in For you alike, matched as the groups'
 * muted words are (a single word whole, a phrase anywhere). So do the
 * accounts muted here ([mutedAccounts], their posts and what they repost)
 * and the posts the reader hid one by one ([hiddenPosts]), which a
 * conversation's replies and the app's timelines leave out too. All of it
 * stays on this device: nothing is muted, hidden or reported on Threads.
 */
internal data class ThreadsFeedOptions(
    val content: ThreadsFeedContent = ThreadsFeedContent.ALL,
    val hideReplies: Boolean = false,
    val hideReposts: Boolean = false,
    val mutedWords: List<String> = emptyList(),
    /** Optional epoch-millisecond expiry per lower-cased muted word; absent means muted until removed. */
    val mutedWordExpiries: Map<String, Long> = emptyMap(),
    /** Maximum posts kept per account in the merged feed; 0 leaves every post shown. */
    val maxPostsPerAccount: Int = 0,
    /** Ordering applied to the merged Home feed. */
    val sort: ThreadsFeedSort = ThreadsFeedSort.RECENT,
    /** The handles muted on this device, lower case, in the order they were muted. */
    val mutedAccounts: List<String> = emptyList(),
    /** The ids of the posts hidden one by one, the newest last; at most [HIDDEN_LIMIT]. */
    val hiddenPosts: List<String> = emptyList(),
) {
    private val hiddenIds: Set<String> by lazy { hiddenPosts.toHashSet() }

    /** The muted words still active at [now] (permanent ones and those whose expiry has not passed). */
    fun activeMutedWords(now: Long = System.currentTimeMillis()): List<String> =
        if (mutedWordExpiries.isEmpty()) mutedWords else mutedWords.filter { word ->
            val until = mutedWordExpiries[word.lowercase()]
            until == null || until > now
        }

    /** When [word] stops being muted, in epoch milliseconds, or null when permanent. */
    fun expiryOf(word: String): Long? = mutedWordExpiries[word.lowercase()]

    /** How many choices differ from showing everything, for the filter's badge. */
    val activeCount: Int get() = listOf(
        content != ThreadsFeedContent.ALL,
        hideReplies,
        hideReposts,
        maxPostsPerAccount > 0,
        sort != ThreadsFeedSort.RECENT,
        activeMutedWords().isNotEmpty(),
        mutedAccounts.isNotEmpty(),
    ).count { it }

    val filtered: Boolean get() = activeCount > 0

    /** Whether something but the muted words and accounts is chosen, which Reset filters puts back. */
    val resettable: Boolean get() = copy(mutedWords = emptyList(), mutedWordExpiries = emptyMap(), mutedAccounts = emptyList()).filtered

    /** These choices shown everything again, the muted words and accounts and the hidden posts kept: they are lists the reader made, not switches. */
    fun reset(): ThreadsFeedOptions = ThreadsFeedOptions(
        mutedWords = mutedWords,
        mutedWordExpiries = mutedWordExpiries,
        mutedAccounts = mutedAccounts,
        hiddenPosts = hiddenPosts,
    )

    /** [posts] as these choices show them at [now]. */
    fun shown(posts: List<ThreadsPost>, now: Long = System.currentTimeMillis()): List<ThreadsPost> {
        val activeWords = activeMutedWords(now)
        val unfiltered = content == ThreadsFeedContent.ALL && !hideReplies && !hideReposts && activeWords.isEmpty() && !hidesSome
        val kept = if (unfiltered) posts else posts.filter { post ->
            !(hideReplies && post.isReply) && !(hideReposts && post.isRepost) && matches(post) && !muted(post, activeWords) && !hides(post)
        }
        val ordered = when (sort) {
            ThreadsFeedSort.RECENT -> kept
            ThreadsFeedSort.MOST_LIKED -> kept.sortedByDescending { it.likeCount ?: -1L }
            ThreadsFeedSort.MOST_DISCUSSED -> kept.sortedByDescending { (it.replyCount ?: 0L) + (it.quoteCount ?: 0L) + (it.repostCount ?: 0L) }
        }
        return capPerAccount(ordered)
    }

    /** [posts] without those an active muted word, a muted account or the reader hides, as For you shows them. */
    fun unmuted(posts: List<ThreadsPost>, now: Long = System.currentTimeMillis()): List<ThreadsPost> {
        val activeWords = activeMutedWords(now)
        return if (activeWords.isEmpty() && !hidesSome) posts else posts.filterNot { muted(it, activeWords) || hides(it) }
    }

    /** Whether an account is muted or a post hidden here. */
    val hidesSome: Boolean get() = mutedAccounts.isNotEmpty() || hiddenPosts.isNotEmpty()

    /** Whether [handle] is muted on this device. */
    fun mutes(handle: String?): Boolean = mutedAccounts.isNotEmpty() && normalised(handle) in mutedAccounts

    /**
     * Whether the reader hid [post] itself, or muted who wrote it or who
     * reposted it. A post that only quotes a muted account stays: its author
     * is someone the reader still reads.
     */
    fun hides(post: ThreadsPost): Boolean =
        hidesSome && (post.id in hiddenIds || mutes(post.handle) || (post.isRepost && mutes(post.repostedByHandle)))

    /** [posts] without the hidden ones and the muted accounts', the muted words left alone: what the app's timelines and a list beside a post take. */
    fun unhidden(posts: List<ThreadsPost>): List<ThreadsPost> = if (!hidesSome) posts else posts.filterNot(::hides)

    /**
     * A conversation's reply [threads] as a reader who muted or hid some
     * reads them: a thread that starts with one is left out, and one that
     * holds one further down ends above it, since what follows answers it.
     */
    fun replies(threads: List<List<ThreadsPost>>): List<List<ThreadsPost>> =
        if (!hidesSome) threads else threads.mapNotNull { chain -> chain.takeWhile { !hides(it) }.ifEmpty { null } }

    /** [handle] muted here too; one already muted, or none, changes nothing. */
    fun mutingAccount(handle: String): ThreadsFeedOptions {
        val account = normalised(handle)
        return if (account.isEmpty() || account in mutedAccounts) this else copy(mutedAccounts = mutedAccounts + account)
    }

    fun unmutingAccount(handle: String): ThreadsFeedOptions = copy(mutedAccounts = mutedAccounts - normalised(handle))

    /** The post [id] hidden here too, the oldest hidden ones forgotten past [HIDDEN_LIMIT]: by then they are far down every feed. */
    fun hiding(id: String): ThreadsFeedOptions =
        if (id.isBlank() || id in hiddenIds) this else copy(hiddenPosts = (hiddenPosts + id).takeLast(HIDDEN_LIMIT))

    /** Every post hidden one by one shown again. */
    fun showingHidden(): ThreadsFeedOptions = copy(hiddenPosts = emptyList())

    /** [typed] muted too, split at commas and line breaks; a word already muted, in any case, is not added twice. */
    fun muting(typed: String, expiresAt: Long? = null, now: Long = System.currentTimeMillis()): ThreadsFeedOptions {
        val pruned = pruningExpired(now)
        val known = pruned.mutedWords.map { it.lowercase() }.toMutableSet()
        val added = MutedKeywords.parseTyped(typed).filter { known.add(it.lowercase()) }
        val expiries = if (expiresAt == null || added.isEmpty()) {
            pruned.mutedWordExpiries
        } else {
            pruned.mutedWordExpiries + added.associate { it.lowercase() to expiresAt }
        }
        return pruned.copy(mutedWords = pruned.mutedWords + added, mutedWordExpiries = expiries)
    }

    fun unmuting(word: String): ThreadsFeedOptions = copy(
        mutedWords = mutedWords - word,
        mutedWordExpiries = mutedWordExpiries - word.lowercase(),
    )

    /** Drops muted words whose expiry has passed at [now]. */
    fun pruningExpired(now: Long = System.currentTimeMillis()): ThreadsFeedOptions {
        if (mutedWordExpiries.isEmpty()) return this
        val active = activeMutedWords(now)
        val activeLower = active.map { it.lowercase() }.toHashSet()
        return copy(mutedWords = active, mutedWordExpiries = mutedWordExpiries.filterKeys { it in activeLower })
    }

    fun encode(): String = JsonObject(
        mapOf("content" to JsonPrimitive(content.name.lowercase()), "hideReplies" to JsonPrimitive(hideReplies), "hideReposts" to JsonPrimitive(hideReposts)) +
            (if (maxPostsPerAccount > 0) mapOf("maxPostsPerAccount" to JsonPrimitive(maxPostsPerAccount)) else emptyMap()) +
            (if (sort != ThreadsFeedSort.RECENT) mapOf("sort" to JsonPrimitive(sort.name.lowercase())) else emptyMap()) +
            (if (mutedWords.isEmpty()) emptyMap() else mapOf("mutedWords" to JsonArray(mutedWords.map(::JsonPrimitive)))) +
            (if (mutedWordExpiries.isEmpty()) emptyMap() else mapOf("mutedWordExpiries" to JsonObject(mutedWordExpiries.mapValues { JsonPrimitive(it.value) }))) +
            (if (mutedAccounts.isEmpty()) emptyMap() else mapOf("mutedAccounts" to JsonArray(mutedAccounts.map(::JsonPrimitive)))) +
            (if (hiddenPosts.isEmpty()) emptyMap() else mapOf("hiddenPosts" to JsonArray(hiddenPosts.map(::JsonPrimitive)))),
    ).toString()

    private fun capPerAccount(posts: List<ThreadsPost>): List<ThreadsPost> {
        if (maxPostsPerAccount <= 0 || posts.size <= maxPostsPerAccount) return posts
        val seen = HashMap<String, Int>()
        return posts.filter { post ->
            val key = normalised(if (post.isRepost && !post.repostedByHandle.isNullOrBlank()) post.repostedByHandle else post.handle)
            if (key.isEmpty()) {
                true
            } else {
                val count = seen[key] ?: 0
                if (count >= maxPostsPerAccount) {
                    false
                } else {
                    seen[key] = count + 1
                    true
                }
            }
        }
    }

    private fun matches(post: ThreadsPost): Boolean = when (content) {
        ThreadsFeedContent.ALL -> true
        ThreadsFeedContent.MEDIA -> post.hasMedia || post.quoted?.hasMedia == true
        ThreadsFeedContent.LINKS -> hasLink(post)
    }

    private fun muted(post: ThreadsPost, activeWords: List<String>): Boolean {
        if (activeWords.isEmpty()) return false
        val text = readable(post)
        return activeWords.any { MutedKeywords.matches(text, it) }
    }

    companion object {
        /** How many hidden posts are remembered. */
        const val HIDDEN_LIMIT = 500

        /** Upper bound accepted when decoding [maxPostsPerAccount]. */
        const val MAX_CAP = 20

        /** A handle as the muted accounts keep it: without its @, trimmed, lower case. */
        fun normalised(handle: String?): String = handle.orEmpty().trim().removePrefix("@").lowercase()

        private val address = Regex("https?://", RegexOption.IGNORE_CASE)

        /** The choices XTA wrote; anything unreadable is the default, everything shown. */
        fun decode(text: String): ThreadsFeedOptions {
            val root = J.parse(text)
            if (root.raw !is JsonObject) return ThreadsFeedOptions()
            val words = root["mutedWords"].list.mapNotNull { it.string?.trim()?.ifEmpty { null } }.distinct()
            val lowerWords = words.map { it.lowercase() }.toHashSet()
            val expiries = (root["mutedWordExpiries"].raw as? JsonObject)?.entries?.mapNotNull { (key, raw) ->
                val clean = key.trim().lowercase()
                val until = J(raw).long
                if (clean in lowerWords && until != null && until > 0L) clean to until else null
            }?.toMap().orEmpty()
            return ThreadsFeedOptions(
                content = ThreadsFeedContent.entries.firstOrNull { it.name.lowercase() == root["content"].string } ?: ThreadsFeedContent.ALL,
                hideReplies = root["hideReplies"].boolean == true,
                hideReposts = root["hideReposts"].boolean == true,
                mutedWords = words,
                mutedWordExpiries = expiries,
                maxPostsPerAccount = root["maxPostsPerAccount"].long?.toInt()?.coerceIn(0, MAX_CAP) ?: 0,
                sort = ThreadsFeedSort.entries.firstOrNull { it.name.lowercase() == root["sort"].string } ?: ThreadsFeedSort.RECENT,
                mutedAccounts = root["mutedAccounts"].list.mapNotNull { normalised(it.string).ifEmpty { null } }.distinct(),
                hiddenPosts = root["hiddenPosts"].list.mapNotNull { it.string?.trim()?.ifEmpty { null } }.distinct().takeLast(HIDDEN_LIMIT),
            )
        }

        /** Whether [post] points off Threads: a preview card, a link Meta resolved in the caption, or a bare address. */
        fun hasLink(post: ThreadsPost): Boolean =
            post.linkCard != null || post.fragments.any { it.kind == ThreadsTextFragment.Kind.LINK } || address.containsMatchIn(post.text)

        /** What a muted word is looked for in: the words on screen, attached text, the quote's and the link card's included, and the topic. */
        private fun readable(post: ThreadsPost): String = listOfNotNull(
            post.text,
            post.facts.attachment?.title,
            post.facts.attachment?.text,
            post.topicTag,
            post.linkCard?.title,
            post.linkCard?.description,
            post.quoted?.text,
        ).joinToString("\n")
    }
}
