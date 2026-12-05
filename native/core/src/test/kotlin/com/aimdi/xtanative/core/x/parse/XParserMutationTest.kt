package com.aimdi.xtanative.core.x.parse

import com.aimdi.xtanative.core.json.J
import com.aimdi.xtanative.core.x.XReadException
import com.aimdi.xtanative.core.x.model.PhotoSize
import com.aimdi.xtanative.core.x.model.XCard
import com.aimdi.xtanative.core.x.model.XCodec
import com.aimdi.xtanative.core.x.model.XEntity
import com.aimdi.xtanative.core.x.model.XPost
import com.aimdi.xtanative.core.x.model.XTimelinePage
import com.aimdi.xtanative.core.x.model.XUser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

/**
 * X changing its answers without notice, made from the recorded ones: every
 * key the fixtures hold deleted in turn, every value swapped for one of
 * another kind, every list emptied or cut short, and the same inside the
 * JSON X wraps in a string (a unified card). Whatever the change, a parser
 * returns, or throws X's own error as a [XReadException], never anything
 * else; what is read from it is drawn ([XText]) and stored ([XCodec]) without
 * failing either. What the change did not touch still reads: the other
 * entries of a page, and a post whose card, quote, entities or note changed.
 */
class XParserMutationTest {
    private fun fixture(name: String): JsonElement = J.parse(javaClass.getResource("/x/$name")!!.readText()).raw!!

    // ---- the mutations ----

    /** A change at [path] (keys and indices from the root), described by [label]. */
    private class Mutation(val path: List<Any>, val label: String, val apply: (JsonElement) -> JsonElement)

    private val aString = "a string" to JsonPrimitive("x")
    private val aNumber = "-1" to JsonPrimitive(-1)
    private val anObject = "an object" to JsonObject(emptyMap())
    private val anArray = "an array" to JsonArray(emptyList())
    private val aNull = "null" to JsonNull

    /**
     * What [node] is swapped for: each of the other kinds (string, number,
     * object, array, null), and for a value the ones a reader trips on: an
     * empty string, a negative number, one past `Int`, a fraction, and a
     * flag sent as a string.
     */
    private fun swapsOf(node: JsonElement): List<Pair<String, JsonElement>> = when {
        node is JsonObject -> listOf(aString, aNumber, anArray, aNull)
        node is JsonArray -> listOf(aString, aNumber, anObject, aNull)
        node is JsonNull -> listOf(aString, aNumber, anObject, anArray)
        node is JsonPrimitive && node.isString -> listOf("an empty string" to JsonPrimitive(""), aNumber, anObject, anArray, aNull)
        node is JsonPrimitive && node.booleanOrNull != null -> listOf("a string" to JsonPrimitive(node.content), aNumber, anObject, anArray, aNull)
        else -> listOf(
            aString, aNumber, "a number past Int" to JsonPrimitive(2_147_483_648L), "a fraction" to JsonPrimitive(1.5),
            anObject, anArray, aNull,
        ).filter { it.second != node }
    }

    /** Every node under [root] with its path, the root left out. */
    private fun nodes(root: JsonElement, path: List<Any> = emptyList()): Sequence<Pair<List<Any>, JsonElement>> = sequence {
        val children: List<Pair<Any, JsonElement>> = when (root) {
            is JsonObject -> root.entries.map { it.key to it.value }
            is JsonArray -> root.mapIndexed { index, child -> index to child }
            else -> emptyList()
        }
        for ((step, child) in children) {
            yield(path + step to child)
            yieldAll(nodes(child, path + step))
        }
    }

    /** [root] with the node at [path] replaced by [change]'s answer, or removed when it answers null. */
    private fun rewrite(root: JsonElement, path: List<Any>, change: (JsonElement) -> JsonElement?): JsonElement {
        val step = path.first()
        val rest = path.drop(1)
        fun next(child: JsonElement) = if (rest.isEmpty()) change(child) else rewrite(child, rest, change)
        return when (root) {
            is JsonObject -> next(root.getValue(step as String)).let { JsonObject(if (it == null) root - step else root + (step to it)) }
            is JsonArray -> {
                val list = root.toMutableList()
                val changed = next(list[step as Int])
                if (changed == null) list.removeAt(step) else list[step] = changed
                JsonArray(list)
            }
            else -> error("no step $step into $root")
        }
    }

    private fun changesOf(node: JsonElement): Sequence<Pair<String, (JsonElement) -> JsonElement?>> = sequence {
        yield("deleted" to { _ -> null })
        swapsOf(node).forEach { (label, value) -> yield("swapped for $label" to { _ -> value }) }
        if (node is JsonArray && node.isNotEmpty()) {
            yield("emptied" to { _ -> JsonArray(emptyList()) })
            yield("cut to its first" to { _ -> JsonArray(node.take(1)) })
            yield("without its first" to { _ -> JsonArray(node.drop(1)) })
        }
        embedded(node)?.let { inner ->
            mutations(inner).forEach { m -> yield("inside its JSON, ${m.label} at ${m.path}" to { _ -> JsonPrimitive(m.apply(inner).toString()) }) }
        }
    }

