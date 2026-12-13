package com.aimdi.xtanative.ui.media

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.aimdi.xtanative.core.x.model.PhotoSize
import com.aimdi.xtanative.core.x.model.photoUrl
import com.aimdi.xtanative.ui.common.rememberPicture

/** One smaller rendition at most. Only an explicit retry can start the same request again. */
internal class PhotoLoad(private val primary: String) {
    var url by mutableStateOf(primary)
        private set
    var failed by mutableStateOf(false)
        private set
    var attempt by mutableIntStateOf(0)
        private set

    fun onError(smaller: String?) {
        if (url == primary && !smaller.isNullOrBlank() && smaller != primary) {
            url = smaller
        } else {
            failed = true
        }
    }

    fun retry() {
        attempt++
        url = primary
        failed = false
    }
}

/** A grid or post thumbnail. Only tiles can fall back to X's cropped square. */
@Composable
internal fun BoxScope.MediaThumbnail(url: String, size: PhotoSize, scale: ContentScale, photo: Boolean) {
    val load = remember(url) { PhotoLoad(url) }
    AsyncImage(
        model = rememberPicture(load.url),
        contentDescription = null,
        contentScale = scale,
        onError = {
            val smaller = if (size > PhotoSize.SMALL) PhotoSize.SMALL else PhotoSize.THUMB
            load.onError(photoUrl(url, smaller))
        },
        modifier = Modifier.fillMaxSize(),
    )
    if (load.failed && photo) {
        Icon(ReaderIcons.BrokenImage, null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.align(Alignment.Center).size(28.dp))
    }
}
