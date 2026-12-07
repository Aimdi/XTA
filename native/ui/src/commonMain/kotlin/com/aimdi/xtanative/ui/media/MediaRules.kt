package com.aimdi.xtanative.ui.media

import com.aimdi.xtanative.core.x.model.PhotoSize
import com.aimdi.xtanative.core.x.model.XMedia
import com.aimdi.xtanative.core.x.model.XPost
import com.aimdi.xtanative.core.x.model.photoUrl
import com.aimdi.xtanative.store.settings.MediaQuality
import java.util.Locale

/** One MP4 a video can play at, as the quality sheet lists it: `720p`. */
data class VideoQuality(val url: String, val label: String)

/**
 * What a key does to a video full screen on the desktop ([VideoKeys]). The
 * JUMP keys go to [tenths] tenths of the way through it (0 to 9).
 */
enum class VideoKey(val tenths: Int = -1) {
    LEAVE, PLAY_PAUSE, BACK, FORWARD, MUTE, RESTART, FULLSCREEN, SLOWER, FASTER, END,
    JUMP_0(0), JUMP_1(1), JUMP_2(2), JUMP_3(3), JUMP_4(4), JUMP_5(5), JUMP_6(6), JUMP_7(7), JUMP_8(8), JUMP_9(9),
    NONE,
}

/**
 * A video full screen's keys, as a desktop's players have them: Esc
 * leaves, Space plays or pauses, ← and → skip back and on
 * [VideoRules.SEEK_SECONDS], as a double tap on either half does. The
 * letters of the web's video players do the same ([letter]): k plays or
 * pauses, j and l skip, m mutes or unmutes, f leaves full screen; Home
 * starts it over and End goes to its end. The characters typed ([typed], so
 * on any layout): < and > play it slower or faster, a step of
 * [VideoRules.SPEEDS] at a time, and 0 to 9 jump to 0 % to 90 % of it. With
 * Ctrl or Alt held they are the window's, not the video's.
 */
object VideoKeys {
    /** [back] is going back the desktop's way, Alt+← or the Back key, which leaves the video as Esc does. */
    fun of(
        escape: Boolean,
        space: Boolean,
        left: Boolean,
        right: Boolean,
        modified: Boolean,
        back: Boolean = false,
        letter: Char? = null,
        home: Boolean = false,
        end: Boolean = false,
        typed: Char? = null,
    ): VideoKey = when {
        escape || back -> VideoKey.LEAVE
        modified -> VideoKey.NONE
        letter == 'f' -> VideoKey.LEAVE
        space || letter == 'k' -> VideoKey.PLAY_PAUSE
        left || letter == 'j' -> VideoKey.BACK
        right || letter == 'l' -> VideoKey.FORWARD
        letter == 'm' -> VideoKey.MUTE
        home -> VideoKey.RESTART
        end -> VideoKey.END
        typed == '<' -> VideoKey.SLOWER
        typed == '>' -> VideoKey.FASTER
        typed != null && typed in '0'..'9' -> VideoKey.entries.first { it.tenths == typed - '0' }
        else -> VideoKey.NONE
    }

    /**
     * A video's keys on the media viewer's page, where ← → and Home and End
     * are the viewer's (its pages): Space and k play or pause, j and l skip,
     * m mutes, f goes full screen ([VideoKey.FULLSCREEN]), < and > change
     * the speed and 0 to 9 jump ([typed]); with Ctrl or Alt held none is the
     * video's.
     */
    fun onViewerPage(space: Boolean, letter: Char?, modified: Boolean, typed: Char? = null): VideoKey = when {
        modified -> VideoKey.NONE
        letter == 'f' -> VideoKey.FULLSCREEN
        else -> of(escape = false, space = space, left = false, right = false, modified = false, letter = letter, typed = typed)
    }
}

/** What a key does to the media viewer on the desktop ([ViewerKeys]). */
enum class ViewerKey { PREVIOUS, NEXT, FIRST, LAST, CLOSE, COPY, SAVE_AS, MENU, ZOOM_IN, ZOOM_OUT, ZOOM_RESET, PAN_LEFT, PAN_RIGHT, PAN_UP, PAN_DOWN, NONE }

