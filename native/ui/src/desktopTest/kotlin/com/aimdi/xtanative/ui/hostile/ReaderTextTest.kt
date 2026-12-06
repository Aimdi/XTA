package com.aimdi.xtanative.ui.hostile

import com.aimdi.xtanative.core.feed.MuteList
import com.aimdi.xtanative.core.feed.MutedKeywords
import com.aimdi.xtanative.core.net.NoProxyRules
import com.aimdi.xtanative.core.session.DeckAsks
import com.aimdi.xtanative.core.session.ListImport
import com.aimdi.xtanative.core.x.search.XAdvancedSearch
import com.aimdi.xtanative.core.x.search.XSearchView
import com.aimdi.xtanative.services.links.LinkOpening
import com.aimdi.xtanative.store.antenna.Antenna
import com.aimdi.xtanative.store.antenna.AntennaQuery
import com.aimdi.xtanative.store.downloads.MAX_DOWNLOAD_STEM_BYTES
import com.aimdi.xtanative.store.downloads.fillNameTemplate
import com.aimdi.xtanative.store.downloads.safeDownloadFolder
import com.aimdi.xtanative.store.downloads.safeDownloadName
import com.aimdi.xtanative.store.downloads.safeFileStem
import com.aimdi.xtanative.store.settings.DesignPrefs
import com.aimdi.xtanative.ui.common.FindBlock
import com.aimdi.xtanative.ui.common.Graphemes
import com.aimdi.xtanative.ui.common.PageFind
import com.aimdi.xtanative.ui.downloads.PluginDownloads
import com.aimdi.xtanative.ui.links.BrowserHandoff
import com.aimdi.xtanative.ui.links.LinkSteps
import com.aimdi.xtanative.ui.media.MediaFiles
import com.aimdi.xtanative.ui.saved.PostExport
import com.aimdi.xtanative.ui.search.LibraryDocument
import com.aimdi.xtanative.ui.search.LibraryKind
import com.aimdi.xtanative.ui.search.LibrarySearch
import com.aimdi.xtanative.ui.search.LibraryTarget
import com.aimdi.xtanative.ui.settings.ProxyForm
import java.io.File
import java.net.URLEncoder
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What the reader types or pastes where the app reads a pattern, a number,
 * a link or a name, taken by every reader of it: muted words, antennas, the
 * advanced search and its operators, deck columns, list links, the proxy and
 * its bypass list, colours, find on the page, the library search, links, and
 * the names files are saved under. Each case has [Survival]'s time to
 * return and may not throw; a name may never leave its folder nor keep half
 * a character, and a link leaves as one web address or not at all.
 */
class ReaderTextTest {
    /** [HostileText.all], and what a field that reads a pattern, a number, a link or a name is typed. */
    private val typed: List<Pair<String, String>> = HostileText.all + listOf(
        "an unclosed group" to "(",
        "an unclosed class" to "[a-",
        "a lone backslash" to "\\",
        "a quoted pattern" to "\\Q(a+)+\\E",
        "a pattern that backtracks without end" to "(a+)+$",
        "nested stars" to "((a*)*)*b",
        "a pattern's prey" to "a".repeat(5_000) + "!",
        "an account group's prey" to "(from:" + "a".repeat(5_000) + " OR to:" + "a".repeat(60) + ")",
        "account groups run together" to "(from:a OR from:b".repeat(5_000),
        "operators run together" to "min_faves:1 since:2024-01-01 ".repeat(10_000),
        "a number past Int" to "99999999999999999999",
        "a negative number" to "-5",
        "zero" to "0",
        "Arabic-Indic digits" to "٣٤٥",
        "full-width digits" to "１２３",
        "Devanagari digits" to "४२",
        "a sign and a digit" to "+٣",
        "dates of no calendar" to "since:2024-13-45 until:0000-00-00",
        "a far date" to "since:99999-01-01",
        "a path up" to "../../../../etc/passwd",
        "a path from the root" to "/etc/passwd",
        "Windows' separators" to "..\\..\\Windows\\win.ini",
        "a dot" to ".",
        "two dots" to "..",
        "a reserved name" to "CON",
        "a reserved name with an extension" to "nul.txt",
        "separators alone" to "/\\/\\",
        "no colour" to "#zzzzzz",
        "a colour too long" to "#" + "f".repeat(100_000),
        "a port past every port" to "proxy.lan:99999999999",
        "a block of no mask" to "10.0.0.0/999",
        "a block of a huge mask" to "::1/" + "9".repeat(50),
        "an address Java would look up" to ".cafe:1",
        "a link of another scheme" to "javascript:alert(1)",
        "a list link of another scheme" to "file:///i/lists/42",
        "a template's tokens" to "{title}{user_id}{".repeat(10_000),
    )

