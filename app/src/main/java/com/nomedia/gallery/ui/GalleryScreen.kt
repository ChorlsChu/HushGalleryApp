package com.nomedia.gallery.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.unit.dp
import com.nomedia.gallery.data.GalleryAlbum
import java.io.File

@Composable
fun GalleryAlbumsContent(
    albums: List<GalleryAlbum>,
    scanning: Boolean,
    onPick: (GalleryAlbum) -> Unit,
    onBrowseFolders: () -> Unit,
) {
    when {
        scanning && albums.isEmpty() -> LoadingState()
        albums.isEmpty() -> EmptyState(
            title = "No albums to hide",
            body = "Every album with photos or videos is already hidden. You can also browse folders directly.",
            actionLabel = "Browse folders",
            onAction = onBrowseFolders,
        )
        else -> LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    "Tap an album to hide it from Samsung Gallery and other media apps.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(albums, key = { it.path }) { album ->
                GalleryAlbumCard(album = album, onClick = { onPick(album) })
            }
        }
    }
}

@Composable
private fun GalleryAlbumCard(album: GalleryAlbum, onClick: () -> Unit) {
    Column(Modifier.clickable(onClick = onClick)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF1C1C1E)),
        ) {
            GalleryThumb(uri = album.coverUri, isVideo = album.coverIsVideo, modifier = Modifier.fillMaxSize())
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
        }
        Text(
            album.name,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 8.dp),
            maxLines = 1,
        )
        val parent = File(album.path).parentFile?.name
        Text(
            if (parent.isNullOrBlank()) "${album.count} items" else "$parent · ${album.count} items",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
