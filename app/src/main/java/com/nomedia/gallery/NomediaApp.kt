package com.nomedia.gallery

import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nomedia.gallery.data.StorageAccess
import com.nomedia.gallery.ui.HomeScreen
import com.nomedia.gallery.ui.HideFolderScreen
import com.nomedia.gallery.ui.MediaGridScreen
import com.nomedia.gallery.ui.PermissionScreen
import com.nomedia.gallery.ui.ViewerScreen
import com.nomedia.gallery.ui.theme.NomediaTheme
import java.io.File

private sealed interface Route {
    data object Permission : Route
    data object Home : Route
    data class Album(val path: String) : Route
    data class Viewer(val path: String, val index: Int) : Route
    data object HidePicker : Route
}

private val RouteSaver: Saver<Route, Any> = mapSaver(
    save = { route ->
        when (route) {
            Route.Permission -> mapOf("type" to "permission")
            Route.Home -> mapOf("type" to "home")
            Route.HidePicker -> mapOf("type" to "picker")
            is Route.Album -> mapOf("type" to "album", "path" to route.path)
            is Route.Viewer -> mapOf("type" to "viewer", "path" to route.path, "index" to route.index)
        }
    },
    restore = { saved ->
        when (saved["type"]) {
            "permission" -> Route.Permission
            "album" -> Route.Album(saved["path"] as String)
            "viewer" -> Route.Viewer(saved["path"] as String, saved["index"] as Int)
            "picker" -> Route.HidePicker
            else -> Route.Home
        }
    },
)

