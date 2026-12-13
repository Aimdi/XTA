package com.aimdi.xtanative.networks.ente

import com.aimdi.xtanative.core.x.model.XMedia
import com.aimdi.xtanative.core.x.model.XVideoVariant
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * One file of a post to send to Ente Photos: [url] carries the original, and
 * [id] stays the same across saves whichever variant won, so the device upload
 * log recognizes files already sent.
 */
data class EnteUploadableMedia(val url: String, val id: String, val fileName: String, val isVideo: Boolean)

/**
 * The photos and videos of [media] at the best quality available, in order.
 * GIFs arrive as MP4 videos, so they are omitted together with videos when
 * [includeVideos] is off.
 */
fun enteUploadableMedia(media: List<XMedia>, includeVideos: Boolean = true): List<EnteUploadableMedia> = media.mapNotNull {
    when (it.kind) {
        XMedia.Kind.PHOTO -> photo(it)
        XMedia.Kind.VIDEO, XMedia.Kind.GIF -> if (includeVideos) video(it) else null
    }
}

private fun photo(media: XMedia): EnteUploadableMedia? {
    val url = media.url.ifEmpty { return null }
    return EnteUploadableMedia(
        url = if (url.toHttpUrlOrNull()?.host == "pbs.twimg.com") "$url:orig" else url,
        id = url,
        fileName = fileNameOf(url, fallback = "photo.jpg"),
        isVideo = false,
    )
}

private fun video(media: XMedia): EnteUploadableMedia? {
    val url = bestVariant(media.variants)?.url ?: return null
    return EnteUploadableMedia(
        url = url,
        id = media.url.ifEmpty { url },
        fileName = fileNameOf(url, fallback = "video.mp4"),
        isVideo = true,
    )
}

private fun bestVariant(variants: List<XVideoVariant>): XVideoVariant? =
    variants.filter { it.contentType == "video/mp4" && it.url.isNotEmpty() && it.bitrate != null }.maxByOrNull { it.bitrate ?: 0 }

private fun fileNameOf(url: String, fallback: String) =
    url.substringBefore('?').substringAfterLast('/').substringBefore(':').ifEmpty { fallback }
