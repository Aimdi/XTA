package com.aimdi.xtanative.core.mutants

import kotlin.random.Random
import kotlin.test.assertNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

/**
 * A feed (or a page, or an article's HTML) as a server might send it broken,
 * for the tests that hold the feed and article readers to "a mangled
 * document yields what could be read, never a throw": every element removed,
 * emptied, renamed or doubled in turn, its text swapped for one a reader
 * trips on (no date, a date out of every range, a number past `Long`,
 * markup, an address that runs), every attribute removed, emptied or
 * swapped likewise, and the document itself cut short, its declaration or
 * a CDATA's end dropped, a bare `&` and an undefined entity let in, or
 * nested thousands deep.
 *
 * [of] keeps every change of a small document; of a large one, the changes
 * nearest the root first up to half of its cap, then a seeded sample of the
 * rest, the same on every run. `XTA_MUTANTS=all` (or a number) in the
 * environment widens the cap for a run by hand. [assertReads] runs a
 * reader over them, each read with a time of its own to finish.
 *
 * Every module's tests compile this one file, as they do [JsonMutants]
 * (core/src/sharedTest).
 */
object MarkupMutants {
    /**
     * A change described by [label] at [path] (child indices of elements from
     * the document; empty for a change to the text as a whole); [text] is the
     * document with it.
     */
    class Mutant(val path: List<Int>, val where: String, val label: String, make: () -> String) {
        val text: String by lazy(make)

        override fun toString() = "$where $label"
    }

    /** How deep a document is nested in lists for the change that nests it: deeper than a recursive reader's stack. */
    private const val NESTING = 5_000

    /** Texts an element is given in place of its own. */
    private val texts = listOf(
        "a space" to " ",
        "no date" to "not a date",
        "a date past every range" to "Mon, 99 Feb 99999 99:99:99 +9999",
        "an ISO date past every range" to "+999999-99-99T99:99:99.9999999999+99:99",
        "a number past Long" to "99999999999999999999",
        "markup" to "<p><b>unclosed <img src=x onerror=alert(1)>",
        "an address that runs" to "javascript:alert(1)",
    )

    /** Values an attribute is given in place of its own. */
    private val values = listOf(
        "emptied" to "",
        "a space" to " ",
        "no address" to "::not a url",
        "an address that runs" to "javascript:alert(1)",
        "-1" to "-1",
        "a number past Long" to "99999999999999999999",
    )

    /** How many mutants of one document a check keeps: [usual], unless `XTA_MUTANTS` says otherwise. */
    fun cap(usual: Int = 1_500): Int = when (val wanted = System.getenv("XTA_MUTANTS")) {
        "all" -> Int.MAX_VALUE
        else -> wanted?.toIntOrNull() ?: usual
    }

    /** At most [cap] of [all]'s mutants of [source], read with [parser]; [seed] picks the sample. */
    fun of(source: String, parser: () -> Parser = Parser::xmlParser, cap: Int = cap(), seed: Long = 1): List<Mutant> {
        val every = all(source, parser).toList()
        if (every.size <= cap) return every
        val byDepth = every.indices.sortedBy { every[it].path.size }
        val nearest = byDepth.take(cap / 2)
        val sampled = byDepth.drop(cap / 2).shuffled(Random(seed)).take(cap - nearest.size)
        return (nearest + sampled).sorted().map(every::get)
    }

    /**
     * [read] run on every mutant of [source], a page or feed as the site
     * sent it, read with [parser] (at most [cap] of them), each as a
     * [Survival] case with [millis] to finish: it may answer anything, or
     * fail as [typed] allows (the reader's deliberate failure, such as a
     * network's `NetworkRequestException`), never otherwise: no crash, no
     * stack overflow, no read still running when its time is up. [source]
     * itself must read without failing, or no mutant would reach the
     * reader. Fails naming each mutant that did not survive, and where;
     * answers how many mutants were read.
     */
    fun assertReads(
        source: String,
        parser: () -> Parser,
        typed: (Throwable) -> Boolean,
        cap: Int = cap(),
        millis: Long = 5_000,
        read: (String) -> Unit,
    ): Int {
        assertNull(runCatching { read(source) }.exceptionOrNull(), "the document as sent reads, so its mutants reach the reader")
        val mutants = of(source, parser, cap)
        val survival = Survival("the mutants of a document of ${source.length} characters", millis, typed)
        mutants.forEach { mutant -> survival.case(mutant.toString()) { read(mutant.text) } }
        survival.check()
        return mutants.size
    }