@Composable
fun NomediaApp(viewModel: GalleryViewModel = viewModel()) {
    NomediaTheme {
        val state by viewModel.state.collectAsStateWithLifecycle()
        val context = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current
        var route by rememberSaveable(stateSaver = RouteSaver) { mutableStateOf<Route>(Route.Home) }
        var pendingUnhide by rememberSaveable { mutableStateOf<String?>(null) }
        var pendingHide by rememberSaveable { mutableStateOf<String?>(null) }
        val stateHolder = rememberSaveableStateHolder()

        val effectiveRoute = if (!state.hasAccess) Route.Permission else route
        // Read at resume time, not when the observer is installed.
        val homeVisible by rememberUpdatedState(route == Route.Home)

        val legacyPermissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions(),
        ) {
            viewModel.refreshAccess()
        }

        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    viewModel.refreshAccess()
                    if (homeVisible) viewModel.scanAlbumsIfStale()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        LaunchedEffect(state.hasAccess) {
            route = if (!state.hasAccess) Route.Permission else {
                if (route is Route.Permission) Route.Home else route
            }
        }

        // Refresh only while the home screen is actually on screen, and only when the last
        // scan is older than the refresh interval. The refresh buttons always force a scan.
        LaunchedEffect(route, state.hasAccess, state.tab) {
            if (!state.hasAccess || route != Route.Home) return@LaunchedEffect
            viewModel.scanAlbumsIfStale()
            if (state.tab == AppTab.GALLERY) viewModel.scanGalleryIfStale()
        }

        // If the album behind the current screen disappears (folder unhidden or emptied),
        // fall back to the album list once the scan has settled.
        LaunchedEffect(state.hasAccess, state.scanning, state.albums, route) {
            if (!state.hasAccess || state.scanning) return@LaunchedEffect
            val current = route
            val missing = when (current) {
                is Route.Album -> viewModel.album(current.path) == null
                is Route.Viewer -> viewModel.album(current.path) == null
                else -> false
            }
            if (missing) route = Route.Home
        }

        LaunchedEffect(state.message) {
            val message = state.message ?: return@LaunchedEffect
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            viewModel.consumeMessage()
        }

        // System back: viewer -> album -> home, then the app closes.
        BackHandler(enabled = state.hasAccess && route != Route.Home) {
            when (val current = route) {
                is Route.Viewer -> route = Route.Album(current.path)
                is Route.Album -> route = Route.Home
                Route.HidePicker -> {
                    val pickerPath = state.pickerPath
                    val pickerRoot = state.pickerRoot
                    val parent = pickerPath?.let { File(it).parent }
                    val canGoUp = pickerPath != null &&
                        pickerRoot != null &&
                        pickerPath != pickerRoot &&
                        parent != null
                    if (canGoUp) {
                        viewModel.openPickerPath(parent ?: pickerRoot ?: pickerPath)
                    } else {
                        route = Route.Home
                    }
                }
                Route.Permission, Route.Home -> Unit
            }
        }

        // Keep each screen's saveable state (scroll position etc.) alive while it is
        // off-screen, the way Navigation Compose does. Keyed per target so every album
        // and every folder level remembers its own offset.
        val screenKey = when (val current = effectiveRoute) {
            Route.Home -> "home"
            is Route.Album -> "album:${current.path}"
            Route.HidePicker -> "picker:${state.pickerPath.orEmpty()}"
            else -> null
        }

        val screen: @Composable () -> Unit = {
            when (val current = effectiveRoute) {
                Route.Permission -> PermissionScreen(
                    onGrant = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            context.startActivity(StorageAccess.allFilesSettingsIntent(context))
                        } else {
                            legacyPermissionLauncher.launch(StorageAccess.legacyPermissions())
                        }
                    },
                )

                Route.Home -> HomeScreen(
                    tab = state.tab,
                    onTabChange = viewModel::selectTab,
                    hiddenAlbums = state.albums,
                    scanningHidden = state.scanning,
                    onRefreshHidden = viewModel::scanAlbums,
                    onOpenAlbum = { route = Route.Album(it.path) },
                    galleryAlbums = state.galleryAlbums,
                    scanningGallery = state.galleryScanning,
                    onRefreshGallery = viewModel::loadGalleryAlbums,
                    onPickAlbum = { pendingHide = it.path },
                    onBrowseFolders = {
                        viewModel.openFolderPicker()
                        route = Route.HidePicker
                    },
                )

                is Route.Album -> {
                    val album = viewModel.album(current.path)
                    if (album == null) {
                        RouteLoading()
                    } else {
                        MediaGridScreen(
                            album = album,
                            sortField = state.sortField,
                            sortAscending = state.sortAscending,
                            onSortChange = viewModel::setSort,
                            onBack = { route = Route.Home },
                            onUnhide = { pendingUnhide = album.path },
                            onOpenItem = { route = Route.Viewer(album.path, it) },
                        )
                    }
                }

                is Route.Viewer -> {
                    val album = viewModel.album(current.path)
                    if (album == null) {
                        RouteLoading()
                    } else {
                        ViewerScreen(
                            items = album.items,
                            initialIndex = current.index,
                            onBack = { route = Route.Album(current.path) },
                        )
                    }
                }

                Route.HidePicker -> HideFolderScreen(
                    path = state.pickerPath,
                    root = state.pickerRoot,
                    folders = state.pickerFolders,
                    state = state.pickerState,
                    onBack = { route = Route.Home },
                    onOpen = viewModel::openPickerPath,
                    onHideHere = {
                        viewModel.hideCurrentPickerFolder()
                        viewModel.selectTab(AppTab.HIDDEN)
                        route = Route.Home
                    },
                    onUnhideHere = {
                        state.pickerPath?.let { viewModel.unhideFolder(it, refreshPicker = true) }
                    },
                    onUnhide = { viewModel.unhideFolder(it, refreshPicker = true) },
                    onHide = { viewModel.hideFolder(it) },
                )
            }
        }

        if (screenKey != null) {
            stateHolder.SaveableStateProvider(key = screenKey, content = screen)
        } else {
            screen()
        }

        pendingHide?.let { path ->
            AlertDialog(
                onDismissRequest = { pendingHide = null },
                title = { Text("Hide this album?") },
                text = {
                    Text(
                        "Hush adds .nomedia and .HiddenMedia to ${File(path).name}, so Samsung " +
                            "Gallery and other media apps stop showing it. You can unhide it here " +
                            "anytime.",
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.hideFolder(path)
                        pendingHide = null
                    }) { Text("Hide") }
                },
                dismissButton = {
                    TextButton(onClick = { pendingHide = null }) { Text("Cancel") }
                },
            )
        }

        pendingUnhide?.let { path ->
            AlertDialog(
                onDismissRequest = { pendingUnhide = null },
                title = { Text("Unhide folder?") },
                text = {
                    Text(
                        "This deletes the .nomedia and .HiddenMedia files so Samsung Gallery and " +
                            "other apps can see this album again.",
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.unhideFolder(path)
                        pendingUnhide = null
                    }) { Text("Unhide") }
                },
                dismissButton = {
                    TextButton(onClick = { pendingUnhide = null }) { Text("Cancel") }
                },
            )
        }
    }
}

@Composable
private fun RouteLoading() {
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}
