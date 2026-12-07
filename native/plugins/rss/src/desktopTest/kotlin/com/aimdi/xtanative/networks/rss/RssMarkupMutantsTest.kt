package com.aimdi.xtanative.networks.rss

import com.aimdi.xtanative.core.mutants.MarkupMutants
import com.aimdi.xtanative.core.x.http.XHttp
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.NetworkRequestException
import kotlin.test.Test
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl
import org.jsoup.parser.Parser

/**
 * What the feed reader reads as XML or HTML (a feed, a site's page naming
 * its feeds, an OPML file another reader exported, and the one this one
 * writes) as it might come broken ([MarkupMutants]): an element removed,
 * renamed, doubled or nested thousands deep, an attribute missing or
 * holding what a reader trips on, the file cut short. The client and the
 * OPML import read what is left, or fail as a [NetworkRequestException] or
 * an [RssException], never a crash or a read without end.
 */
class RssMarkupMutantsTest {
    private fun fixture(name: String) = javaClass.getResource("/rss/$name")!!.readText()

    private val typed: (Throwable) -> Boolean = { it is NetworkRequestException || it is RssException }

    /** A web that answers [page] at [at] and the recorded Atom feed at every other address. */
    private class Web(private val at: String, private val page: String, private val feed: String) : XHttp {
        override suspend fun get(url: HttpUrl, headers: Map<String, String>, followRedirects: Boolean): XResponse =
            XResponse(200, if (url.toString() == at) page else feed)
    }

    @Test
    fun feedsReadByTheClientReshapedNeverCrash() {
        listOf("slow_boring.xml", "rdf.xml", "atom_rich.xml").forEach { name ->
            MarkupMutants.assertReads(fixture(name), Parser::xmlParser, typed) { body ->
                runBlocking { RssClient(Web("https://news.example/feed", body, body)).channel("https://news.example/feed") }
            }
        }
    }

    @Test
    fun aSitesPageNamingItsFeedsReshapedNeverCrashes() {
        MarkupMutants.assertReads(fixture("site.html"), Parser::htmlParser, typed) { page ->
            runBlocking { RssClient(Web("https://blog.example.org/", page, fixture("atom_rich.xml"))).lookup("blog.example.org") }
        }
    }

    @Test
    fun opmlFilesReshapedNeverCrash() {
        val written = RssOpml.export(listOf(RssFeed(id = "https://blog.example/feed", feedUrl = "https://blog.example/feed", name = "Tom & \"Jerry\"", siteUrl = "https://blog.example/")), "RSS")
        listOf(fixture("opml.xml"), written).forEach { opml ->
            MarkupMutants.assertReads(opml, Parser::xmlParser, typed) { RssOpml.feedUrls(it) }
        }
    }
}
