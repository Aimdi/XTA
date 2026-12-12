package com.aimdi.xtanative.core.feed

/**
 * The searches the Following feed and the groups send, as XTA's
 * lib/group/feed_search_query.dart builds them: the members of one chunk in one
 * bracket, so the reply and repost filters after it cover every member and not
 * only the last.
 */
object FeedQueries {
    /** The longest query X reads for one search. */
    const val LIMIT = 512

    private const val SEPARATOR = " OR "

    fun term(screenName: String) = "from:$screenName"

    /**
     * In brackets a saved search keeps its operators (`list:`, `from:`) and
     * means what it means on the search screen. In quotes X looked for the
     * operators as words, and a group showed nothing of that search.
     */
    fun savedSearchTerm(query: String) = "($query)"

    /** Reply and repost filters (2-arg overload kept for published plugin ABI compatibility). */
    fun filters(includeReplies: Boolean, includeReposts: Boolean): List<String> =
        filters(includeReplies, includeReposts, mediaOnly = false)

    fun filters(includeReplies: Boolean, includeReposts: Boolean, mediaOnly: Boolean): List<String> = listOfNotNull(
        "filter:media".takeIf { mediaOnly },
        "-filter:replies".takeIf { !includeReplies },
        if (includeReposts) "include:nativeretweets" else "-filter:retweets",
    )

    /** One chunk's query. With [within] the chunk narrows that search: `$NVDA (from:a OR from:b) …`. */
    fun query(terms: List<String>, includeReplies: Boolean, includeReposts: Boolean, within: String? = null): String =
        query(terms, includeReplies, includeReposts, within, mediaOnly = false)

    /** One chunk's query, optionally restricted to media posts (`filter:media`). */
    fun query(terms: List<String>, includeReplies: Boolean, includeReposts: Boolean, within: String? = null, mediaOnly: Boolean): String =
        (listOfNotNull(within, terms.takeIf { it.isNotEmpty() }?.joinToString(SEPARATOR, "(", ")")) + filters(includeReplies, includeReposts, mediaOnly))
            .joinToString(" ")

    /**
     * Splits [members], in feed order, into the fewest chunks whose queries fit
     * [LIMIT]. Walking in order means a newly followed account, which comes
     * last, never moves anyone into another chunk; one too long to share a
     * query gets a chunk of its own. [within] is the search the chunks narrow.
     */
    fun <T> pack(
        members: List<T>,
        termOf: (T) -> String,
        includeReplies: Boolean,
        includeReposts: Boolean,
        within: String? = null,
    ): List<List<T>> = pack(members, termOf, includeReplies, includeReposts, within, mediaOnly = false)

    /** Splits [members] into chunks sized for [LIMIT], optionally reserving room for `filter:media`. */
    fun <T> pack(
        members: List<T>,
        termOf: (T) -> String,
        includeReplies: Boolean,
        includeReposts: Boolean,
        within: String? = null,
        mediaOnly: Boolean,
    ): List<List<T>> {
        // The brackets and the space before the filters, and the search narrowed.
        val overhead = filters(includeReplies, includeReposts, mediaOnly).joinToString(" ").length + 3 + (within?.let { it.length + 1 } ?: 0)
        val chunks = ArrayList<MutableList<T>>()
        var termsLength = 0
        for (member in members) {
            val length = termOf(member).length
            if (chunks.isNotEmpty() && overhead + termsLength + SEPARATOR.length + length <= LIMIT) {
                chunks.last().add(member)
                termsLength += SEPARATOR.length + length
            } else {
                chunks.add(mutableListOf(member))
                termsLength = length
            }
        }
        return chunks
    }
}
