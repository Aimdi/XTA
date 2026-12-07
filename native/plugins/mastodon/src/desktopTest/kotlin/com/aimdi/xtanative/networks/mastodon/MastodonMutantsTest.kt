package com.aimdi.xtanative.networks.mastodon

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.core.x.http.XResponse
import com.aimdi.xtanative.networks.mutants.assertReads
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlinx.coroutines.runBlocking

/**
 * Every read of the client on its fixtures reshaped one field at a time
 * ([JsonMutants]): a field removed, null or of another type answers what is
 * left, or fails as a [com.aimdi.xtanative.networks.NetworkRequestException],
 * never a crash.
 */
class MastodonMutantsTest {
    private fun fixture(name: String) = javaClass.getResource("/mastodon/$name")!!.readText()

    private fun client(body: String) = MastodonClient(FakeMastodon { XResponse(200, body) }, 8_000, 4_000)

    private fun reads(name: String, read: suspend MastodonClient.() -> Unit) =
        JsonMutants.assertReads(fixture(name)) { body -> runBlocking { client(body).read() } }

    @Test
    fun anAccountLookupReshapedNeverCrashes() {
        reads("account_lookup.json") { lookup("https://mastodon.social", "Gargron") }
        reads("account_lookup.json") { account("https://mastodon.social", "1") }
    }

    @Test
    fun anAccountsStatusesReshapedNeverCrash() {
        reads("account_statuses.json") { statuses("https://mastodon.social", "1", limit = 2) }
    }

    @Test
    fun oneStatusReshapedNeverCrashes() {
        val status = J.parse(fixture("account_statuses.json"))[0].raw.toString()
        JsonMutants.assertReads(status) { body -> runBlocking { client(body).status("https://mastodon.social", "1") } }
    }

    @Test
    fun aPublicTimelineReshapedNeverCrashes() {
        reads("public_timeline.json") { publicTimeline("https://mastodon.social", limit = 2) }
        reads("public_timeline.json") { tagTimeline("https://mastodon.social", "photography", limit = 2) }
    }

    @Test
    fun aContextReshapedNeverCrashes() {
        val opened = assertNotNull(MastodonParser.status(J.parse(fixture("account_statuses.json"))[0]))
        reads("status_context.json") {
            val context = context("https://social.example", "1")
            val thread = MastodonThread(opened, context.ancestors, context.descendants)
            MastodonThreads.ancestors(thread)
            MastodonReplyOrder.entries.forEach { order ->
                listOf(false, true).forEach { authorOnly ->
                    MastodonThreads.replies(thread, context.descendants.map { it.id }.take(1).toSet(), authorOnly, order)
                }
            }
        }
    }

    @Test
    fun aSearchReshapedNeverCrashes() {
        reads("search.json") { search("https://mastodon.social", "photography") }
    }

    @Test
    fun trendingTagsReshapedNeverCrash() {
        reads("trends_tags.json") { trendingTags("https://mastodon.social") }
    }

    @Test
    fun misskeyNotesReshapedNeverCrash() {
        JsonMutants.assertReads(fixture("misskey_notes.json")) { body ->
            val fake = FakeMastodon { asked -> if (asked.method == "GET") XResponse(404, "") else XResponse(200, body) }
            runBlocking { MastodonClient(fake, 8_000, 4_000).publicTimeline("https://misskey.io", limit = 2) }
        }
    }
}
