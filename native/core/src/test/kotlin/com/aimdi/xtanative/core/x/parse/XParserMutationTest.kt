package com.aimdi.xtanative.core.x.parse

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.mutants.JsonMutants
import com.aimdi.xtanative.core.x.XReadException
import com.aimdi.xtanative.core.x.model.PhotoSize
import com.aimdi.xtanative.core.x.model.XAffiliation
import com.aimdi.xtanative.core.x.model.XArticle
import com.aimdi.xtanative.core.x.model.XCard
import com.aimdi.xtanative.core.x.model.XCardImage
import com.aimdi.xtanative.core.x.model.XCodec
import com.aimdi.xtanative.core.x.model.XCommunityNote
import com.aimdi.xtanative.core.x.model.XEntity
import com.aimdi.xtanative.core.x.model.XGrokShare
import com.aimdi.xtanative.core.x.model.XLive
import com.aimdi.xtanative.core.x.model.XMedia
import com.aimdi.xtanative.core.x.model.XPost
import com.aimdi.xtanative.core.x.model.XThread
import com.aimdi.xtanative.core.x.model.XTimelinePage
import com.aimdi.xtanative.core.x.model.XTrendPlace
import com.aimdi.xtanative.core.x.model.XTrendPlaces
import com.aimdi.xtanative.core.x.model.XUser
import com.aimdi.xtanative.core.x.model.XVerifiedType
import com.aimdi.xtanative.core.x.model.XVideoVariant
import com.aimdi.xtanative.core.x.model.XWithheld
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * X changing its answers without notice, made from the recorded ones by
 * [JsonMutants]: every key the fixtures hold deleted in turn, every value
 * swapped for one of another kind, every list emptied or cut short, and the
 * same inside the JSON X wraps in a string (a unified card). Whatever the
 * change, a parser returns, or throws X's own error as a [XReadException],
 * never anything else; what is read from it is drawn, stored and split
 * ([XDrawn]) without failing either. What the change did not touch still
 * reads: the other entries of a page, and a post whose card, quote,
 * entities or note changed. The posts the app keeps on disk ([XCodec]) and
 * its trend places are held to the same.
 */
class XParserMutationTest {
    private fun fixture(name: String): JsonElement = J.parse(javaClass.getResource("/x/$name")!!.readText()).raw!!

    private fun nodes(root: JsonElement) = JsonMutants.nodes(root)

    private fun rewrite(root: JsonElement, path: List<Any>, change: (JsonElement) -> JsonElement?) = JsonMutants.rewrite(root, path, change)

    // ---- the property ----

    /** Keys whose change may lose that part of a post or user, never the post or user itself. */
    private val optional = setOf(
        "card", "quoted_status_result", "retweeted_status_result", "note_tweet", "birdwatch_pivot",
        "views", "entities", "extended_entities", "article", "community_results",
    )

    /** The lists X's pages hold their units in: timeline entries, a module's items, a slice's results. */
    private val xLists = setOf("entries", "items", "moduleItems", "items_results")

    /** A timeline entry (also one pinned or replacing another), or one of [lists]' members: what a page lists one of. */
    private fun isUnit(path: List<Any>, lists: Set<String>) = path.lastOrNull() == "entry" ||
        path.size >= 2 && path.last() is Int && path[path.size - 2] in lists

    private fun List<Any>.startsWith(prefix: List<Any>) = size >= prefix.size && subList(0, prefix.size) == prefix

    /**
     * The units a change at [path] may take away: those it is in or holds,
     * and, for a change beside a unit (an instruction's type, a page's
     * cursor), every unit under the same parent; the outermost of them, as
     * emptying one empties what it holds.
     */
    private fun related(path: List<Any>, units: List<List<Any>>): List<List<Any>> {
        val parent = if (path in units) path else path.dropLast(1)
        val gone = units.filter { unit -> unit.startsWith(parent) || path.startsWith(unit) }
        return gone.filter { unit -> gone.none { it != unit && unit.startsWith(it) } }
    }

    /** [read]'s answer, null for X's own typed error. */
    private fun outcome(read: (J) -> Set<String>, body: JsonElement): Set<String>? =
        try {
            read(J(body))
        } catch (_: XReadException) {
            null
        }