    private val now = Instant.parse("2026-01-01T00:00:00Z")
    private val post = "A post about cats, (a+)+$ and the category. " + "a".repeat(5_000) + "!"

    @Test
    fun mutedWordsAndAntennasTakeAnyTypedTextAsWritten() {
        val survival = Survival("muted words and antennas")
        typed.forEach { (label, text) ->
            survival.case(label) {
                MutedKeywords.matches(post, text)
                MutedKeywords.matches(text, "cat")
                MutedKeywords.matches(text, "a")
                MutedKeywords.parseTyped(text).forEach { MutedKeywords.matches(post, it) }
                val muted = MuteList().withTyped(text)
                muted.reason("x", "maya", "1", post, now)
                muted.reason("x", "maya", "1", text, now)
                MuteList.parse(muted.encode())
                val terms = Antenna.terms(text)
                AntennaQuery.search(Antenna("a", text, terms, terms, createdAt = 0))
            }
        }
        survival.check()
        assertTrue(MutedKeywords.matches("x (a+)+$ y", "(a+)+$"), "a pattern is muted as the text it is")
        assertFalse(MutedKeywords.matches("aaaa", "(a+)+$"))
        assertFalse(MutedKeywords.matches("a [a- b", "[a-c]"))
        assertTrue(MutedKeywords.matches("a [a- b", "[a-"))
    }

    @Test
    fun theAdvancedSearchAndTheDeckTakeAnyTypedText() {
        val survival = Survival("the advanced search and the deck")
        typed.forEach { (label, text) ->
            survival.case(label) {
                XAdvancedSearch.fromQuery(text).query
                val everyField = XAdvancedSearch.Filter.entries.fold(XAdvancedSearch()) { search, filter -> search.withText(filter, text) }
                XAdvancedSearch.fromQuery(everyField.query).query
                XSearchView.typed(text).committed(text).drafted(text)
                DeckAsks.search(text)
                DeckAsks.profile(text)
                ListImport.listId(text)
            }
        }
        survival.check()
    }

    @Test
    fun aMinimumIsAWholeNumberAboveNoughtInWesternDigitsOrNone() {
        fun likes(typed: String) = XAdvancedSearch().withText(XAdvancedSearch.Filter.MIN_LIKES, typed).query
        assertEquals("min_faves:345", likes("٣٤٥"))
        assertEquals("min_faves:123", likes("１２３"))
        assertEquals("min_faves:7", likes(" 7 "))
        listOf("99999999999999999999", "-5", "0", "", "1e3", "0x10", "7.5", "+").forEach { assertEquals("", likes(it), it) }
        assertEquals(345, ProxyForm(host = "proxy.lan", port = "٣٤٥").portNumber)
        listOf("0", "65536", "99999999999", "-1", "80a", "").forEach { assertNull(ProxyForm(host = "proxy.lan", port = it).portNumber, it) }
    }

    @Test
    fun theProxyItsBypassListAndColoursTakeAnyTypedText() {
        val survival = Survival("the proxy, its bypass list and colours")
        typed.forEach { (label, text) ->
            survival.case(label) {
                ProxyForm(host = text, port = text, bypass = text).let { it.isComplete && it.portNumber != null }
                NoProxyRules.parse(text).let { rules -> rules.matches("example.com") || rules.matches(text) }
                DesignPrefs.parseHexColor(text)
                DesignPrefs.normalizeHexColor(text)
            }
        }
        survival.check()
    }

    @Test
    fun findOnThePageAndTheLibraryTakeAnyTypedText() {
        val page = listOf(FindBlock(1, post), FindBlock(2, "Ünïcödé ş ı İ ß 😀 👨‍👩‍👧‍👦 שלום"))
        val survival = Survival("find on the page and the library")
        typed.forEach { (label, text) ->
            survival.case(label) {
                PageFind.matches(text, page)
                listOf("a", "e", " ", ".", "😀", "\ud83d", "İ").forEach { PageFind.ranges(it, text) }
                val documents = listOf(
                    LibraryDocument("1", text, text, LibraryKind.SAVED, LibraryTarget.Search(text)),
                    LibraryDocument("2", "cats", post, LibraryKind.NOTE, LibraryTarget.Search("cats")),
                )
                LibrarySearch.results(documents, text, null)
                LibrarySearch.results(documents, "cat", LibraryKind.SAVED)
            }
        }
        survival.check()
    }