/**
 * The media viewer's keys: ← and → turn its pages, Esc closes it, and going
 * back the desktop's way ([back]: Alt+← or the Back key) closes it too, as it
 * goes back from any screen; with Ctrl or Alt held the arrows are not the
 * viewer's. Ctrl+C copies the picture shown and Ctrl+S saves it where the
 * reader picks ([copy], [saveAs]), where the platform can; Ctrl+W
 * ([closeKey]) closes it, as a desktop app closes what it shows. + and -
 * zoom the photo shown in and out, and 0 shows it whole again, as a
 * desktop's photo viewers do, with Ctrl held too ([zoom]). While the photo
 * is zoomed in ([zoomed]) the arrows move about it instead of turning the
 * page; Home and End go to the first page and the last. The Menu key and
 * Shift+F10 ([menu]) open the file menu a right-click opens.
 */
object ViewerKeys {
    fun of(
        escape: Boolean,
        left: Boolean,
        right: Boolean,
        back: Boolean,
        modified: Boolean,
        copy: Boolean = false,
        saveAs: Boolean = false,
        closeKey: Boolean = false,
        zoom: ViewerKey = ViewerKey.NONE,
        up: Boolean = false,
        down: Boolean = false,
        home: Boolean = false,
        end: Boolean = false,
        zoomed: Boolean = false,
        menu: Boolean = false,
    ): ViewerKey = when {
        escape || back || closeKey -> ViewerKey.CLOSE
        copy -> ViewerKey.COPY
        saveAs -> ViewerKey.SAVE_AS
        menu && !modified -> ViewerKey.MENU
        zoom in ZOOM_KEYS -> zoom
        modified -> ViewerKey.NONE
        zoomed && (left || right || up || down) -> when {
            left -> ViewerKey.PAN_LEFT
            right -> ViewerKey.PAN_RIGHT
            up -> ViewerKey.PAN_UP
            else -> ViewerKey.PAN_DOWN
        }
        left -> ViewerKey.PREVIOUS
        right -> ViewerKey.NEXT
        home -> ViewerKey.FIRST
        end -> ViewerKey.LAST
        else -> ViewerKey.NONE
    }

    /**
     * How many pages ← ([ViewerKey.PREVIOUS]) and → ([ViewerKey.NEXT]) turn:
     * back and on, the other way round in a [rtl] language, whose pages run
     * from right to left; 0 for any other key.
     */
    fun turnBy(key: ViewerKey, rtl: Boolean): Int = when (key) {
        ViewerKey.PREVIOUS -> if (rtl) 1 else -1
        ViewerKey.NEXT -> if (rtl) -1 else 1
        else -> 0
    }

    private val ZOOM_KEYS = setOf(ViewerKey.ZOOM_IN, ViewerKey.ZOOM_OUT, ViewerKey.ZOOM_RESET)
}

/** What Tab does in a video full screen ([VideoRules.fullscreenTab]). */
enum class FullscreenTab { SHOW, ENTER, MOVE }

/** What the full-screen viewer shows around the page: its bar, and a described picture's ALT. */
object ViewerChrome {
    /**
     * Whether the viewer's bar and the ALT badge are up. A tap on a photo
     * hides them ([hidden]) and another brings them back; they stay up on a
     * page that is not a [photo], whose taps are its video controls', and
     * while a [screenReader] is on, which could not find a bar that left.
     */
    fun shown(hidden: Boolean, photo: Boolean, screenReader: Boolean): Boolean = !hidden || !photo || screenReader

    /** The description the ALT badge of a page shows: a [photo]'s [alt] that says something, while the bar is [shown]. */
    fun alt(alt: String?, photo: Boolean, shown: Boolean): String? = alt?.trim()?.takeIf { it.isNotEmpty() && photo && shown }
}