    /**
     * Runs the mutations of [root] through [read], which answers the ids of
     * what it read and draws it on the way, and fails with the first changes
     * that threw or lost what they did not touch: the members of [lists].
     */
    private fun check(name: String, root: JsonElement, lists: Set<String> = xLists, read: (J) -> Set<String>) {
        val whole = read(J(root))
        assertTrue(whole.isNotEmpty(), "$name reads something to start from")
        val units = nodes(root).map { it.first }.filter { isUnit(it, lists) }.toList()
        val untouched = HashMap<List<List<Any>>, Set<String>>()
        val failures = ArrayList<String>()
        var count = 0
        for (m in JsonMutants.of(root)) {
            count++
            val got = try {
                outcome(read, m.apply(root))
            } catch (t: Throwable) {
                val at = t.stackTrace.firstOrNull { it.className.startsWith("com.aimdi.xtanative.core") && !it.className.contains("Test") }
                failures += "$name: ${m.path} ${m.label}: threw $t at $at"
                continue
            } ?: continue
            val expected = when {
                m.path.any { it in optional } -> whole
                units.isEmpty() -> emptySet()
                else -> related(m.path, units).let { gone ->
                    untouched.getOrPut(gone) { read(J(gone.fold(root) { doc, unit -> rewrite(doc, unit) { JsonObject(emptyMap()) } })) }
                }
            }
            val lost = expected - got
            if (lost.isNotEmpty()) failures += "$name: ${m.path} ${m.label}: lost $lost"
        }
        println("$name: $count mutants")
        assertTrue(failures.isEmpty(), "${failures.size} of $count changes failed:\n" + failures.take(25).joinToString("\n"))
    }

    // ---- what is read is drawn and kept ----

    private fun renderUser(user: XUser) = XDrawn.user(user)

    private fun renderPost(post: XPost) = XDrawn.post(post)

    private fun render(page: XTimelinePage) = XDrawn.page(page)

    private fun postIds(page: XTimelinePage) = page.threads.flatMap { it.posts }.map { it.id }.toSet()

    // ---- the readers ----

    private val timeline: (J) -> Set<String> = { body ->
        val page = XParser.timeline(body).also(::render)
        val conversation = XParser.conversation(body)
        XParser.conversations(page)
        XParser.conversations(conversation, includeReplies = false, group = false)
        runCatchingTyped { XParser.timelineOrError(body) }
        postIds(page) + postIds(conversation)
    }

    private val post: (J) -> Set<String> = { body ->
        XParser.withheld(body, "1")
        XCards.card(body["card"]["legacy"], emptyList())
        setOfNotNull(XParser.post(body)?.also(::renderPost)?.id)
    }

    private val card: (J) -> Set<String> = { body ->
        setOfNotNull(XCards.card(body, emptyList())?.let { "card" }, XCards.grokShare(body)?.let { "grok" })
    }

    private val profile: (J) -> Set<String> = { body ->
        setOfNotNull(XParser.profile(body)?.first?.also(::renderUser)?.id)
    }

    private val users: (J) -> Set<String> = { body ->
        val instructions = XParser.instructionsOf(body)
        runCatchingTyped { XParser.usersOrError(body, instructions) }
        XParser.users(instructions).users.onEach(::renderUser).map { it.id }.toSet()
    }

    private fun runCatchingTyped(block: () -> Unit) {
        try {
            block()
        } catch (_: XReadException) {
        }
    }

    // ---- the fixtures ----

    @Test
    fun aProfilesPostsSurviveAnyChange() {
        check("user_originals_page.json", fixture("user_originals_page.json"), read = timeline)
        check("user_tweets_subscriber_previews.json", fixture("user_tweets_subscriber_previews.json"), read = timeline)
    }

    @Test
    fun aConversationSurvivesAnyChange() = check("tweet_detail_subscriber_preview.json", fixture("tweet_detail_subscriber_preview.json"), read = timeline)

    @Test
    fun bareEntriesSurviveAnyChange() = check("user_tweets_add_entries.json", fixture("user_tweets_add_entries.json")) { body ->
        XParser.entries(body["entries"].list).also(::render).let(::postIds)
    }

    @Test
    fun aCommunitysPostsSurviveAnyChange() = check("community_timeline_cards.json", fixture("community_timeline_cards.json")) { body ->
        XCommunityParser.posts(body).also(::render).let(::postIds)
    }

    @Test
    fun aPostSurvivesAnyChange() {
        check("tweet_result.json", fixture("tweet_result.json"), read = post)
        check("tweet_result_image_poll.json", fixture("tweet_result_image_poll.json"), read = post)
    }

