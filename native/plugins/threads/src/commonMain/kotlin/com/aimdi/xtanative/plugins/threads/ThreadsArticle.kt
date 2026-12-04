package com.aimdi.xtanative.plugins.threads

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aimdi.xtanative.networks.threads.ThreadsConversation
import com.aimdi.xtanative.networks.threads.ThreadsPost
import com.aimdi.xtanative.services.ai.TranslationStatus
import com.aimdi.xtanative.ui.common.Hairline
import com.aimdi.xtanative.ui.common.fullTimeText
import com.aimdi.xtanative.ui.common.rememberCopyText
import com.aimdi.xtanative.ui.plugins.PluginAvatar
import com.aimdi.xtanative.ui.plugins.PluginReadingColumn
import com.aimdi.xtanative.ui.plugins.currentLanguage
import com.aimdi.xtanative.ui.plugins.pluginPlural
import com.aimdi.xtanative.ui.plugins.pluginString
import com.aimdi.xtanative.ui.post.AuthorLine
import com.aimdi.xtanative.ui.post.PostIcons
import com.aimdi.xtanative.ui.post.PostPrefs
import kotlin.math.ceil

/**
 * An author's own thread as one piece of writing: the posts they chained,
 * in order, the opened one among them. Threads has no long posts as X has
 * its articles and notes, so a long thought is written as a thread of
 * several; read post by post, each repeats its author, its counts and its
 * buttons between two paragraphs.
 */
internal data class ThreadsArticle(val posts: List<ThreadsPost>) {
    /** The post the thread starts with: whose it is and when it was written. */
    val first: ThreadsPost get() = posts.first()

    /** Every post's words joined for copying, using [translated] where a post is shown translated. */
    fun copyText(translated: Map<String, String> = emptyMap()): String =
        posts.map { post -> translated[ThreadsTranslations.key(post)] ?: post.text }.filter { it.isNotBlank() }.joinToString("\n\n")

    /** Estimated reading time in minutes (at 200 words per minute, at least 1). */
    fun readingMinutes(translated: Map<String, String> = emptyMap()): Int {
        val words = posts.sumOf { post ->
            val body = translated[ThreadsTranslations.key(post)] ?: post.text
            val attached = post.facts.attachment?.text.orEmpty()
            wordCount(body) + wordCount(attached)
        }
        return ceil(words / 200.0).toInt().coerceAtLeast(1)
    }

    /** Formats the whole thread as clean Markdown for notes or sharing, preserving links, quotes and media. */
    fun markdown(translated: Map<String, String> = emptyMap()): String = buildString {
        append("**").append(first.authorName).append("** (@").append(first.handle).append(")")
        first.url?.let { append(" — [Threads](").append(it).append(")") }
        posts.forEach { post ->
            val body = (translated[ThreadsTranslations.key(post)] ?: post.text).trim()
            if (body.isNotEmpty()) append("\n\n").append(body)
            post.facts.attachment?.let { att ->
                att.title?.takeIf { it.isNotBlank() }?.let { append("\n\n### ").append(it.trim()) }
                att.text.trim().takeIf { it.isNotEmpty() }?.let { append("\n\n").append(it) }
            }
            post.linkCard?.let { card ->
                val label = card.title?.takeIf { it.isNotBlank() } ?: card.url
                append("\n\n[").append(label).append("](").append(card.url).append(")")
            }
            post.media.forEach { media ->
                val target = media.videoUrl ?: media.url
                if (media.isVideo) {
                    append("\n\n[Video](").append(target).append(")")
                } else {
                    val alt = media.alt?.replace("\n", " ")?.trim().orEmpty()
                    append("\n\n![").append(alt).append("](").append(target).append(")")
                }
            }
            post.quoted?.let { q ->
                val qText = q.text.trim().replace("\n", "\n> ")
                if (qText.isNotEmpty()) append("\n\n> **@").append(q.handle).append("**: ").append(qText)
            }
        }
    }

    /** What reading it aloud says: its author once, then every post's caption and attached text. */
    fun spokenText(): String = (listOf(first.authorName) + posts.flatMap { post ->
        listOfNotNull(
            post.text.trim().ifEmpty { null },
            post.facts.attachment?.title?.trim()?.ifEmpty { null },
            post.facts.attachment?.text?.trim()?.ifEmpty { null },
        )
    }).filter { it.isNotBlank() }.joinToString("\n\n")

    private fun wordCount(text: String): Int = text.trim().takeIf { it.isNotEmpty() }?.split(Regex("\\s+"))?.size ?: 0
}

/** When a conversation reads as an article, and which of its posts make it. */
internal object ThreadsArticles {
    /** A thread shorter than this is a post, not an article. */
    const val MIN_POSTS = 2

    /**
     * The opened post's author's own thread in [conversation]: their posts
     * right above it, the post, and those they chained under it, as far as
     * each is theirs. Null while the page is not read, when the author is
     * not named, or when that is fewer than [MIN_POSTS] posts.
     */
    fun of(conversation: ThreadsConversation): ThreadsArticle? {
        if (!conversation.loaded || conversation.focus.handle.isEmpty()) return null
        val posts = conversation.ancestors.takeLastWhile(conversation::byAuthor) + conversation.focus + conversation.continuation.takeWhile(conversation::byAuthor)
        return ThreadsArticle(posts).takeIf { posts.size >= MIN_POSTS }
    }

    /** Whether the screen shows the article: only while the reader asked for it ([asked]) and there is one. */
    fun reading(asked: Boolean, article: ThreadsArticle?): Boolean = asked && article != null
}

private val ArticleStyle = TextStyle(fontSize = 17.sp, lineHeight = 26.sp)

