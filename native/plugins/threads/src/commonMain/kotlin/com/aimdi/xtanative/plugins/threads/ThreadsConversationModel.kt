package com.aimdi.xtanative.plugins.threads

import com.aimdi.xtanative.networks.threads.ThreadsConversation
import com.aimdi.xtanative.networks.threads.ThreadsPost
import com.aimdi.xtanative.ui.plugins.Fetch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * One conversation as it has been read, and what it showed when it was
 * last read, kept on the device, until then; each read is kept for the next
 * time it opens.
 */
internal class ThreadsConversationModel(app: ThreadsApp, url: String, seed: ThreadsPost, scope: CoroutineScope) {
    val kept = MutableStateFlow<ThreadsConversation?>(null)
    val fetch = Fetch(scope, ThreadsConversation.seed(seed)) { force ->
        app.ready()
        app.reader.conversation(seed, force).also { if (it.loaded) app.keepConversation(url, it) }
    }

    init {
        scope.launch { kept.value = app.keptConversation(url)?.value }
    }
}

/** Which conversation the screen shows while its page is read. */
internal object ThreadsConversationView {
    /** The page as read; until then what was kept of it last time; else the tapped card (or the link's stub) alone. */
    fun shown(read: ThreadsConversation?, kept: ThreadsConversation?, seed: ThreadsPost): ThreadsConversation = when {
        read?.loaded == true -> read
        kept != null -> kept
        else -> read ?: ThreadsConversation.seed(seed)
    }

    /**
     * [conversation] without what the reader muted or hid on this device
     * ([ThreadsFeedOptions.replies]): among its replies and the posts Threads
     * suggests beside it. The post that was opened, what it answers and its
     * author's own thread stay whole: the reader asked for them.
     */
    fun quieted(conversation: ThreadsConversation, options: ThreadsFeedOptions): ThreadsConversation =
        if (!options.hidesSome) conversation else conversation.copy(replies = options.replies(conversation.replies), fromAuthor = options.unhidden(conversation.fromAuthor))
}