    /** The JSON object a string holds, as X wraps a unified card. */
    private fun embedded(node: JsonElement): JsonElement? {
        val text = (node as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        return if (text.startsWith("{")) J.parse(text).raw as? JsonObject else null
    }

    private fun mutations(root: JsonElement): Sequence<Mutation> = nodes(root).flatMap { (path, node) ->
        changesOf(node).map { (label, change) -> Mutation(path, label) { rewrite(it, path, change) } }
    }

    // ---- the property ----

    /** Keys whose change may lose that part of a post or user, never the post or user itself. */
    private val optional = setOf(
        "card", "quoted_status_result", "retweeted_status_result", "note_tweet", "birdwatch_pivot",
        "views", "entities", "extended_entities", "article", "community_results",
    )

    /** A timeline entry (also one pinned or replacing another), a module's item, or a slice's result: what a page lists one of. */
    private fun isUnit(path: List<Any>) = path.lastOrNull() == "entry" ||
        path.size >= 2 && path.last() is Int && path[path.size - 2] in setOf("entries", "items", "moduleItems", "items_results")

    private fun List<Any>.startsWith(prefix: List<Any>) = size >= prefix.size && subList(0, prefix.size) == prefix

    /**
     * The units a change at [path] may take away: those it is in or holds,
     * and, for a change beside a unit (an instruction's type, a page's
     * cursor), every unit under the same parent; the outermost of them, as
     * emptying one empties what it holds.
     */
    private fun related(path: List<Any>, units: List<List<Any>>): List<List<Any>> {
        val parent = if (isUnit(path)) path else path.dropLast(1)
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
     * Runs every mutation of [root] through [read], which answers the ids of
     * what it read and draws it on the way, and fails with the first changes
     * that threw or lost what they did not touch.
     */
    private fun check(name: String, root: JsonElement, read: (J) -> Set<String>) {
        val whole = read(J(root))
        assertTrue(whole.isNotEmpty(), "$name reads something to start from")
        val units = nodes(root).map { it.first }.filter(::isUnit).toList()
        val untouched = HashMap<List<List<Any>>, Set<String>>()
        val failures = ArrayList<String>()
        var count = 0
        for (m in mutations(root)) {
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
        assertTrue(failures.isEmpty(), "${failures.size} of $count changes failed:\n" + failures.take(25).joinToString("\n"))
    }

    // ---- what is read is drawn and kept ----

    private fun renderUser(user: XUser) {
        XText.bio(user)
        user.largeAvatarUrl
        user.postsHidden
    }

    private fun renderPost(post: XPost) {
        XText.runs(post)
        XText.plain(post)
        post.note?.let(XText::note)
        renderUser(post.author)
        post.url
        post.media.forEach { it.aspectRatio; it.mp4s }
        when (val card = post.card) {
            is XCard.Poll -> card.choices.forEach { card.share(it); card.leads(it) }
            is XCard.Link -> PhotoSize.entries.forEach(card::imageAt)
            null -> Unit
        }
        post.live?.watchUrl
        post.quoted?.let(::renderPost)
        post.reposted?.let(::renderPost)
    }

    private fun render(page: XTimelinePage) {
        page.threads.forEach { thread -> thread.posts.forEach(::renderPost) }
        XCodec.decode(XCodec.encode(page.threads))
    }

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
        check("user_originals_page.json", fixture("user_originals_page.json"), timeline)
        check("user_tweets_subscriber_previews.json", fixture("user_tweets_subscriber_previews.json"), timeline)
    }

    @Test
    fun aConversationSurvivesAnyChange() = check("tweet_detail_subscriber_preview.json", fixture("tweet_detail_subscriber_preview.json"), timeline)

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
        check("tweet_result.json", fixture("tweet_result.json"), post)
        check("tweet_result_image_poll.json", fixture("tweet_result_image_poll.json"), post)
    }

    @Test
    fun cardsSurviveAnyChange() {
        check("card_grok_share.json", fixture("card_grok_share.json"), card)
        check("card_image_carousel_website.json", fixture("card_image_carousel_website.json"), card)
    }

    @Test
    fun aProfileSurvivesAnyChange() {
        check("user_modern.json", fixture("user_modern.json"), profile)
        check("user_legacy.json", fixture("user_legacy.json"), profile)
    }

    @Test
    fun pagesOfPeopleSurviveAnyChange() {
        check("retweeters.json", fixture("retweeters.json"), users)
        check("retweeters_module.json", fixture("retweeters_module.json"), users)
        check("community_members.json", fixture("community_members.json")) { body ->
            XCommunityParser.members(body).users.onEach(::renderUser).map { it.id }.toSet()
        }
    }

    @Test
    fun communitiesSurviveAnyChange() {
        check("community.json", fixture("community.json")) { body -> setOfNotNull(XCommunityParser.header(body)?.id) }
        check("community_search.json", fixture("community_search.json")) { body -> XCommunityParser.search(body).communities.map { it.id }.toSet() }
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
