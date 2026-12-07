package com.aimdi.xtanative.networks.substack

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.networks.mutants.assertReads
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Substack's answers reshaped one field at a time ([JsonMutants]): a field
 * removed, null or of another type reads as what is left, or fails as a
 * [com.aimdi.xtanative.networks.NetworkRequestException], never a crash.
 * Where the client tries the next route on any failure (a publication, a
 * post, the Beehiiv pages), the parsers are read on their own, so that a
 * crash is not taken for a route that did not answer.
 */
class SubstackMutantsTest {
    private val fieldNotes = publication("fieldnotes", name = "Field Notes")
    private val base = "https://fieldnotes.substack.com".toHttpUrl()

    private fun reads(name: String, read: suspend SubstackClient.() -> Unit) =
        JsonMutants.assertReads(fixture(name)) { body -> runBlocking { clientOf(FakeHttp { ok(body) }).read() } }

    @Test
    fun aListingReshapedNeverCrashes() {
        JsonMutants.assertReads(fixture("archive.json")) { body ->
            val rows = J.parse(body).list
            SubstackParser.posts(rows, fieldNotes.baseUrl) { SubstackParser.publicationOfPost(it, base).name }
            rows.forEach { SubstackHosts.twinMatches(fieldNotes, it) }
        }
        reads("archive.json") { search(fieldNotes, "notes") }
    }

    @Test
    fun aPostReshapedNeverCrashes() {
        JsonMutants.assertReads(fixture("post.json")) { body ->
            SubstackParser.post(J.parse(body), fieldNotes.baseUrl, "Field Notes")
            SubstackParser.publicationOfPost(J.parse(body), base)
        }
    }

    @Test
    fun aDiscussionReshapedNeverCrashes() {
        reads("comments.json") {
            val comments = comments(fieldNotes, "42")
            SubstackCommentOrder.entries.forEach { order ->
                SubstackComments.rows(comments, comments.map { it.id }.take(1).toSet(), order)
                SubstackComments.rows(comments, order = order, query = "the")
            }
        }
    }

    @Test
    fun notesReshapedNeverCrash() {
        reads("reader_feed.json") { notes() }
    }

    @Test
    fun discoveryReshapedNeverCrashes() {
        reads("publication_search.json") { searchPublications("byte") }
        reads("categories.json") { categories() }
        reads("category_public.json") { categoryPublications(1) }
        JsonMutants.assertReads(fixture("public_profile.json")) { body -> SubstackParser.publicationOfProfile(J.parse(body)) }
    }

    @Test
    fun recommendationsReshapedNeverCrash() {
        val page = fixture("recommendations.html")
        val preloads = SubstackPages.preloadsJson(page)!!
        val literal = JsonPrimitive(preloads).toString()
        assertTrue(literal in page, "the preloads are written as a JSON string literal")
        JsonMutants.assertReads(preloads) { json -> SubstackPages.recommendations(page.replace(literal, JsonPrimitive(json).toString())) }
    }

    @Test
    fun beehiivAnswersReshapedNeverCrash() {
        JsonMutants.assertReads(fixture("beehiiv_posts.json")) { body ->
            val json = J.parse(body)
            SubstackParser.looksLikeBeehiivPosts(json)
            json["posts"].list.forEach { SubstackParser.beehiivPost(it, "https://www.garbageday.email", "Garbage Day") }
        }
        val page = fixture("beehiiv_remix.html")
        val remix = SubstackPages.remixContext(page).raw.toString()
        val garbageDay = "https://www.garbageday.email".toHttpUrl()
        JsonMutants.assertReads(remix) { json ->
            val mutated = page.substringBefore("window.__remixContext") + "window.__remixContext = $json;</script></body></html>"
            SubstackPages.beehiivPost(mutated, "microdramas", "https://www.garbageday.email", "Garbage Day")
            SubstackPages.publicationOfBeehiivHomepage(mutated, garbageDay)
        }
    }
}
