package com.nomedia.gallery.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFramePercent
import com.nomedia.gallery.data.MediaItem
import com.nomedia.gallery.data.VideoLauncher
import java.io.File

@Composable
fun ViewerScreen(
    items: List<MediaItem>,
    initialIndex: Int,
    onBack: () -> Unit,
) {
    val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { items.size })
    val currentPage = pagerState.currentPage
    var zoomed by remember { mutableStateOf(false) }
    var detailsIndex by remember { mutableStateOf<Int?>(null) }
    val swipeUpThreshold = with(LocalDensity.current) { 72.dp.toPx() }

    LaunchedEffect(currentPage) { zoomed = false }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !zoomed,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val item = items[page]
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(item.path, zoomed) {
                        if (zoomed) return@pointerInput
                        var dragged = 0f
                        detectVerticalDragGestures(
                            onDragStart = { dragged = 0f },
                            onDragEnd = {
                                if (dragged < -swipeUpThreshold) detailsIndex = page
                                dragged = 0f
                            },
                            onDragCancel = { dragged = 0f },
                        ) { _, dragAmount ->
                            dragged += dragAmount
                        }
                    },
            ) {
                if (item.isVideo) {
                    VideoPage(
                        item = item,
                        isCurrent = page == currentPage,
                        paused = detailsIndex != null,
                    )
                } else {
                    ZoomableImage(
                        item = item,
                        onZoomChange = { if (page == currentPage) zoomed = it },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }

        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp),
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
        }
    }

    detailsIndex?.let { index ->
        items.getOrNull(index)?.let { item ->
            MediaDetailsSheet(item = item, onDismiss = { detailsIndex = null })
        }
    }
}

@Composable
private fun VideoPage(item: MediaItem, isCurrent: Boolean, paused: Boolean) {
    Box(Modifier.fillMaxSize()) {
        if (isCurrent) {
            VideoPreview(item = item, playing = !paused)
        } else {
            VideoStill(item = item)
        }
        PlayVideoButton(
            path = item.path,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 40.dp),
        )
    }
}

@Composable
private fun PlayVideoButton(path: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Button(
        onClick = { VideoLauncher.play(context, path) },
        modifier = modifier,
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Black.copy(alpha = 0.65f),
            contentColor = Color.White,
        ),
    ) {
        Icon(Icons.Filled.PlayArrow, contentDescription = null)
        Spacer(Modifier.size(8.dp))
        Text("Play video")
    }
}

/** Silent looping preview of the video that is currently on screen. */
@Composable
private fun VideoPreview(item: MediaItem, playing: Boolean) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> resumed = true
                Lifecycle.Event.ON_PAUSE -> resumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val player = remember(item.path) {
        ExoPlayer.Builder(context).build().apply {
            volume = 0f
            repeatMode = Player.REPEAT_MODE_ONE
            setMediaItem(ExoMediaItem.fromUri(Uri.fromFile(File(item.path))))
            prepare()
        }
    }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    LaunchedEffect(player, playing, resumed) {
        player.playWhenReady = playing && resumed
    }

    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                this.player = player
            }
        },
        update = { it.player = player },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun VideoStill(item: MediaItem) {
    val context = LocalContext.current
    val request = remember(item.path, item.lastModified) {
        val cacheKey = "${item.path}@${item.lastModified}@still"
        ImageRequest.Builder(context)
            .data(File(item.path))
            .memoryCacheKey(cacheKey)
            .diskCacheKey(cacheKey)
            .videoFramePercent(0.1)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize(),
    )
}