/** The rules of the media viewer's videos (_video.dart, _video_controls.dart, video_quality.dart). */
object VideoRules {
    /** Seconds a double tap on either half of a video skips. */
    const val SEEK_SECONDS = 10

    /** The playback speeds offered, slowest first; the sheet lists them fastest first. */
    val SPEEDS = listOf(0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 1.75, 2.0)

    /** The speed a step slower than [speed] among [SPEEDS] (< on the desktop); the slowest stays. */
    fun slower(speed: Double): Double = SPEEDS.lastOrNull { it < speed - 0.01 } ?: SPEEDS.first()

    /** The speed a step faster than [speed] among [SPEEDS] (> on the desktop); the fastest stays. */
    fun faster(speed: Double): Double = SPEEDS.firstOrNull { it > speed + 0.01 } ?: SPEEDS.last()

    /** The place [tenths] tenths of the way through a video of [durationMs] (0 to 9 on the desktop). */
    fun jumpTarget(tenths: Int, durationMs: Long): Long = durationMs.coerceAtLeast(0) * tenths.coerceIn(0, 10) / 10

    /** The speed a video plays at while a finger is held on it. */
    const val HOLD_SPEED = 2.0

    /**
     * The speed a press held on a video plays it at until it is let go,
     * [HOLD_SPEED]; null where holding does nothing: a mouse's press (which
     * has < and > for it, and drags), a [live] stream or one with no length
     * to run ahead in, a video that is not [playing], and one as fast already.
     */
    fun holdSpeed(touch: Boolean, playing: Boolean, live: Boolean, durationMs: Long, speed: Double): Double? =
        HOLD_SPEED.takeIf { touch && playing && !live && durationMs > 0 && speed < HOLD_SPEED - 0.01 }

    /** How long the controls stay after the last touch. */
    const val CONTROLS_SHOWN_MS = 3_000L

    /**
     * Whether shown controls ([visible]) hide by themselves after
     * [CONTROLS_SHOWN_MS]: not while a menu of theirs is open ([sheetOpen]),
     * nor while the keyboard has moved the focus onto one of them
     * ([keyFocused]), which would leave with them and take the keys along.
     */
    fun controlsHide(visible: Boolean, sheetOpen: Boolean, keyFocused: Boolean): Boolean = visible && !sheetOpen && !keyFocused

    /**
     * What Tab does in a video full screen: with its controls hidden it
     * shows them first ([FullscreenTab.SHOW]); on full screen's own focus,
     * which shows nothing, it goes to the first control, or with Shift the
     * last ([FullscreenTab.ENTER]); on a control, to the next one, wrapping
     * round at the ends inside full screen, never to the page under it
     * ([FullscreenTab.MOVE]).
     */
    fun fullscreenTab(controlsShown: Boolean, onControl: Boolean): FullscreenTab = when {
        !controlsShown -> FullscreenTab.SHOW
        !onControl -> FullscreenTab.ENTER
        else -> FullscreenTab.MOVE
    }

    /** The progressive MP4s, highest bitrate first: X's HLS playlist plays poorly, and cannot be saved as a file. */
    fun qualities(media: XMedia): List<VideoQuality> =
        media.mp4s.filter { it.bitrate != null }.map { VideoQuality(it.url, label(it.url, it.bitrate)) }

    /** A variant's name: the height in its address (`…/1280x720/…` is `720p`), else its bitrate, else a dash. */
    fun label(url: String, bitrate: Int?): String {
        resolution.find(url)?.let { return it.groupValues[2] + "p" }
        if (bitrate != null) return String.format(Locale.ROOT, "%.1f Mbps", bitrate / 1_000_000.0)
        return "—"
    }

    private val resolution = Regex("/(\\d+)x(\\d+)/")

    /** What a player streams with no quality to pick from: the best MP4, else X's first variant (a live playlist). */
    fun streamUrl(media: XMedia): String? = qualities(media).firstOrNull()?.url ?: media.variants.firstOrNull()?.url

