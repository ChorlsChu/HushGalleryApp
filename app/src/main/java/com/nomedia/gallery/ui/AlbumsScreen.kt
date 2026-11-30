package com.nomedia.gallery.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SdCard
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nomedia.gallery.data.HiddenAlbum
import com.nomedia.gallery.data.TreeAccess
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HiddenAlbumsContent(
    albums: List<HiddenAlbum>,
    scanning: Boolean,
    selectionMode: Boolean,
    selectedPaths: Set<String>,
    onAlbumClick: (HiddenAlbum) -> Unit,
    onAlbumLongClick: (HiddenAlbum) -> Unit,
    onChooseAlbums: () -> Unit,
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
            title = "Nothing hidden yet",
            body = "Choose an album in the Gallery tab and it disappears from Samsung Gallery and other media apps.",
            actionLabel = "Choose albums to hide",
            onAction = onChooseAlbums,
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
            items(albums, key = { it.path }, contentType = { "album" }) { album ->
                AlbumCard(
                    album = album,
                    selectionMode = selectionMode,
                    selected = album.path in selectedPaths,
                    onClick = { onAlbumClick(album) },
                    onLongClick = { onAlbumLongClick(album) },
                    // Rows slide into their new columns when the card size changes, instead of
                    // the whole grid snapping to the new column count.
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

@Composable
fun LoadingState() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
fun EmptyState(
    title: String,
    body: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, bottom = 20.dp),
        )
        Button(onClick = onAction) { Text(actionLabel) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumCard(
    album: HiddenAlbum,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onLongClick: () -> Unit = {},
) {
    val haptics = LocalHapticFeedback.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    // A short buzz is what tells the user selection mode just started.
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp)),
        ) {
            album.cover?.let { cover ->
                MediaThumb(item = cover, modifier = Modifier.fillMaxSize())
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
        Text(
            "${album.items.size} items",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 4.dp),
        )
    }
}

/**
 * True when the folder sits on a removable card rather than internal shared storage.
 *
 * The check walks the storage volumes, so it is remembered per album path instead of running
 * again on every recomposition of a card.
 */
@Composable
fun rememberOnRemovableVolume(path: String): Boolean {
    val context = LocalContext.current
    return remember(path) { TreeAccess.isRemovable(context, File(path)) }
}

/** Small "SD" pill on a cover, so a card album is told apart from an internal one. */
@Composable
fun StorageBadge(modifier: Modifier = Modifier) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(Color.Black.copy(alpha = 0.55f))
            .padding(horizontal = 6.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Filled.SdCard,
            contentDescription = "On an SD card",
            tint = Color.White.copy(alpha = 0.92f),
            modifier = Modifier.size(12.dp),
        )
        Text(
            "SD",
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.92f),
            modifier = Modifier.padding(start = 3.dp),
        )
    }
}

/** Thick accent ring around a ticked card, so the selection reads at a glance. */
@Composable
fun SelectionOutline(
    selected: Boolean,
    modifier: Modifier = Modifier,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(16.dp),
) {
    if (!selected) return
    Box(
        modifier
            .border(3.dp, MaterialTheme.colorScheme.primary, shape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), shape),
    )
}

/** Round tick in the corner of a card while multi-select is on. */
@Composable
fun androidx.compose.foundation.layout.BoxScope.SelectionMark(
    selected: Boolean,
    selectionMode: Boolean,
) {
    if (!selectionMode) return
    val fill = if (selected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.35f)
    Box(
        modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(8.dp)
            .size(26.dp)
            .clip(CircleShape)
            .background(fill)
            .border(2.dp, Color.White.copy(alpha = 0.9f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = "Selected",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