    @Test
    fun cardsSurviveAnyChange() {
        check("card_grok_share.json", fixture("card_grok_share.json"), read = card)
        check("card_image_carousel_website.json", fixture("card_image_carousel_website.json"), read = card)
    }

    @Test
    fun aProfileSurvivesAnyChange() {
        check("user_modern.json", fixture("user_modern.json"), read = profile)
        check("user_legacy.json", fixture("user_legacy.json"), read = profile)
    }

    @Test
    fun pagesOfPeopleSurviveAnyChange() {
        check("retweeters.json", fixture("retweeters.json"), read = users)
        check("retweeters_module.json", fixture("retweeters_module.json"), read = users)
        check("community_members.json", fixture("community_members.json")) { body ->
            XCommunityParser.members(body).users.onEach(::renderUser).map { it.id }.toSet()
        }
    }

    @Test
    fun communitiesSurviveAnyChange() {
        check("community.json", fixture("community.json")) { body -> setOfNotNull(XCommunityParser.header(body)?.id) }
        check("community_search.json", fixture("community_search.json")) { body -> XCommunityParser.search(body).communities.map { it.id }.toSet() }
    }

    // ---- what the app keeps on disk, changed by a crash mid-write or another version ----

    /** Every recorded post, and one with everything else a row draws, as the feed writes its rows to disk. */
    private fun keptPosts(): JsonElement {
        val pages = listOf("user_tweets_subscriber_previews.json", "tweet_detail_subscriber_preview.json", "community_timeline_cards.json")
            .flatMap { XParser.conversation(J(fixture(it))).threads }
        val posts = listOf("tweet_result.json", "tweet_result_image_poll.json").mapNotNull { XParser.post(J(fixture(it))) }
        val extras = XPost(
            id = "7",
            author = XUser("1", "a", "A", verifiedType = XVerifiedType.GOVERNMENT, affiliation = XAffiliation("https://b/badge.png", "Org", "https://x.com/org", "BusinessLabel")),
            createdAt = null,
            text = "t https://t.co/l",
            note = XCommunityNote("note", listOf(XEntity.Link(0, 4, "u", "u", "d")), "Readers added context", "https://x.com/i/birdwatch/n/1"),
            article = XArticle("9", "Title", "Preview", "https://cover"),
            live = XLive(mediaKey = "28_a", broadcastId = "1a", spaceId = "1s", imageUrl = "https://thumb", aspectRatio = 2f),
            grokShare = XGrokShare("https://x.com/i/grok/share/1", "q", "a", "grok", "https://grok.png"),
            quotedWithheld = XWithheld("3", "gone", subscribersOnly = true, screenName = "b"),
            card = XCard.Link(
                "https://l", "T", "D", "l", "https://i.jpg", 2, 1, large = true, media = listOf(XMedia(XMedia.Kind.VIDEO, "https://p.jpg", 1, 1, "alt", listOf(XVideoVariant("https://v.mp4", 1, "video/mp4")), 5, "https://t.co/m")),
                kind = "summary_large_image", imageSizes = mapOf(PhotoSize.THUMB to XCardImage("https://s.jpg", 144, 144), PhotoSize.LARGE to XCardImage("https://xl.jpg", null, null)),
            ),
            sensitive = true, subscriberPreview = true, likedOnX = true, communityId = "c", lang = "en", replyToPostId = "6", viewCount = 3,
        )
        val threads = pages + (posts + extras).map { XThread(it.id, listOf(it)) } + XThread("8", emptyList(), listOf(XWithheld("8", "gone")))
        return J.parse(XCodec.encode(threads)).raw!!
    }

    @Test
    fun keptPostsSurviveAnyChangeToTheirFile() = check("XCodec", keptPosts(), lists = setOf("threads")) { body ->
        XCodec.decode(body.raw.toString())
            .onEach { thread -> thread.posts.forEach(XDrawn::post) }
            .flatMap { thread -> thread.posts.map { it.id } + thread.withheld.map { "withheld ${it.id}" } }
            .toSet()
    }

    @Test
    fun keptTrendPlacesSurviveAnyChange() {
        val paris = XTrendPlace("Paris", 615702, "France", "FR", 23424819, "http://where.yahooapis.com/v1/place/615702", 7, "Town")
        check("XTrendPlaces", J.parse(XTrendPlaces(paris, listOf(XTrendPlace.WORLDWIDE, paris)).encode()).raw!!) { body ->
            val kept = XTrendPlaces.decode(body.raw.toString())
            kept.places.map { it.woeid.toString() }.toSet() + "active ${kept.places[kept.activeIndex].woeid}"
        }
    }