    /**
     * The variant the video-quality setting picks among [qualities] (highest
     * first); [fallback] when there are none. Medium takes the upper middle:
     * 720p of X's 1080/720/540/320, the better of two, not the lowest.
     */
    fun defaultUrl(qualities: List<VideoQuality>, fallback: String?, quality: MediaQuality): String? {
        if (qualities.isEmpty()) return fallback
        val index = when (quality) {
            MediaQuality.THUMB -> qualities.size - 1
            MediaQuality.SMALL -> qualities.size * 3 / 4
            MediaQuality.MEDIUM -> (qualities.size - 1) / 2
            MediaQuality.LARGE -> 0
        }
        return qualities[index.coerceIn(0, qualities.size - 1)].url
    }

    /** The place [deltaMs] away from [positionMs], kept within the video. */
    fun seekTarget(positionMs: Long, deltaMs: Long, durationMs: Long): Long = (positionMs + deltaMs).coerceIn(0, durationMs.coerceAtLeast(0))

    /** "1:05", or "1:02:05" past an hour, as the controls write a time. */
    fun timeText(ms: Long): String {
        val seconds = ms.coerceAtLeast(0) / 1000
        val h = seconds / 3600
        val m = seconds % 3600 / 60
        val s = seconds % 60
        return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%d:%02d", m, s)
    }

    /** A speed as the sheet writes it beside its "x": 0.25, 1.0, 1.75. */
    fun speedText(speed: Double): String = speed.toString()

    /** The share of the video [ms] stands for, 0 to 1. */
    fun fraction(ms: Long, durationMs: Long): Float = if (durationMs <= 0) 0f else (ms.toFloat() / durationMs).coerceIn(0f, 1f)

    /** kVideoCreationSettleDelay: how long a tile stays in view before it plays by itself, so a fling plays nothing it sweeps past. */
    const val SETTLE_MS = 250L

    /** How long a playing tile may be mostly out of view before it pauses. */
    const val UNSEEN_PAUSE_MS = 100L

    /** Whether a tile [height] tall of which [visibleHeight] is on screen is seen: half of it at least, as XTA's tiles count. */
    fun mostlySeen(visibleHeight: Float, height: Int): Boolean = height > 0 && visibleHeight >= height / 2f

    /** How much of a tile must be on screen before it plays by itself, as X's feed starts a video. */
    const val SEEN_SHARE = 0.6f

    /**
     * The share of a tile [width] x [height] that is on screen, of which
     * [visibleWidth] x [visibleHeight] is: a tile in a row of media scrolled
     * sideways counts as little as one scrolled off the top. 0 to 1.
     */
    fun seenShare(visibleWidth: Float, visibleHeight: Float, width: Int, height: Int): Float =
        if (width <= 0 || height <= 0) 0f else (visibleWidth.coerceIn(0f, width.toFloat()) * visibleHeight.coerceIn(0f, height.toFloat()) / (width.toFloat() * height)).coerceIn(0f, 1f)

    /** [share] in steps of a twentieth, rounded down: a tile is drawn again as it crosses a step, not on every pixel of a scroll. */
    fun shareStep(share: Float): Float = kotlin.math.floor(share.coerceIn(0f, 1f) * 20f) / 20f

    /**
     * Whether a video starts without a tap: only while it autoplays, and once
     * [share] of it ([SEEN_SHARE] at least) is on screen; in a feed, whose
     * tiles take turns at one player ([shared]), only the tile the feed has
     * [chosen] ([MostSeen]).
     */
    fun startsByItself(autoplay: Boolean, share: Float, chosen: Boolean, shared: Boolean): Boolean =
        autoplay && if (shared) chosen else share >= SEEN_SHARE

    /**
     * Whether videos play by themselves: Settings › Media's Autoplay videos
     * ([setting]), unless motion is reduced or data is saved
     * ([DataSaving.savesData]), as X holds its autoplay back then.
     */
    fun autoplays(setting: Boolean, reducedMotion: Boolean, dataSaver: Boolean): Boolean = setting && !reducedMotion && !dataSaver