/**
 * [article] read as one: its author and date once, then each post's words
 * (spoilers covered, each post's text to select and copy), attached text,
 * poll, pictures and videos, link card and quote under one another, without
 * the cards' counts and buttons. A picture opens in the viewer among all the
 * article's pictures.
 */
@Composable
internal fun ThreadsArticleView(app: ThreadsApp, article: ThreadsArticle) {
    val list = rememberLazyListState()
    CompositionLocalProvider(LocalThreadsGallery provides article.posts) {
        PluginReadingColumn(PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 32.dp), list) { column -> LazyColumn(state = list, contentPadding = column, modifier = Modifier.fillMaxSize()) {
            item(key = "author") { ArticleAuthor(app, article) }
            item(key = "actions") { ArticleActions(app, article) }
            items(article.posts, key = { "part:" + it.id }, contentType = { "part" }) { post -> ArticlePart(app, post) }
            item(key = "end") { Hairline(Modifier.padding(top = 20.dp)) }
        } }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArticleActions(app: ThreadsApp, article: ThreadsArticle) {
    val settings by app.prefs.collectAsState()
    val states by app.translations.state.collectAsState()
    val available by app.translations.available.collectAsState()
    val service by app.host.translator.collectAsState()
    val appTarget = PostPrefs.of(settings).translationTarget(currentLanguage())
    val signedIn = ThreadsPeopleView.signedIn(ThreadsSessions.of(settings))
    val copy = rememberCopyText()
    val textCopied = pluginString(Strings.text_copied)
    val markdownCopied = pluginString(Strings.markdown_copied)

    val plans = article.posts.map { post ->
        val via = ThreadsTranslationRules.translator(post, appTarget, signedIn, available, service?.target)
        val viaService = via == ThreadsTranslator.SERVICE
        val target = service?.target?.takeIf { viaService } ?: appTarget
        val current = states[ThreadsTranslations.key(post)]?.takeIf { it.target == target }
        ArticleTranslationPlan(post, via != null, viaService, target, current)
    }
    val anyOffered = plans.any { it.offered && it.state?.status != TranslationStatus.TRANSLATED }
    val anyTranslating = plans.any { it.state?.status == TranslationStatus.TRANSLATING }
    val anyTranslated = plans.any { it.state?.status == TranslationStatus.TRANSLATED }
    val translatedMap = plans.mapNotNull { plan -> plan.state?.shown?.let { ThreadsTranslations.key(plan.post) to it } }.toMap()
    val combined = article.copyText(translatedMap)
    if (!anyOffered && !anyTranslated && !anyTranslating && combined.isBlank()) return

    FlowRow(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (anyTranslating) {
            Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(pluginString(Strings.translating), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            if (anyOffered) {
                TextButton(
                    onClick = {
                        plans.filter { it.offered && it.state?.status != TranslationStatus.TRANSLATED }.forEach { plan ->
                            app.translations.translate(plan.post, plan.target, plan.viaService, service?.name)
                        }
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(PostIcons.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(pluginString(Strings.translate), modifier = Modifier.padding(start = 8.dp))
                }
            }
            if (anyTranslated) {
                TextButton(
                    onClick = { plans.forEach { app.translations.showOriginal(it.post) } },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(PostIcons.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(pluginString(Strings.show_original), modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        if (combined.isNotBlank()) {
            TextButton(
                onClick = { copy(combined); app.host.tell(textCopied) },
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Icon(PostIcons.TextSnippet, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(pluginString(Strings.copy_text), modifier = Modifier.padding(start = 8.dp))
            }
        }
        TextButton(
            onClick = { copy(article.markdown(translatedMap)); app.host.tell(markdownCopied) },
            modifier = Modifier.heightIn(min = 48.dp),
        ) {
            Icon(PostIcons.Article, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(pluginString(Strings.copy_markdown), modifier = Modifier.padding(start = 8.dp))
        }
    }
}

private data class ArticleTranslationPlan(
    val post: ThreadsPost,
    val offered: Boolean,
    val viaService: Boolean,
    val target: String,
    val state: ThreadsTranslated?,
)

@Composable
private fun ArticleAuthor(app: ThreadsApp, article: ThreadsArticle) {
    val post = article.first
    val meta = listOfNotNull(
        fullTimeText(post.publishedAt).ifBlank { null },
        pluginPlural(Strings.article_posts, article.posts.size, article.posts.size),
        pluginString(Strings.article_read_time, article.readingMinutes()),
    ).joinToString(" · ")
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = post.authorName) { app.openProfile(post.handle) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        PluginAvatar(post.avatarUrl, post.authorName, post.handle, 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            AuthorLine(post.authorName, post.handle, "", verified = post.isVerified)
            Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** One post of the article: what it says (translated when requested) and carries, nothing about it. */
@Composable
private fun ArticlePart(app: ThreadsApp, post: ThreadsPost) {
    val translation = rememberThreadsTranslation(app, post)
    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
        ThreadsCaptionText(app, translation.applied(post), Modifier, style = ArticleStyle, selectable = true)
        if (translation.state?.status == TranslationStatus.FAILED) {
            TranslationLine(translation, focal = false)
        }
        post.facts.attachment?.let { TextAttachmentBlock(app, post, it, focal = true, Modifier.partGap()) }
        ThreadsSongCard(app, post, focal = true, Modifier.partGap())
        post.facts.poll?.let { ThreadsPollView(it, Modifier.partGap()) }
        ThreadsPostMedia(app, post, Modifier.partGap(), opens = false)
        post.linkCard?.let { ThreadsLink(app, post, it, Modifier.partGap(), opens = false) }
        post.quoted?.let { ThreadsQuote(app, it, Modifier.partGap()) }
    }
}