    // ---- what the mutations found ----

    @Test
    fun anEntityWhoseIndicesAreNoSpanIsLeftOut() {
        val tags = XParser.entitiesOf(
            J.parse("""{"hashtags":[{"text":"a","indices":[5,-1]},{"text":"b","indices":[-1,3]},{"text":"c","indices":[1,2147483648]},{"text":"d","indices":[1,3]}]}"""),
        ).map { (it as XEntity.Hashtag).tag }
        assertEquals(listOf("d"), tags)
    }

    @Test
    fun aSpanEndingBeforeItStartsIsDrawnAsText() {
        val post = XPost("1", XUser("1", "a", "A"), null, "hello #there", entities = listOf(XEntity.Hashtag(6, -1, "there")))
        assertEquals("hello #there", XText.plain(post))
    }

    // ---- answers without a recorded fixture, written as X sends them ----

    private fun sample(json: String): JsonElement = J.parse(json).raw!!

    @Test
    fun trendsSurviveAnyChange() {
        check(
            "trends/available",
            sample("""[{"name":"Paris","woeid":615702,"country":"France","countryCode":"FR","parentid":23424819,"url":null,"placeType":{"code":7,"name":"Town"}},{"name":"Worldwide","woeid":1}]"""),
        ) { body -> XTrendsParser.places(body).map { it.woeid.toString() }.toSet() }
        check(
            "trends/place",
            sample(
                """[{"trends":[{"name":"#Flutter","query":"%23Flutter","tweet_volume":12000,"url":"http://x.com/search?q=%23Flutter","promoted_content":null},{"name":"Kotlin","query":"Kotlin"}],
                "as_of":"2026-10-30T12:00:00Z","created_at":"Fri Oct 30 11:55:00 +0000 2026","locations":[{"name":"Worldwide","woeid":1}]}]""",
            ),
        ) { body -> XTrendsParser.trends(body).trends.map { it.name }.toSet() }
    }

    @Test
    fun aSpaceAndABroadcastSurviveAnyChange() {
        check(
            "AudioSpaceById",
            sample(
                """{"data":{"audioSpace":{"metadata":{"rest_id":"1yoKMZ","state":"Ended","title":"Late night","media_key":"28_space",
                "started_at":1761800000000,"ended_at":"1761803600000","scheduled_start":1761790000000,"total_live_listeners":420,"total_replay_watched":17,
                "is_space_available_for_replay":true,"creator_results":{"result":{"rest_id":"9","core":{"screen_name":"host","name":"Host"}}}}}}}""",
            ),
        ) { body -> setOfNotNull(XLiveParser.audioSpace(body, "1yoKMZ")?.also { space -> space.creator?.let(::renderUser) }?.id) }
        check("broadcasts/show", sample("""{"broadcasts":{"1Ab":{"media_key":"28_1Ab","state":"ENDED"}}}""")) { body ->
            setOfNotNull(XLiveParser.broadcastMediaKey(body, "1Ab"))
        }
        check("live_video_stream/status", sample("""{"source":{"noRedirectPlaybackUrl":"https://example.com/a.m3u8","status":"LIVE"}}""")) { body ->
            setOfNotNull(XLiveParser.playbackUrl(body))
        }
    }

    @Test
    fun aTranslationAndAnErrorSurviveAnyChange() {
        check(
            "translation",
            sample(
                """{"result":{"text":"Bonjour @someone #tag ${'$'}AAPL https://t.co/a https://t.co/m","entities":{
                "user_mentions":[{"screen_name":"someone","indices":[8,17]}],"hashtags":[{"text":"tag","indices":[18,22]}],
                "symbols":[{"text":"AAPL","indices":[23,28]}],"urls":[{"url":"https://t.co/a","expanded_url":"https://example.com","display_url":"example.com","indices":[29,43]}],
                "media":[{"url":"https://t.co/m","expanded_url":"https://x.com/someone/status/1/photo/1","display_url":"pic.x.com/m","indices":[44,58]}]}}}""",
            ),
        ) { body -> setOfNotNull(XParser.translation(body)?.also(XText::translation)?.text) }
        check("errors", sample("""{"errors":[{"code":88,"message":"Rate limit exceeded"}]}""")) { body ->
            setOfNotNull(XParser.error(body)?.message)
        }
    }
}
