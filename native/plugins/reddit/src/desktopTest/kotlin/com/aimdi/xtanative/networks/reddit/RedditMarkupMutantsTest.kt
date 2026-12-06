package com.aimdi.xtanative.networks.reddit

import com.aimdi.xtanative.core.mutants.MarkupMutants
import com.aimdi.xtanative.networks.mutants.assertReads
import kotlin.test.Test
import org.jsoup.parser.Parser

/**
 * Reddit's pages, www.reddit.com's (listings, a profile, threads, search,
 * a post's embed card, the browser check) and old.reddit.com's (a listing
 * and the pages that stand in for one, a thread, search), as the site
 * might send them broken ([MarkupMutants]): an element removed, renamed,
 * doubled or nested thousands deep, an attribute missing or holding what
 * a reader trips on, the page cut short. Every reader of a page reads what
 * is left, or fails as a
 * [com.aimdi.xtanative.networks.NetworkRequestException], never a crash or
 * a read without end. A www page is large, so each is held to a sample of
 * its mutants, nearest its root first.
 */
class RedditMarkupMutantsTest {
    private val wwwCap = MarkupMutants.cap(150)

    private fun www(name: String, read: (String) -> Unit) =
        MarkupMutants.assertReads(fixture(name), Parser::htmlParser, cap = wwwCap, read = read)

    private fun old(page: String, read: (String) -> Unit) = MarkupMutants.assertReads(page, Parser::htmlParser, read = read)

    /** A thread on old.reddit.com: its self post, a comment with a reply, a deleted one and a "load more". */
    private val oldThread = """
        <!doctype html><html><body>
          <div id="siteTable"><div class="thing id-t3_p1 link self" data-fullname="t3_p1" data-url="https://i.redd.it/abc.jpg">
            <div class="entry"><p class="title"><a class="title" href="/r/x/comments/p1/t/">A post</a></p></div>
            <div class="expando"><form class="usertext"><div class="usertext-body"><div class="md"><p>The <b>full</b> text</p></div></div></form>
              <div class="media-gallery"><img src="https://preview.redd.it/a.jpg?width=640&amp;s=1"></div></div>
          </div></div>
          <div class="commentarea"><div class="sitetable nestedlisting">
            <div class="thing id-t1_a comment" data-fullname="t1_a" data-author="someone" data-permalink="/r/x/comments/p1/t/a/">
              <div class="entry unvoted"><p class="tagline"><a href="/user/someone" class="author">someone</a>
                <span class="score unvoted">42 points</span><time datetime="2026-07-01T10:00:00+00:00">1 hour ago</time></p>
                <form class="usertext"><div class="usertext-body"><div class="md"><p>Well <a href="https://i.redd.it/x.gif">said</a></p>
                  <ul><li>one</li></ul><pre><code>x()</code></pre></div></div></form></div>
              <div class="child"><div class="sitetable listing">
                <div class="thing id-t1_b comment" data-fullname="t1_b" data-author="other">
                  <div class="entry unvoted"><p class="tagline"><span class="score unvoted">-3 points</span></p>
                    <form class="usertext"><div class="usertext-body"><div class="md"><p>Not so</p></div></div></form></div>
                  <div class="child"></div></div>
              </div></div>
            </div>
            <div class="thing id-t1_c comment deleted" data-fullname="t1_c"><div class="entry"><p class="tagline">[deleted]</p></div></div>
            <div class="thing morechildren"><a onclick="return morechildren(this, 't3_p1', 'top', 'c1,c2', 'False')">load more comments (2 replies)</a></div>
          </div></div>
        </body></html>
    """.trimIndent()

    @Test
    fun wwwListingsAndAProfileReshapedNeverCrash() {
        listOf("listing_pics.html", "listing_aww.html", "listing_flutterdev_top.html", "listing_android.html", "profile_posts.html").forEach { name ->
            www(name) { page ->
                RedditWww.pageKind(page)
                RedditWww.listing(page)
            }
        }
    }

    @Test
    fun wwwThreadsReshapedNeverCrash() {
        listOf("comments.html", "comments_big.html").forEach { name ->
            www(name) { page ->
                RedditWwwComments.thread(page)
                RedditWwwComments.more(page)
            }
        }
    }

    @Test
    fun wwwSearchReshapedNeverCrashes() {
        www("search_posts.html") { RedditWwwSearch.posts(it) }
        www("search_communities.html") { RedditWwwSearch.communities(it) }
        www("search_people.html") { RedditWwwSearch.people(it) }
    }

    @Test
    fun embedCardsReshapedNeverCrash() {
        listOf(
            "embed_self.html", "embed_long.html", "embed_image.html", "embed_gallery.html", "embed_video.html",
            "embed_link.html", "embed_crosspost.html", "embed_gone.html",
        ).forEach { name -> www(name) { RedditWwwEmbed.post(it, "/r/pics/comments/1xawic7/a_post/") } }
    }

    @Test
    fun theBrowserCheckReshapedNeverCrashes() {
        www("browser_check.html") { page ->
            RedditWww.pageKind(page)
            RedditWww.listing(page)
            RedditWwwComments.thread(page)
            RedditWwwSearch.posts(page)
            RedditWwwEmbed.post(page, "/r/pics/comments/1xawic7/a_post/")
        }
    }

    @Test
    fun oldListingsAndThePagesInTheirPlaceReshapedNeverCrash() {
        listOf(LISTING_HTML, EMPTY_LISTING_HTML, OVER18_GATE, PRIVATE_PAGE, BANNED_PAGE, QUARANTINED_PAGE, LOGIN_PAGE).forEach { page ->
            old(page) { body ->
                RedditOldListing.page(body)
                RedditOldListing.subredditIcon(body)
                RedditOldListing.isOver18Gate(body)
                RedditOldListing.sidebar(body)
                RedditOldSearch.posts(body)
                RedditOldSearch.subreddits(body)
                RedditOldSearch.users(body)
            }
        }
    }

    @Test
    fun anOldThreadReshapedNeverCrashes() {
        old(oldThread) { body ->
            RedditOldComments.comments(body, "/r/x/comments/p1/t/")
            RedditOldComments.postMedia(body)
            RedditOldComments.selfText(body)
        }
    }
}
