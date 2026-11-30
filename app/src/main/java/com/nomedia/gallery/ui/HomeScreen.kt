package com.nomedia.gallery.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nomedia.gallery.AppTab
import com.nomedia.gallery.R
import com.nomedia.gallery.data.GalleryAlbum
import com.nomedia.gallery.data.HiddenAlbum
import com.nomedia.gallery.data.Settings
import com.nomedia.gallery.ui.ads.BannerAdSlot
import kotlin.math.roundToInt

/** What the multi-select action button does, so one dialog can serve both tabs. */
private enum class BatchAction { HIDE, UNHIDE }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    tab: AppTab,
    onTabChange: (AppTab) -> Unit,
    hiddenAlbums: List<HiddenAlbum>,
    scanningHidden: Boolean,
    onRefreshHidden: () -> Unit,
    onOpenAlbum: (HiddenAlbum) -> Unit,
    galleryAlbums: List<GalleryAlbum>,
    scanningGallery: Boolean,
    onRefreshGallery: () -> Unit,
    onOpenGalleryAlbum: (GalleryAlbum) -> Unit,
    onBrowseFolders: () -> Unit,
    albumGridDp: Int,
    onAlbumGridDpChange: (Int) -> Unit,
    selectedPaths: Set<String>,
    onToggleSelected: (String) -> Unit,
    onClearSelection: () -> Unit,
    onSetSelected: (Collection<String>) -> Unit,
    onHideSelected: (List<String>) -> Unit,
    onUnhideSelected: (List<String>) -> Unit,
) {
    var sizeDialogOpen by remember { mutableStateOf(false) }
    var confirmAction by remember { mutableStateOf<BatchAction?>(null) }

    // Card size follows the fingers immediately; the settings write waits for the pinch to end,
    // which keeps the gesture at one cheap state change per step instead of a disk write.
    var liveGridDp by remember { mutableIntStateOf(albumGridDp) }
    LaunchedEffect(albumGridDp) { liveGridDp = albumGridDp }

    // The grid eases toward the pinch target instead of jumping a dp at a time, so spreading
    // two fingers grows the cards smoothly and the layout never snaps. Each card also carries a
    // placement animation, so when the row count changes the albums glide over to their new
    // columns instead of teleporting.
    val gridDp by animateIntAsState(
        targetValue = liveGridDp,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "albumGridSize",
    )

    // Closing the size dialog keeps whatever size the slider was dragged to.
    val closeSizeDialog = {
        onAlbumGridDpChange(liveGridDp)
        sizeDialogOpen = false
    }

    val selectionMode = selectedPaths.isNotEmpty()
    val visiblePaths = if (tab == AppTab.HIDDEN) {
        hiddenAlbums.map { it.path }
    } else {
        galleryAlbums.map { it.path }
    }
    val allSelected = visiblePaths.isNotEmpty() && selectedPaths.containsAll(visiblePaths)

    // System back leaves selection mode before it leaves the app.
    BackHandler(enabled = selectionMode, onBack = onClearSelection)

    Scaffold(
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onClearSelection) {
                            Icon(Icons.Filled.Close, contentDescription = "Cancel selection")
                        }
                    },
                    title = { Text("${selectedPaths.size} selected") },
                    actions = {
                        TextButton(
                            onClick = {
                                onSetSelected(if (allSelected) emptyList() else visiblePaths)
                            },
                        ) {
                            Text(if (allSelected) "None" else "All")
                        }
                    },
                )
            } else {
                TopAppBar(
                    title = {
                        Text(
                            if (tab == AppTab.HIDDEN) stringResource(R.string.app_name) else "Gallery",
                        )
                    },
                    actions = {
                        IconButton(onClick = { sizeDialogOpen = true }) {
                            Icon(Icons.Outlined.GridView, contentDescription = "Album size")
                        }
                        if (tab == AppTab.GALLERY) {
                            IconButton(onClick = onBrowseFolders) {
                                Icon(Icons.Outlined.FolderOpen, contentDescription = "Browse folders")
                            }
                        }
                        IconButton(
                            onClick = if (tab == AppTab.HIDDEN) onRefreshHidden else onRefreshGallery,
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Refresh")
                        }
                    },
                )
            }
        },
        bottomBar = {
            if (selectionMode) {
                SelectionBar(
                    count = selectedPaths.size,
                    hiding = tab == AppTab.GALLERY,
                    actionEnabled = selectedPaths.isNotEmpty(),
                    onAction = {
                        confirmAction = if (tab == AppTab.GALLERY) BatchAction.HIDE else BatchAction.UNHIDE
                    },
                )
            } else {
                Column {
                    // Inert until AdConfig.ENABLED is true; lives only on the album lists.
                    BannerAdSlot(Modifier.fillMaxWidth())
                    NavigationBar {
                        NavigationBarItem(
                            selected = tab == AppTab.HIDDEN,
                            onClick = { onTabChange(AppTab.HIDDEN) },
                            icon = { Icon(Icons.Outlined.FolderOff, contentDescription = null) },
                            label = { Text("Hidden") },
                        )
                        NavigationBarItem(
                            selected = tab == AppTab.GALLERY,
                            onClick = { onTabChange(AppTab.GALLERY) },
                            icon = { Icon(Icons.Outlined.PhotoLibrary, contentDescription = null) },
                            label = { Text("Gallery") },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            when (tab) {
                AppTab.HIDDEN -> HiddenAlbumsContent(
                    albums = hiddenAlbums,
                    scanning = scanningHidden,
                    selectionMode = selectionMode,
                    selectedPaths = selectedPaths,
                    onAlbumClick = { album ->
                        if (selectionMode) onToggleSelected(album.path) else onOpenAlbum(album)
                    },
                    onAlbumLongClick = { album -> onToggleSelected(album.path) },
                    onChooseAlbums = { onTabChange(AppTab.GALLERY) },
                    cellMinWidth = gridDp.dp,
                    pinchDp = liveGridDp,
                    onCellMinWidthResize = { liveGridDp = it },
                    onCellMinWidthResizeEnd = { onAlbumGridDpChange(liveGridDp) },
                )

                AppTab.GALLERY -> GalleryAlbumsContent(
                    albums = galleryAlbums,
                    scanning = scanningGallery,
                    selectionMode = selectionMode,
                    selectedPaths = selectedPaths,
                    onAlbumClick = { album ->
                        if (selectionMode) onToggleSelected(album.path) else onOpenGalleryAlbum(album)
                    },
                    onAlbumLongClick = { album -> onToggleSelected(album.path) },
                    onBrowseFolders = onBrowseFolders,
                    cellMinWidth = gridDp.dp,
                    pinchDp = liveGridDp,
                    onCellMinWidthResize = { liveGridDp = it },
                    onCellMinWidthResizeEnd = { onAlbumGridDpChange(liveGridDp) },
                )
            }
        }
    }

    if (sizeDialogOpen) {
        AlertDialog(
            onDismissRequest = closeSizeDialog,
            title = { Text("Album size") },
            text = {
                Column {
                    Text(
                        "You can also pinch the album list with two fingers. Bigger cards show " +
                            "fewer albums at once, and the choice is remembered the next time you " +
                            "open Hush.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Slider(
                        value = liveGridDp.toFloat(),
                        // Only the preview follows the thumb; the size is written once when the
                        // drag ends instead of on every pixel of the slider.
                        onValueChange = { liveGridDp = it.roundToInt() },
                        onValueChangeFinished = { onAlbumGridDpChange(liveGridDp) },
                        valueRange = Settings.MIN_ALBUM_GRID_DP.toFloat()..
                            Settings.MAX_ALBUM_GRID_DP.toFloat(),
                        modifier = Modifier.padding(top = 12.dp),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Smaller", style = MaterialTheme.typography.labelSmall)
                        Text("Bigger", style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = closeSizeDialog) { Text("Done") }
            },
        )
    }

    confirmAction?.let { action -> SelectionActionDialog(action, selectedPaths, onDismiss = {
        confirmAction = null
    }, onConfirm = {
        val paths = selectedPaths.toList()
        confirmAction = null
        when (action) {
            BatchAction.HIDE -> onHideSelected(paths)
            BatchAction.UNHIDE -> onUnhideSelected(paths)
        }
    }) }
}

/** Bottom bar while albums are picked: how many, and the one action that applies to them. */
@Composable
private fun SelectionBar(
    count: Int,
    hiding: Boolean,
    actionEnabled: Boolean,
    onAction: () -> Unit,
) {
    Surface(tonalElevation = 3.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (count == 1) "1 album selected" else "$count albums selected",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            Button(onClick = onAction, enabled = actionEnabled) {
                Icon(
                    if (hiding) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    contentDescription = null,
                )
                Text(
                    if (hiding) "Hide" else "Unhide",
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun SelectionActionDialog(
    action: BatchAction,
    selectedPaths: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val count = selectedPaths.size
    val many = count != 1
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when (action) {
                    BatchAction.HIDE -> if (many) "Hide $count albums?" else "Hide this album?"
                    BatchAction.UNHIDE ->
                        if (many) "Unhide $count folders?" else "Unhide this folder?"
                },
            )
        },
        text = {
            Text(
                when (action) {
                    BatchAction.HIDE ->
                        "Hush adds .nomedia and .HiddenMedia to ${if (many) "each of them" else "it"}, " +
                            "so Samsung Gallery and other media apps stop showing ${if (many) "them" else "it"}. " +
                            "You can unhide ${if (many) "them" else "it"} here anytime."
                    BatchAction.UNHIDE ->
                        "This deletes the .nomedia and .HiddenMedia files so Samsung Gallery and " +
                            "other apps can see ${if (many) "these folders" else "this album"} again."
                },
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(if (action == BatchAction.HIDE) "Hide" else "Unhide")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
