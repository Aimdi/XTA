package com.aimdi.xtanative.core.x.parse

import com.aimdi.xtanative.core.x.model.PhotoSize
import com.aimdi.xtanative.core.x.model.XCard
import com.aimdi.xtanative.core.x.model.XCodec
import com.aimdi.xtanative.core.x.model.XConversation
import com.aimdi.xtanative.core.x.model.XPost
import com.aimdi.xtanative.core.x.model.XTimelinePage
import com.aimdi.xtanative.core.x.model.XUser
import com.aimdi.xtanative.core.x.model.XUserPage
import com.aimdi.xtanative.core.x.model.playableUrl

/**
 * What the app does with whatever a parser read, for the mutation tests: a
 * read that returned is drawn ([XText]), its media and cards sized, its
 * conversation split and its posts kept on disk ([XCodec]), so a value that
 * only fails later fails here; a shape a screen cannot be given (a live
 * video's that is no positive number) fails too.
 */
object XDrawn {
    fun user(user: XUser) {
        XText.bio(user)
        user.largeAvatarUrl
        user.postsHidden
    }

    fun users(page: XUserPage) = page.users.forEach(::user)

    fun post(post: XPost) {
        XText.runs(post)
        XText.plain(post)
        post.note?.let(XText::note)
        user(post.author)
        post.url
        post.media.forEach { it.aspectRatio; it.mp4s; it.playableUrl() }
        when (val card = post.card) {
            is XCard.Poll -> card.choices.forEach { card.share(it); card.leads(it) }
            is XCard.Link -> PhotoSize.entries.forEach { card.imageAt(it)?.aspectRatio }
            null -> Unit
        }
        post.live?.let { live ->
            live.watchUrl
            live.canResolve
            check(live.aspectRatio.isFinite() && live.aspectRatio > 0f) { "a live video ${live.aspectRatio} wide for each high, which no screen can draw" }
        }
        post.quoted?.let(::post)
        post.reposted?.let(::post)
    }

    /** [page] drawn, kept and read back, and split around each of its posts as an opened post is. */
    fun page(page: XTimelinePage) {
        page.threads.forEach { thread -> thread.posts.forEach(::post) }
        XCodec.decode(XCodec.encode(page.threads))
        val ids = page.threads.flatMap { thread -> thread.posts.map { it.id } + thread.withheld.map { it.id } }
        (ids.take(3) + "absent").forEach { XConversation.of(page, it).hasRepliesOrMore }
    }
}