    /**
     * The time a tile's corner shows: what is left of the video while it
     * plays in the tile ([state], once it knows its length), else its whole
     * length ([durationMs], what the post says); null when neither is known.
     */
    fun cornerTimeMs(state: VideoState?, durationMs: Long?): Long? = when {
        state != null && state.durationMs > 0 -> (state.durationMs - state.positionMs).coerceAtLeast(0)
        durationMs != null && durationMs > 0 -> durationMs
        else -> null
    }

    /** Whether a tile's corner carries the small ▶: nothing plays it by itself and it is not playing in the tile, so a tap is what starts it. */
    fun cornerPlay(autoplays: Boolean, holding: Boolean): Boolean = !autoplays && !holding

    /** Whether a GIF loops: while it is seen, whatever Autoplay says, and in a feed while it is the tile chosen; off screen it holds no player. */
    fun gifLoops(share: Float, chosen: Boolean, shared: Boolean): Boolean = if (shared) chosen else share >= SEEN_SHARE

    /**
     * Whether a video stops when the app is left: unless Background play
     * lets it go on, and only one that is [heard] has anything to go on with.
     */
    fun pausesWhenLeft(backgroundPlay: Boolean, heard: Boolean): Boolean = !(backgroundPlay && heard)

    /** Whether a video of [aspectRatio] turns the screen upright when full screen, as video_fullscreen.dart's orientation does. */
    fun portrait(aspectRatio: Float): Boolean = aspectRatio < 1f

    /**
     * The picture-in-picture window's shape for [aspectRatio], in thousandths:
     * within the 1:2.39 to 2.39:1 Android allows (MainActivity.kt's
     * enterPictureInPicture), 16:9 for a shape that is not one.
     */
    fun pictureInPictureRatio(aspectRatio: Float): Int {
        val ratio = if (aspectRatio.isFinite() && aspectRatio > 0f) aspectRatio.toDouble() else 16.0 / 9.0
        return (ratio.coerceIn(0.42, 2.39) * 1000).toInt()
    }
}

/** What the media viewer saves: the file, and the name it is saved under. */
data class MediaSave(val url: String, val fileName: String, val kind: XMedia.Kind, val postId: String)

/** Saves a picture or a video; the downloads give the viewer one. */
fun interface MediaSaver {
    fun save(save: MediaSave)
}

/** A page of the viewer: [media], the [index]th of post [postId] by [username], whose name a saved file takes. */
data class ViewerPage(val media: XMedia, val postId: String, val username: String, val index: Int)

/**
 * What the viewer pages through: [pages], each knowing its post, so a
 * grid's viewer pages across posts (TweetMediaView.entries). [asIs] shows
 * and saves each picture at its own address, as XTA's viewer does one that
 * is no post's (a profile's banner or face, a poll's pictures: tweetMedia
 * false), not at X's sizes.
 */
data class ViewerMedia(val pages: List<ViewerPage>, val asIs: Boolean = false) {
    val items: List<XMedia> get() = pages.map { it.media }

    /** The address [media] is shown at: its own, or at [size]. */
    fun shownUrl(media: XMedia, size: PhotoSize): String = if (asIs) media.url else photoUrl(media.url, size)

    /** [media]'s smaller sizes than [size] a tile may have left in memory ([PhotoFit.held]); none for pictures shown as they are. */
    fun heldUrls(media: XMedia, size: PhotoSize): List<String> = if (asIs) emptyList() else PhotoFit.held(size).map { photoUrl(media.url, it) }

    /** What a download of [page] saves, [playingUrl] being the variant a video plays; null when there is nothing to save. */
    fun save(page: ViewerPage, playingUrl: String? = null): MediaSave? = if (asIs) {
        MediaSave(page.media.url, MediaFiles.fileName(page.username, page.media.url), page.media.kind, page.postId)
    } else {
        MediaFiles.save(page.media, page.postId, page.username, playingUrl)
    }

