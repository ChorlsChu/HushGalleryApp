package com.nomedia.gallery

import android.app.Activity
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.runtime.remember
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
import com.nomedia.gallery.data.GalleryAlbum
import com.nomedia.gallery.data.HiddenAlbum
import com.nomedia.gallery.data.StorageAccess
import com.nomedia.gallery.data.TreeAccess
import com.nomedia.gallery.ui.HomeScreen
import com.nomedia.gallery.ui.HideFolderScreen
import com.nomedia.gallery.ui.MediaGridScreen
import com.nomedia.gallery.ui.MoveDestination
import com.nomedia.gallery.ui.MoveToDialog
import com.nomedia.gallery.ui.PermissionScreen
import com.nomedia.gallery.ui.ViewerScreen
import com.nomedia.gallery.ui.theme.NomediaTheme
import java.io.File

private sealed interface Route {
    data object Permission : Route
    data object Home : Route
    data class Album(val path: String) : Route
    data class Viewer(val path: String, val index: Int) : Route

    /** An album that other gallery apps can still see, opened to look through its media. */
    data class Browsing(val path: String) : Route
    data class BrowsingViewer(val path: String, val index: Int) : Route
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
            is Route.Browsing -> mapOf("type" to "browsing", "path" to route.path)
            is Route.BrowsingViewer ->
                mapOf("type" to "browsingViewer", "path" to route.path, "index" to route.index)
        }
    },
    restore = { saved ->
        when (saved["type"]) {
            "permission" -> Route.Permission
            "album" -> Route.Album(saved["path"] as String)
            "viewer" -> Route.Viewer(saved["path"] as String, saved["index"] as Int)
            "browsing" -> Route.Browsing(saved["path"] as String)
            "browsingViewer" ->
                Route.BrowsingViewer(saved["path"] as String, saved["index"] as Int)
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
        // The album whose ticked items are being moved, which is also where the picker opens.
        var moveSource by remember { mutableStateOf<String?>(null) }
        val stateHolder = rememberSaveableStateHolder()

        val effectiveRoute = if (!state.hasAccess) Route.Permission else route
        // Read at resume time, not when the observer is installed.
        val homeVisible by rememberUpdatedState(route == Route.Home)

        val legacyPermissionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions(),
        ) {
            viewModel.refreshAccess()
        }

        // The folder the user hands over after a volume refused a plain file write.
        val treeLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.StartActivityForResult(),
        ) { result ->
            val data = result.data
            val uri = data?.data
            if (result.resultCode == Activity.RESULT_OK && uri != null) {
                viewModel.onTreeGranted(uri, data.flags)
            } else {
                viewModel.dismissTreeRequest()
            }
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

        // Ticks belong to one album's grid, so leaving that album drops them.
        LaunchedEffect(route) {
            viewModel.clearMediaSelection()
            moveSource = null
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
                is Route.BrowsingViewer -> route = Route.Browsing(current.path)
                is Route.Browsing -> route = Route.Home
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

        val screen: @Composable (Route) -> Unit = { target ->
            when (val current = target) {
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
                    // Until the first scan lands the list is empty for a real reason, so keep
                    // the spinner up instead of flashing "Nothing hidden yet".
                    scanningHidden = state.scanning || !state.hasScanned,
                    onRefreshHidden = viewModel::scanAlbums,
                    onOpenAlbum = { route = Route.Album(it.path) },
                    galleryAlbums = state.galleryAlbums,
                    scanningGallery = state.galleryScanning || !state.hasGalleryScanned,
                    onRefreshGallery = viewModel::loadGalleryAlbums,
                    onOpenGalleryAlbum = { album -> route = Route.Browsing(album.path) },
                    onBrowseFolders = {
                        viewModel.openFolderPicker()
                        route = Route.HidePicker
                    },
                    albumGridDp = state.albumGridDp,
                    onAlbumGridDpChange = viewModel::setAlbumGridDp,
                    selectedPaths = state.selected,
                    onToggleSelected = viewModel::toggleSelected,
                    onClearSelection = viewModel::clearSelection,
                    onSetSelected = viewModel::setSelected,
                    onHideSelected = viewModel::hideFolders,
                    onUnhideSelected = { viewModel.unhideFolders(it) },
                )

                is Route.Album -> {
                    val album = viewModel.album(current.path)
                    if (album == null) {
                        RouteLoading()
                    } else {
                        MediaGridScreen(
                            title = album.name,
                            items = album.items,
                            sortField = state.sortField,
                            sortAscending = state.sortAscending,
                            onSortChange = viewModel::setSort,
                            onBack = { route = Route.Home },
                            onUnhide = { pendingUnhide = album.path },
                            onOpenItem = { route = Route.Viewer(album.path, it) },
                            selectedPaths = state.selectedMedia,
                            onToggleSelected = viewModel::toggleSelectedMedia,
                            onClearSelection = viewModel::clearMediaSelection,
                            onSetSelected = viewModel::setSelectedMedia,
                            onMoveSelected = {
                                // Destinations include visible albums, so make sure that list is
                                // as fresh as the one already on screen.
                                viewModel.loadGalleryAlbums()
                                moveSource = album.path
                            },
                            moving = state.moving,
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

                is Route.Browsing -> {
                    // Rescanned on every visit, so files removed or added since the last look
                    // show up without a manual refresh. Cached items stay on screen meanwhile.
                    LaunchedEffect(current.path) { viewModel.loadVisibleAlbum(current.path) }
                    val items = state.visibleAlbumItems[current.path]
                    if (items == null) {
                        RouteLoading()
                    } else {
                        MediaGridScreen(
                            title = File(current.path).name,
                            items = items,
                            sortField = state.sortField,
                            sortAscending = state.sortAscending,
                            onSortChange = viewModel::setSort,
                            onBack = { route = Route.Home },
                            onHide = { pendingHide = current.path },
                            onOpenItem = { route = Route.BrowsingViewer(current.path, it) },
                            selectedPaths = state.selectedMedia,
                            onToggleSelected = viewModel::toggleSelectedMedia,
                            onClearSelection = viewModel::clearMediaSelection,
                            onSetSelected = viewModel::setSelectedMedia,
                            onMoveSelected = {
                                viewModel.loadGalleryAlbums()
                                moveSource = current.path
                            },
                            moving = state.moving,
                        )
                    }
                }

                is Route.BrowsingViewer -> {
                    val items = state.visibleAlbumItems[current.path]
                    if (items == null) {
                        LaunchedEffect(current.path) { viewModel.loadVisibleAlbum(current.path) }
                        RouteLoading()
                    } else {
                        ViewerScreen(
                            items = items,
                            initialIndex = current.index,
                            onBack = { route = Route.Browsing(current.path) },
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

        // Each screen fades in over the one it replaces, so opening an album does not snap.
        // Saveable state (scroll position etc.) stays alive per target, the way Navigation
        // Compose does, so every album and every folder level remembers its own offset.
        AnimatedContent(
            targetState = effectiveRoute,
            transitionSpec = {
                fadeIn(animationSpec = tween(durationMillis = 220, delayMillis = 60)) togetherWith
                    fadeOut(animationSpec = tween(durationMillis = 120))
            },
            label = "route",
        ) { target ->
            val screenKey = when (target) {
                Route.Home -> "home"
                is Route.Album -> "album:${target.path}"
                Route.HidePicker -> "picker:${state.pickerPath.orEmpty()}"
                else -> null
            }
            if (screenKey != null) {
                stateHolder.SaveableStateProvider(key = screenKey) { screen(target) }
            } else {
                screen(target)
            }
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
                        // The album is no longer visible, so its screen has nothing to show.
                        val currentRoute = route
                        if (currentRoute is Route.Browsing && currentRoute.path == path) {
                            route = Route.Home
                        } else if (currentRoute is Route.BrowsingViewer &&
                            currentRoute.path == path
                        ) {
                            route = Route.Home
                        }
                        pendingHide = null
                    }) { Text("Hide") }
                },
                dismissButton = {
                    TextButton(onClick = { pendingHide = null }) { Text("Cancel") }
                },
            )
        }

        state.treeRequest?.let { request ->
            val names = request.paths.joinToString(", ") { File(it).name }
            val unhiding = request.action == TreeAction.UNHIDE
            AlertDialog(
                onDismissRequest = viewModel::dismissTreeRequest,
                title = { Text("Allow access to this folder?") },
                text = {
                    Text(
                        "Android does not let apps change files on a removable SD card, even " +
                            "with All files access. Pick the card, or the folder that holds " +
                            "\"$names\", and tap \"Use this folder\" so Hush can " +
                            "${if (unhiding) "unhide" else "hide"} " +
                            "${if (request.paths.size == 1) "it" else "them"}. Hush only " +
                            "touches .nomedia and .HiddenMedia there.",
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        treeLauncher.launch(TreeAccess.requestIntent(context, File(request.path)))
                    }) { Text("Choose folder") }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::dismissTreeRequest) { Text("Not now") }
                },
            )
        }

        moveSource?.let { source ->
            val destinations = remember(source, state.albums, state.galleryAlbums) {
                moveDestinations(context, state.albums, state.galleryAlbums, source)
            }
            MoveToDialog(
                destinations = destinations,
                itemCount = state.selectedMedia.size,
                onDismiss = { moveSource = null },
                onPick = { destination ->
                    viewModel.moveSelectedMedia(destination.path)
                    moveSource = null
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

/**
 * Albums a move can go into: hidden albums first, then the visible ones, never the album the
 * files already sit in. The subtitle says which kind it is, because moving into a hidden album
 * also takes the file out of Samsung Gallery, and moving out of one puts it back.
 */
private fun moveDestinations(
    context: Context,
    hiddenAlbums: List<HiddenAlbum>,
    galleryAlbums: List<GalleryAlbum>,
    source: String,
): List<MoveDestination> {
    val seen = HashSet<String>()
    val destinations = mutableListOf<MoveDestination>()
    for (album in hiddenAlbums) {
        if (album.path == source || !seen.add(album.path)) continue
        destinations += MoveDestination(
            path = album.path,
            name = album.name,
            subtitle = "${album.items.size} items · hidden",
            onRemovable = TreeAccess.isRemovable(context, File(album.path)),
        )
    }
    for (album in galleryAlbums) {
        if (album.path == source || !seen.add(album.path)) continue
        destinations += MoveDestination(
            path = album.path,
            name = album.name,
            subtitle = "${album.count} items · visible",
            onRemovable = TreeAccess.isRemovable(context, File(album.path)),
        )
    }
    return destinations.sortedBy { it.name.lowercase() }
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
