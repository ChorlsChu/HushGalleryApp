package com.nomedia.gallery.ui

import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameOption
import coil.request.videoFramePercent
import com.nomedia.gallery.data.MediaItem
import java.io.File

@Composable
fun MediaThumb(
    item: MediaItem,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val context = LocalContext.current
    val request = remember(item.path, item.lastModified, item.isVideo) {
        val cacheKey = "${item.path}@${item.lastModified}"
        ImageRequest.Builder(context)
            .data(File(item.path))
            .memoryCacheKey(cacheKey)
            .diskCacheKey(cacheKey)
            .apply {
                if (item.isVideo) {
                    // A frame a bit into the clip reads better than the opening black frame.
                    videoFramePercent(0.1)
                    videoFrameOption(MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }
            }
            .build()
    }

    Box(modifier = modifier.background(Color(0xFF1C1C1E))) {
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = contentScale,
            modifier = Modifier.fillMaxSize(),
        )
        if (item.isVideo) {
            Icon(
                imageVector = Icons.Filled.PlayCircleFilled,
                contentDescription = "Video",
                tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(36.dp),
            )
        }
    }
}

/** Cover for a gallery album, which MediaStore exposes as a content URI rather than a file. */
@Composable
fun GalleryThumb(
    uri: Uri?,
    isVideo: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val request = remember(uri, isVideo) {
        if (uri == null) {
            null
        } else {
            // One key per cover, without the requested size: resizing the album grid or
            // scrolling back to it then reuses the decoded bitmap instead of decoding again.
            val cacheKey = "$uri@$isVideo"
            ImageRequest.Builder(context)
                .data(uri)
                .memoryCacheKey(cacheKey)
                .diskCacheKey(cacheKey)
                .apply {
                    if (isVideo) {
                        videoFramePercent(0.1)
                        videoFrameOption(MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    }
                }
                .build()
        }
    }

    Box(modifier = modifier.background(Color(0xFF1C1C1E))) {
        if (request != null) {
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