    companion object {
        /** [post]'s media, by its author; nothing while the post is not known. */
        fun of(post: XPost?, postId: String) = of(post?.media.orEmpty(), post?.author?.screenName.orEmpty(), postId)

        /** [media] of post [postId] by [username], in its order. */
        fun of(media: List<XMedia>, username: String, postId: String) = ViewerMedia(media.mapIndexed { index, item -> ViewerPage(item, postId, username, index) })

        /** The one picture at [url], as it is, saved under [username]'s name. */
        fun image(url: String, username: String) = images(listOf(url), username)

        /** The pictures at [urls], as they are, saved under [username]'s name: no post's media at X's sizes. */
        fun images(urls: List<String>, username: String, postId: String = "") =
            ViewerMedia(urls.mapIndexed { index, url -> ViewerPage(XMedia(XMedia.Kind.PHOTO, url, null, null), postId, username, index) }, asIs = true)
    }
}

/**
 * When the app spends less data. Android's Data Saver has always held
 * autoplay back; Settings › Media's "Save data on mobile networks" does the
 * same on a metered network (mobile data, a metered hotspot), and there also
 * keeps pictures small and GIFs still.
 */
object DataSaving {
    /** The largest size a photo loads at while data is saved: the image quality the settings call Medium. */
    val PHOTO_CAP = PhotoSize.SMALL

    /** Whether the reader's own switch saves data now: only while it is on ([setting]) and the network is [metered]. */
    fun onMeteredNetwork(setting: Boolean, metered: Boolean): Boolean = setting && metered

    /** Whether videos wait for a tap: under Android's Data Saver ([systemDataSaver]), or the reader's switch on a metered network ([onMeteredNetwork]). */
    fun savesData(systemDataSaver: Boolean, onMeteredNetwork: Boolean): Boolean = systemDataSaver || onMeteredNetwork

    /** The size a photo loads at: [size], the reader's image quality, but no larger than [PHOTO_CAP] while [onMeteredNetwork]. */
    fun photoSize(size: PhotoSize, onMeteredNetwork: Boolean): PhotoSize = if (onMeteredNetwork && size > PHOTO_CAP) PHOTO_CAP else size
}

/** Which file of a post's media the viewer saves and shares (_media.dart). */
object MediaFiles {
    /** The size a post's photos are shown at, in its row and in the viewer, as the image-quality setting says (_media.dart). */
    fun viewerSize(quality: MediaQuality): PhotoSize = when (quality) {
        MediaQuality.THUMB -> PhotoSize.THUMB
        MediaQuality.SMALL -> PhotoSize.SMALL
        MediaQuality.MEDIUM -> PhotoSize.MEDIUM
        MediaQuality.LARGE -> PhotoSize.LARGE
    }

    /**
     * The file a download saves: a photo as posted; a video's or GIF's MP4,
     * the variant [playingUrl] when it is one (the reader keeps the quality
     * they watch), else the best. On X a GIF is a looping MP4, and its media
     * address only the poster. Null when there is no file to save, as for a
     * stream only.
     */
    fun downloadUrl(media: XMedia, playingUrl: String? = null): String? {
        if (media.kind == XMedia.Kind.PHOTO) return photoUrl(media.url, PhotoSize.ORIGINAL)
        val qualities = VideoRules.qualities(media)
        return if (qualities.any { it.url == playingUrl }) playingUrl else qualities.firstOrNull()?.url
    }

    /** `author-name.ext`, as XTA names a saved file: the author, then the last part of the file's address. */
    fun fileName(username: String, url: String): String {
        val path = url.substringBefore('?').substringBefore('#').trimEnd('/')
        val base = path.substringAfterLast('/').ifEmpty { "media" }
        val format = Regex("[?&]format=([A-Za-z0-9]+)").find(url)?.groupValues?.get(1)
        val named = if (format != null && '.' !in base) "$base.$format" else base
        return if (username.isEmpty()) named else "$username-$named"
    }

    /** What a download of [media] in post [postId] by [username] saves; null when there is nothing to save. */
    fun save(media: XMedia, postId: String, username: String, playingUrl: String? = null): MediaSave? {
        val url = downloadUrl(media, playingUrl) ?: return null
        return MediaSave(url, fileName(username, url), media.kind, postId)
    }
}
