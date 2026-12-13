package com.aimdi.xtanative.core.x.model

/** The sizes pbs.twimg.com serves a photo at, smallest first. */
enum class PhotoSize(val param: String) { THUMB("thumb"), SMALL("small"), MEDIUM("medium"), LARGE("large"), ORIGINAL("orig") }

/**
 * [url] at [size]: `https://pbs.twimg.com/media/ID.jpg` becomes
 * `https://pbs.twimg.com/media/ID?format=jpg&name=medium`, so a feed row does
 * not download the 4K original. X also sends pictures with the format in
 * the query and video posters with extra parameters. Replace only the size.
 */
fun photoUrl(url: String, size: PhotoSize): String {
    if (!url.startsWith("https://pbs.twimg.com/")) return url
    val address = url.substringBefore('#')
    val path = address.substringBefore('?')
    val dot = path.lastIndexOf('.')
    val extension = dot > path.lastIndexOf('/')
    val query = address.substringAfter('?', "")
    return buildString {
        append(if (extension) path.substring(0, dot) else path)
        append('?')
        // Older addresses end in e.g. ".jpg:large".
        if (extension) append("format=").append(path.substring(dot + 1).substringBefore(':')).append('&')
        if (query.isNotEmpty()) {
            for (part in query.split('&')) {
                if (part.isEmpty() || part.startsWith("name=") || (extension && part.startsWith("format="))) continue
                append(part).append('&')
            }
        }
        append("name=").append(size.param)
        if (address.length < url.length) append(url, address.length, url.length)
    }
}

/** The MP4 a phone plays well: the best at most [maxBitrate], else the lightest there is. */
fun XMedia.playableUrl(maxBitrate: Int = 2_500_000): String? {
    val mp4s = mp4s
    return (mp4s.firstOrNull { (it.bitrate ?: 0) <= maxBitrate } ?: mp4s.lastOrNull())?.url
        ?: variants.firstOrNull()?.url
}
