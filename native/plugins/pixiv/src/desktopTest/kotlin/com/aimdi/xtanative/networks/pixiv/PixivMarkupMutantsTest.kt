package com.aimdi.xtanative.networks.pixiv

import com.aimdi.xtanative.core.mutants.MarkupMutants
import com.aimdi.xtanative.networks.mutants.assertReads
import kotlin.test.Test
import kotlin.test.assertTrue
import org.jsoup.parser.Parser

/**
 * The HTML Pixiv's readers take (SauceNAO's results page, a Pixivision
 * article, a novel's webview page, a work's caption) as a server might
 * send it broken ([MarkupMutants]): an element removed, renamed, doubled
 * or nested thousands deep, an attribute missing or holding what a reader
 * trips on, the page cut short. Each reads what is left, never a crash, a
 * stack overflow or a read without end.
 */
class PixivMarkupMutantsTest {
    @Test
    fun sauceNaosResultsPageReshapedNeverCrashes() {
        MarkupMutants.assertReads(Fixtures.text("saucenao.html"), Parser::htmlParser) { PixivSauceNao.parse(it) }
    }

    @Test
    fun pixivisionArticlesReshapedNeverCrash() {
        listOf("pixivision/article_en.html", "pixivision/article_zh.html").forEach { name ->
            MarkupMutants.assertReads(Fixtures.text(name), Parser::htmlParser) { html ->
                Pixivision.parse(html).let { article -> Pixivision.covers(article) }
            }
        }
    }

    @Test
    fun aNovelsWebviewPageReshapedNeverCrashes() {
        MarkupMutants.assertReads(Fixtures.text("novel_webview.html"), Parser::htmlParser) { PixivNovelContent.fromHtml(it) }
    }

    @Test
    fun captionsReshapedNeverCrash() {
        assertTrue(Fixtures.captions.isNotEmpty(), "the fixtures hold HTML captions")
        Fixtures.captions.forEach { html -> MarkupMutants.assertReads(html, Parser::htmlParser) { PixivText.plain(it) } }
    }
}
