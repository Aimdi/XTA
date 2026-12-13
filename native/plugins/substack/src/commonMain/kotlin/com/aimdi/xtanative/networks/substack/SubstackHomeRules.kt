package com.aimdi.xtanative.networks.substack

/** What a feed's search field and sort ask of the posts already loaded: nothing is asked of Substack. */
data class SubstackLoadedOptions(val query: String = "", val order: SubstackOrder = SubstackOrder.NEWEST) {
    val searching: Boolean get() = query.isNotBlank()
}

/** The Library's sections. */
enum class SubstackLibrarySection { FOLLOWING, SAVED, LIKED, HIGHLIGHTS }

/** What the home tab's panes show, as XTA's substack_screen.dart decides it. */
object SubstackHomeRules {
    /** Home: the loaded posts of the publications followed now, through [filter], then [options]. */
    fun home(
        posts: List<SubstackPost>,
        publications: List<SubstackPublication>,
        filter: SubstackFeedFilter,
        readIds: Set<String>,
        isSaved: (SubstackPost) -> Boolean,
        options: SubstackLoadedOptions,
        publication: String? = null,
    ): List<SubstackPost> {
        val followed = publications.mapTo(HashSet()) { it.baseUrl }
        val shown = posts.filter { it.publicationBaseUrl in followed && (publication == null || it.publicationBaseUrl == publication) && SubstackFilters.matches(it, filter, readIds, isSaved) }
        return SubstackFilters.loaded(shown, options.query, options.order)
    }

    /** Inbox filters always apply within the unread posts. */
    fun inbox(
        posts: List<SubstackPost>,
        publications: List<SubstackPublication>,
        readIds: Set<String>,
        options: SubstackLoadedOptions,
        publication: String? = null,
        filter: SubstackFeedFilter = SubstackFeedFilter.ALL,
        isSaved: (SubstackPost) -> Boolean = { false },
    ): List<SubstackPost> =
        home(posts.filterNot { SubstackPosts.isRead(readIds, it) }, publications, filter, readIds, isSaved, options, publication)

    /** Whether a feed's posts are narrowed: a content filter (Home only), an order other than newest. */
    fun filtered(options: SubstackLoadedOptions, filter: SubstackFeedFilter?): Boolean =
        options.order != SubstackOrder.NEWEST || (filter != null && filter != SubstackFeedFilter.ALL)

    /** How many of a feed's controls are set: its search, its order, its content filter. */
    fun activeCount(options: SubstackLoadedOptions, filter: SubstackFeedFilter?): Int =
        listOf(options.searching, options.order != SubstackOrder.NEWEST, filter != null && filter != SubstackFeedFilter.ALL).count { it }

    /** The logo of the follow that gave [post]: a post's payload carries none. */
    fun logoOf(publications: List<SubstackPublication>, post: SubstackPost): String? {
        val base = post.publicationBaseUrl.lowercase()
        return publications.firstOrNull { it.baseUrl.lowercase() == base || it.name == post.publicationName }?.logoUrl
    }

    /** The publications with an unread post loaded, by address, for the publication picker's marks. */
    fun withUnread(posts: List<SubstackPost>, readIds: Set<String>): Set<String> = unreadCounts(posts, readIds).keys

    fun unreadCounts(posts: List<SubstackPost>, readIds: Set<String>): Map<String, Int> =
        posts.asSequence().filterNot { SubstackPosts.isRead(readIds, it) }.groupingBy { it.publicationBaseUrl.lowercase() }.eachCount()

    /** [publication], the one Home is narrowed to, while it is still followed; null for all of them. */
    fun narrowedTo(publication: String?, publications: List<SubstackPublication>): String? =
        publication?.takeIf { url -> publications.any { it.baseUrl == url } }

    /** The loaded [posts] of [publication] alone, or all of them for null: what Mark all as read marks. */
    fun within(posts: List<SubstackPost>, publication: String?): List<SubstackPost> =
        if (publication == null) posts else posts.filter { it.publicationBaseUrl == publication }

    fun anyUnread(posts: List<SubstackPost>, readIds: Set<String>): Boolean = posts.any { !SubstackPosts.isRead(readIds, it) }

    /** How many loaded posts of the publications followed are unread: the shell's subtitle. */
    fun unread(posts: List<SubstackPost>, publications: List<SubstackPublication>, readIds: Set<String>): Int {
        val followed = publications.mapTo(HashSet()) { it.baseUrl }
        return posts.count { it.publicationBaseUrl in followed && !SubstackPosts.isRead(readIds, it) }
    }

    /** A library post matching [query] by its title, publication or excerpt. */
    fun matches(query: String, post: SubstackPost): Boolean {
        val q = query.trim().lowercase()
        return q.isEmpty() || post.title.lowercase().contains(q) || post.publicationName.lowercase().contains(q) || post.authorName.orEmpty().lowercase().contains(q) ||
            post.excerpt?.lowercase()?.contains(q) == true
    }

    /** A follow matching [query] by its name or address. */
    fun matches(query: String, publication: SubstackPublication): Boolean {
        val q = query.trim().lowercase()
        return q.isEmpty() || publication.displayName.lowercase().contains(q) || publication.baseUrl.lowercase().contains(q)
    }

    /**
     * The saved or liked [posts] the Library shows for [query]: by title, or by
     * a kept body ([passages], by post key), whose passage shows above the card
     * when the title did not match.
     */
    fun library(posts: List<SubstackPost>, query: String, passages: Map<String, String>): List<Pair<SubstackPost, String?>> =
        posts.filter { matches(query, it) || it.key in passages }.map { post -> post to passages[post.key]?.takeIf { !matches(query, post) } }

    /** A publication's address as its rows show it: the host alone. */
    fun hostOf(publication: SubstackPublication): String = SubstackHosts.hostOf(publication.baseUrl).ifEmpty { publication.baseUrl }

    /** The publication a post came from, with the logo its follow has. */
    fun publicationOf(post: SubstackPost, logoUrl: String? = null): SubstackPublication {
        val publication = post.publication
        return publication.copy(name = publication.displayName, logoUrl = logoUrl ?: publication.logoUrl)
    }
}
