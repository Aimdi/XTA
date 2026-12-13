package com.aimdi.xtanative.networks.ente

import com.aimdi.xtanative.core.x.model.XMedia
import com.aimdi.xtanative.core.x.model.XVideoVariant
import kotlin.test.Test
import kotlin.test.assertEquals

class EnteMediaTest {
    private val photo = XMedia(XMedia.Kind.PHOTO, "https://pbs.twimg.com/media/AbC123.jpg", null, null)
    private val otherPhoto = XMedia(XMedia.Kind.PHOTO, "https://cdn.example.org/pic.png?size=large", null, null)
    private val video = XMedia(
        XMedia.Kind.VIDEO,
        "https://pbs.twimg.com/ext_tw_video_thumb/1/img/poster.jpg",
        null,
        null,
        variants = listOf(
            XVideoVariant("https://video.twimg.com/v/low.mp4", 432_000, "video/mp4"),
            XVideoVariant("https://video.twimg.com/v/playlist.m3u8", null, "application/x-mpegURL"),
            XVideoVariant("https://video.twimg.com/v/high.mp4", 2_176_000, "video/mp4"),
        ),
    )

    @Test
    fun selectsOrigForTwitterPhotosAndBestMp4VariantForVideos() {
        val picked = enteUploadableMedia(listOf(photo, otherPhoto, video), includeVideos = true)
        assertEquals(
            listOf(
                EnteUploadableMedia("https://pbs.twimg.com/media/AbC123.jpg:orig", "https://pbs.twimg.com/media/AbC123.jpg", "AbC123.jpg", false),
                EnteUploadableMedia("https://cdn.example.org/pic.png?size=large", "https://cdn.example.org/pic.png?size=large", "pic.png", false),
                EnteUploadableMedia("https://video.twimg.com/v/high.mp4", "https://pbs.twimg.com/ext_tw_video_thumb/1/img/poster.jpg", "high.mp4", true),
            ),
            picked,
        )
    }

    @Test
    fun omitsVideosAndGifsWhenIncludeVideosIsOff() {
        val picked = enteUploadableMedia(listOf(photo, video), includeVideos = false)
        assertEquals(1, picked.size)
        assertEquals("AbC123.jpg", picked.single().fileName)
    }
}