    @Test
    fun aLinkTypedOrPastedLeavesAsOneWebAddressOrNotAtAll() {
        val survival = Survival("links")
        typed.forEach { (label, text) ->
            survival.case(label) {
                LinkOpening.readInApp(text)
                LinkSteps.claimedByApp(text)
                LinkSteps.hostOf(text)
                listOf(text, "https://example.com/$text", "https://example.com/?q=$text#$text").forEach { link ->
                    val address = BrowserHandoff.webAddress(link)
                    check(address == null || LinkSteps.isWebLink(link)) { "only a web link leaves for a browser: ${Survival.short(link)}" }
                    check(address == null || address.all { it in '!'..'~' }) { "one line of ASCII: ${Survival.short(address.orEmpty())}" }
                }
            }
        }
        survival.check()
    }

    @Test
    fun aNameTypedOrSentStaysInItsFolderWholeAndFitsLinux() {
        val folder = File("/home/reader/Downloads/XTA")
        fun stays(name: String, bytes: Int = 255) {
            check(name.isNotEmpty() && name != "." && name != ".." && name.none { it == '/' || it == '\\' || it == '\u0000' }) { "no name: ${Survival.short(name)}" }
            check(wellFormed(name)) { "half a character: ${Survival.short(name)}" }
            check(name.none { it in '‪'..'‮' || it in '⁦'..'⁩' }) { "a mark that turns its end: ${Survival.short(name)}" }
            check(name.toByteArray(Charsets.UTF_8).size <= bytes) { "${name.toByteArray(Charsets.UTF_8).size} bytes: ${Survival.short(name)}" }
            check(File(folder, name).parentFile == folder) { "outside its folder: ${Survival.short(name)}" }
        }
        val survival = Survival("names")
        typed.forEach { (label, text) ->
            survival.case(label) {
                stays(safeDownloadName(text), 240)
                stays(safeDownloadName("https://example.com/media/$text?name=orig"), 240)
                safeFileStem(text).takeIf { it.isNotEmpty() }?.let { stays(it, MAX_DOWNLOAD_STEM_BYTES) }
                safeFileStem(fillNameTemplate(text, mapOf("{title}" to "Sommerfest 😀", "{user_id}" to "42"))).takeIf { it.isNotEmpty() }?.let { stays(it, MAX_DOWNLOAD_STEM_BYTES) }
                safeFileStem(fillNameTemplate("{title}_p{part}", mapOf("{title}" to text, "{part}" to "0"))).takeIf { it.isNotEmpty() }?.let { stays(it, MAX_DOWNLOAD_STEM_BYTES) }
                safeDownloadFolder(text)?.split('/')?.also { check(it.size <= 4) }?.forEach { stays(it, 240) }
                PostExport.fileName(text, "md").also { check(it.length <= 83) }.let { stays(it) }
                stays(safeDownloadName(PluginDownloads.fileName("booru", "https://example.com/" + URLEncoder.encode(text, Charsets.UTF_8))), 240)
                stays(safeDownloadName(MediaFiles.fileName(text, "https://pbs.twimg.com/media/a.jpg")), 240)
                Graphemes.prefix(text, 80).also { check(it.length <= 80 && text.startsWith(it) && !splitsAPair(text, it.length)) { "a cut in half: ${it.length}" } }
            }
        }
        survival.check()
    }

    /** Whether cutting [text] at [at] parts the two halves of one character. */
    private fun splitsAPair(text: String, at: Int): Boolean = at in 1 until text.length && text[at - 1].isHighSurrogate() && text[at].isLowSurrogate()

    /** Whether every half of a character in [text] has its other half. */
    private fun wellFormed(text: String): Boolean = text.indices.all { i ->
        when {
            text[i].isHighSurrogate() -> i + 1 < text.length && text[i + 1].isLowSurrogate()
            text[i].isLowSurrogate() -> i > 0 && text[i - 1].isHighSurrogate()
            else -> true
        }
    }
}
