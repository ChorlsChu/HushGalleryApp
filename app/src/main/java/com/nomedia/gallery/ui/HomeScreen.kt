package com.nomedia.gallery.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.nomedia.gallery.AppTab
import com.nomedia.gallery.R
import com.nomedia.gallery.data.GalleryAlbum
import com.nomedia.gallery.data.HiddenAlbum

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
    onPickAlbum: (GalleryAlbum) -> Unit,
    onBrowseFolders: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(if (tab == AppTab.HIDDEN) stringResource(R.string.app_name) else "Gallery")
                },
                actions = {
                    if (tab == AppTab.GALLERY) {
                        IconButton(onClick = onBrowseFolders) {
                            Icon(Icons.Outlined.FolderOpen, contentDescription = "Browse folders")
                        }
                    }
                    IconButton(onClick = if (tab == AppTab.HIDDEN) onRefreshHidden else onRefreshGallery) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Refresh")
                    }
                },
            )
        },
        bottomBar = {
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
                    onOpenAlbum = onOpenAlbum,
                    onChooseAlbums = { onTabChange(AppTab.GALLERY) },
                )

                AppTab.GALLERY -> GalleryAlbumsContent(
                    albums = galleryAlbums,
                    scanning = scanningGallery,
                    onPick = onPickAlbum,
                    onBrowseFolders = onBrowseFolders,
                )
            }
        }
    }
}
