package com.nomedia.gallery.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nomedia.gallery.data.GalleryAlbum
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GalleryAlbumsContent(
    albums: List<GalleryAlbum>,
    scanning: Boolean,
    selectionMode: Boolean,
    selectedPaths: Set<String>,
    onAlbumClick: (GalleryAlbum) -> Unit,
    onAlbumLongClick: (GalleryAlbum) -> Unit,
    onBrowseFolders: () -> Unit,
    cellMinWidth: Dp = 160.dp,
    // Where the pinch stands, which may differ from the animated [cellMinWidth] on screen.
    pinchDp: Int = cellMinWidth.value.roundToInt(),
    onCellMinWidthResize: (Int) -> Unit = {},
    onCellMinWidthResizeEnd: () -> Unit = {},
) {
    val pinch = rememberPinchToResize(
        currentDp = pinchDp,
        onResize = onCellMinWidthResize,
        onResizeEnd = onCellMinWidthResizeEnd,
    )

    when {
        scanning && albums.isEmpty() -> LoadingState()
        albums.isEmpty() -> EmptyState(
            title = "No albums to hide",
            body = "Every album with photos or videos is already hidden. You can also browse folders directly.",
            actionLabel = "Browse folders",
            onAction = onBrowseFolders,
        )
        else -> LazyVerticalGrid(
            columns = GridCells.Adaptive(cellMinWidth),
            modifier = Modifier
                .fillMaxSize()
                .then(pinch),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "Tap an album to look through it here, or touch and hold one to pick several " +
                        "albums and hide them together. Pinch the list with two fingers to resize " +
                        "the cards.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(albums, key = { it.path }, contentType = { "album" }) { album ->
                GalleryAlbumCard(
                    album = album,
                    selectionMode = selectionMode,
                    selected = album.path in selectedPaths,
                    onClick = { onAlbumClick(album) },
                    onLongClick = { onAlbumLongClick(album) },
                    // Same reflow animation as the hidden list: cards glide to their new columns
                    // when the row count changes.
                    modifier = Modifier.animateItem(
                        fadeInSpec = null,
                        placementSpec = tween(220, easing = FastOutSlowInEasing),
                        fadeOutSpec = null,
                    ),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GalleryAlbumCard(
    album: GalleryAlbum,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onLongClick: () -> Unit = {},
) {
    val haptics = LocalHapticFeedback.current
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF1C1C1E)),
        ) {
            GalleryThumb(
                uri = album.coverUri,
                isVideo = album.coverIsVideo,
                modifier = Modifier.fillMaxSize(),
            )
            if (album.coverIsVideo) {
                Icon(
                    Icons.Filled.PlayCircleFilled,
                    contentDescription = "Video",
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(36.dp),
                )
            }
            SelectionOutline(selected, Modifier.fillMaxSize(), RoundedCornerShape(16.dp))
            if (rememberOnRemovableVolume(album.path)) {
                StorageBadge(Modifier.align(Alignment.TopStart).padding(8.dp))
            }
            SelectionMark(selected, selectionMode)
        }
        Text(
            album.name,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 8.dp, start = 2.dp, end = 2.dp),
            maxLines = 1,
        )
        val parent = File(album.path).parentFile?.name
        Text(
            if (parent.isNullOrBlank()) "${album.count} items" else "$parent · ${album.count} items",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 4.dp),
        )
    }
}
