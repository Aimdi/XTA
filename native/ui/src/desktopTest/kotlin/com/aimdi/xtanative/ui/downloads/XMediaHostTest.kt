package com.aimdi.xtanative.ui.downloads

import com.aimdi.xtanative.store.downloads.DownloadEntry
import com.aimdi.xtanative.store.downloads.DownloadStatus
import com.aimdi.xtanative.ui.saved.KeepNotice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class XMediaHostTest {
    @Test
    fun xsOwnHostsAndTheirSubdomainsServeItsMedia() {
        listOf(
            "https://pbs.twimg.com/media/a.jpg",
            "https://video.twimg.com/ext_tw_video/1/a.mp4",
            "https://twimg.com/a.jpg",
            "https://X.com/i/a.jpg",
            "https://api.x.com/a",
            "https://twitter.com/a",
            "https://mobile.twitter.com/a",
        ).forEach { assertTrue(xMedia(it), it) }
    }

    @Test
    fun aHostThatOnlyEndsInTheSameLettersIsNotXs() {
        listOf(
            "https://nottwimg.com/a.jpg",
            "https://evil-twimg.com/a.jpg",
            "https://notx.com/a.jpg",
            "https://mytwitter.com/a",
            "https://twimg.com.example.org/a.jpg",
            "not a url",
        ).forEach { assertFalse(xMedia(it), it) }
    }

    @Test
    fun onlyXsRefusalNamesItsStatus() {
        fun failed(url: String) = DownloadEntry("d", url, "a.jpg", status = DownloadStatus.FAILED).copy(httpStatus = 403)
        assertEquals(KeepNotice.MediaRefused(403), downloadNotice(failed("https://pbs.twimg.com/media/a.jpg"), null))
        assertEquals(KeepNotice.RetryHint, downloadNotice(failed("https://nottwimg.com/a.jpg"), null), "another server's status says nothing of X")
    }
}
