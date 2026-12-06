package com.aimdi.xtanative.networks.threads

import com.aimdi.xtanative.core.mutants.MarkupMutants
import com.aimdi.xtanative.networks.NetworkRequestException
import kotlin.test.Test
import org.jsoup.parser.Parser

/**
 * Threads' public pages (a profile, its owner's own, a post, its replies,
 * a search, a page that pages on) as the site might send them broken
 * ([MarkupMutants]): an element removed, renamed, doubled or nested
 * thousands deep, an attribute missing or holding what a reader trips on,
 * a script cut short, the page cut short. Every reader of a page reads
 * what is left, or fails as a [ThreadsException] or a
 * [NetworkRequestException], never a crash or a read without end.
 * ([ThreadsMutantsTest] reshapes the JSON the pages carry.)
 */
class ThreadsMarkupMutantsTest {
    private val typed: (Throwable) -> Boolean = { it is ThreadsException || it is NetworkRequestException }

    /** Every reader the client hands a page to, as any page may answer any of its addresses. */
    private fun readEveryWay(html: String) {
        ThreadsPages.lsd(html)
        ThreadsPages.userId(html, "zuck")
        ThreadsPages.guestProfile(html, "zuck")?.let { ThreadsProfileOwner.enrich(it, html, "zuck") }
        ThreadsProfileOwner.owner(html, "zuck")
        val chains = ThreadsPages.chains(html)
        ThreadsPages.profileThreads(chains, "zuck")
        ThreadsPages.reposts(chains, "zuck")
        ThreadsPages.media(chains, "zuck")
        ThreadsPages.replies(chains, "zuck")
        ThreadsPages.searchResults(chains, "zuck", tag = false)
        ThreadsPages.recommended(html)
        ThreadsPostPage.read(html)
        ThreadsSearchReading.read(html, "zuck", tag = false)
        ThreadsNextPages.preloads(html)
        ThreadsNextPages.first(html) { true }
    }

    @Test
    fun publicPagesReshapedNeverCrash() {
        listOf(
            "profile_page.html",
            "profile_owner_page.html",
            "paging_profile_page.html",
            "post_page.html",
            "post_page_queries.html",
            "replies_page.html",
            "search_page.html",
        ).forEach { name -> MarkupMutants.assertReads(fixture(name), Parser::htmlParser, typed) { readEveryWay(it) } }
    }
}