    /** Every mutant of [source]: the document's own first, then each element's in document order. */
    fun all(source: String, parser: () -> Parser = Parser::xmlParser): Sequence<Mutant> = sequence {
        yieldAll(whole(source))
        val document = parse(source, parser)
        for (element in document.allElements.drop(1)) {
            val path = pathOf(element)
            val where = nameOf(element)
            fun change(label: String, edit: (Element) -> Unit) = Mutant(path, where, label) { edited(source, parser, path, edit) }
            yield(change("removed") { it.remove() })
            yield(change("emptied") { it.empty() })
            yield(change("renamed") { it.tagName("x-unknown") })
            yield(change("doubled") { it.after(it.clone()) })
            texts.forEach { (label, text) -> yield(change("given $label") { it.text(text) }) }
            for (key in element.attributes().asList().map { it.key }) {
                yield(change("without its $key") { it.removeAttr(key) })
                values.forEach { (label, value) -> yield(change("with its $key $label") { it.attr(key, value) }) }
            }
        }
    }

    /** The text of [source] as a whole changed: cut short, its declaration or a CDATA's end dropped, a bare `&` let in, nested deep. */
    private fun whole(source: String): List<Mutant> {
        fun change(label: String, text: String) = Mutant(emptyList(), "the document", label) { text }
        val cuts = (1..9).map { source.length * it / 10 }.distinct().map { change("cut at $it of ${source.length}", source.take(it)) }
        val firstText = Regex(">([^<\\s][^<]*)<").find(source)?.groups?.get(1)?.range?.first ?: 0
        return cuts + listOfNotNull(
            change("without its declaration", source.replaceFirst(Regex("^\\s*<\\?xml[^>]*\\?>"), "")).takeIf { it.text != source },
            change("without a CDATA's end", source.replaceFirst("]]>", "")).takeIf { "]]>" in source },
            change("with a byte-order mark first", "﻿" + source),
            change("with a bare &", source.substring(0, firstText) + "&" + source.substring(firstText)),
            change("with an undefined entity", source.substring(0, firstText) + "&nbspx;&#xZZ;&#99999999;" + source.substring(firstText)),
            change("in another encoding", String(source.toByteArray(Charsets.UTF_8), Charsets.ISO_8859_1)),
            change("nested $NESTING lists deep", "<ul><li>".repeat(NESTING) + source + "</li></ul>".repeat(NESTING)),
        )
    }

    /** [source] as [parser] reads it, written back as it was read. */
    fun parse(source: String, parser: () -> Parser = Parser::xmlParser): Document =
        Jsoup.parse(source, "", parser()).also { it.outputSettings().prettyPrint(false) }

    /** [source] with [edit] made to the element at [path]. */
    private fun edited(source: String, parser: () -> Parser, path: List<Int>, edit: (Element) -> Unit): String {
        val document = parse(source, parser)
        edit(path.fold(document as Element) { element, index -> element.child(index) })
        return document.outerHtml()
    }

    /** The child indices from the document to [element]. */
    fun pathOf(element: Element): List<Int> = lineOf(element).map { it.elementSiblingIndex() }

    private fun nameOf(element: Element): String = lineOf(element).joinToString("/") { "${it.normalName()}[${it.elementSiblingIndex()}]" }

    /** [element] and the elements it is in, from the document's down. */
    private fun lineOf(element: Element): List<Element> =
        generateSequence(element) { it.parent()?.takeIf { parent -> parent !is Document } }.toList().reversed()
}
