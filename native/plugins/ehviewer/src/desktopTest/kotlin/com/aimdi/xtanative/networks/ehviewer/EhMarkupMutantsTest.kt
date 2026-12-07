package com.aimdi.xtanative.networks.ehviewer

import com.aimdi.xtanative.core.mutants.MarkupMutants
import com.aimdi.xtanative.networks.NetworkRequestException
import kotlin.test.Test
import org.jsoup.parser.Parser

/**
 * The site's pages (lists, a gallery and its sheets of previews, comments,
 * image pages, the ban and the content warning) as it might send them
 * broken ([MarkupMutants]): an element removed, renamed, doubled or nested
 * deep, an attribute missing or holding what a reader trips on, the page
 * cut short. Every reader of a page reads what is left, or fails as an
 * [EhException], never a crash or a read without end.
 */
class EhMarkupMutantsTest {
    private val typed: (Throwable) -> Boolean = { it is EhException || it is NetworkRequestException }

    /** Every reader the client hands a page to, as each page may be answered at any address. */
    private fun readEveryWay(html: String) {
        EhParser.galleryList(html)
        EhParser.galleryDetail(html, gid = 9, token = "tok")
        EhParser.detailTags(html)
        EhParser.previewSheet(html)
        EhParser.comments(html)
        EhParser.imagePage(html, page = 1)
        EhParser.reloadKey(html)
        EhParser.isBanned(html)
        EhParser.banRemainingMillis(html)
        EhParser.isContentWarning(html)
    }

    private fun reads(vararg names: String) = names.forEach { name ->
        MarkupMutants.assertReads(fixture(name), Parser::htmlParser, typed) { readEveryWay(it) }
    }

    @Test
    fun listsReshapedNeverCrash() = reads("list_compact.html", "list_rows.html", "toplist.html")

    @Test
    fun galleryPagesReshapedNeverCrash() = reads("detail.html", "detail_previews.html", "comments.html")

    @Test
    fun imagePagesReshapedNeverCrash() = reads("image_page.html", "image_page_fullimg.html", "image_page_fullimg_path.html")

    @Test
    fun theBanAndTheWarningReshapedNeverCrash() = reads("banned.html", "content_warning.html")
}
