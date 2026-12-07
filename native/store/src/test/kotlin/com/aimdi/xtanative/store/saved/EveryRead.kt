package com.aimdi.xtanative.store.saved

import com.aimdi.xtanative.store.offline.OfflineSaved
import kotlinx.serialization.json.JsonElement

/** Everything a screen, a download, an upload or the offline library reads of a kept post's [content]. */
fun readEveryPart(content: JsonElement?) {
    val about = SavedContent.of(content)
    about.kind
    about.network
    about.source
    about.hasMedia
    about.media
    about.photos
    about.xPost
    about.matches("a")
    SavedSource.entries.forEach(about::from)
    OfflineSaved.media(about)
    OfflineSaved.sensitive(about)
    OfflineSaved.title(about)
    OfflineSaved.source(about)
    OfflineSaved.url(about)
}

/** Every post of [library] read as the screens read it, and its folders in their order. */
fun readEveryPost(library: SavedLibrary) {
    library.posts.forEach { readEveryPart(it.content) }
    SavedLibrary.ordered(library.folders)
    library.folders.forEach { library.countIn(it.id) }
}
