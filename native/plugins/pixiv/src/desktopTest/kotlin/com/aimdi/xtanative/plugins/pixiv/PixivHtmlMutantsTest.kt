package com.aimdi.xtanative.plugins.pixiv

import com.aimdi.xtanative.core.mutants.MarkupMutants
import com.aimdi.xtanative.networks.mutants.assertReads
import com.aimdi.xtanative.networks.pixiv.Fixtures
import kotlin.test.Test
import kotlin.test.assertTrue
import org.jsoup.parser.Parser

/**
 * A caption as a work's or a novel's page lays it out ([PixivHtml]: line
 * breaks, bold and links kept), from the recorded captions as Pixiv might
 * send them broken ([MarkupMutants]): a tag removed, renamed, doubled or
 * nested thousands deep, a link without its address or with one that
 * runs. The parts read as what is left, never a crash or a stack overflow.
 */
class PixivHtmlMutantsTest {
    @Test
    fun captionsLaidOutReshapedNeverCrash() {
        assertTrue(Fixtures.captions.isNotEmpty(), "the fixtures hold HTML captions")
        Fixtures.captions.forEach { html -> MarkupMutants.assertReads(html, Parser::htmlParser) { PixivHtml.parts(it) } }
    }
}
