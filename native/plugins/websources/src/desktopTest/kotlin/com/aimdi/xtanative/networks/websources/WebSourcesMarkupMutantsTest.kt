package com.aimdi.xtanative.networks.websources

import com.aimdi.xtanative.core.mutants.MarkupMutants
import com.aimdi.xtanative.networks.NetworkRequestException
import com.aimdi.xtanative.networks.mutants.assertReads
import com.aimdi.xtanative.networks.websources.WebSourceFixtures.source
import com.aimdi.xtanative.networks.websources.WebSourceFixtures.text
import kotlin.test.Test
import org.jsoup.parser.Parser

/**
 * The pages an HTML web source reads (Tildes', with the recorded source
 * file and the one XTA publishes), as a site might send them broken
 * ([MarkupMutants]): an element removed, renamed, doubled or nested
 * thousands deep, an attribute missing or holding what a reader trips on,
 * the page cut short. The source's rules read what is left, its items and
 * an article's markup, or fail as a [NetworkRequestException], never a
 * crash or a read without end. (An RSS source's feed is :networks' feed
 * reader's, which its own `FeedMutationTest` reshapes.)
 */
class WebSourcesMarkupMutantsTest {
    /** [body], a page of [definition]'s first list, read as that list reads it, and an article in it read as an HTML article. */
    private fun readPage(definition: WebSourceDefinition, body: String) {
        val list = definition.feeds.first()
        WebSourcePages.read(definition, list, body, WebSourcePages.listUrl(list, page = 1)!!, page = 1)
        WebSourcePages.articleHtml(WebSourceArticle(url = "{link}", type = WebSourcePageType.HTML, html = ".topic-text-excerpt"), body)
    }

    @Test
    fun anHtmlSourcesPageReshapedNeverCrashes() {
        val published = (WebSources.read(text("published/sources/tildes.json")) as WebSourceFile.Read).source
        listOf(source(WebSourceFixtures.html()), published).forEach { definition ->
            MarkupMutants.assertReads(text("tildes_page.html"), Parser::htmlParser) { readPage(definition, it) }
        }
    }
}
