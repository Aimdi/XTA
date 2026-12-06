package com.aimdi.xtanative.networks.booru

import com.aimdi.xtanative.core.mutants.MarkupMutants
import com.aimdi.xtanative.networks.mutants.assertReads
import kotlin.test.Test
import org.jsoup.parser.Parser

/**
 * The XML Gelbooru 0.2 forks answer tag lookups with, as such a server
 * might send it broken ([MarkupMutants]): a tag removed, renamed, doubled
 * or nested deep, an attribute missing or holding what a reader trips on,
 * the answer cut short. The suggestions and each tag's kind and count read
 * as what is left, for every engine, never a crash or a read without end.
 */
class BooruMarkupMutantsTest {
    @Test
    fun xmlTagAnswersReshapedNeverCrash() {
        MarkupMutants.assertReads(Fixtures.text("safebooru_tags.xml"), Parser::xmlParser) { xml ->
            BooruEngine.entries.forEach { engine ->
                BooruParser.tagSuggestions(BooruTagReply.Xml(xml), engine)
                BooruDetailParser.tagInfo(BooruTagReply.Xml(xml), engine)
            }
        }
    }
}
