package com.nomedia.gallery

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nomedia.gallery.data.FolderEntry
import com.nomedia.gallery.data.GalleryAlbum
import com.nomedia.gallery.data.GalleryScanner
import com.nomedia.gallery.data.HiddenAlbum
import com.nomedia.gallery.data.HiddenState
import com.nomedia.gallery.data.MediaItem
import com.nomedia.gallery.data.MediaMover
import com.nomedia.gallery.data.MediaRescan
import com.nomedia.gallery.data.NomediaScanner
import com.nomedia.gallery.data.Settings
import com.nomedia.gallery.data.SortField
import com.nomedia.gallery.data.StorageAccess
import com.nomedia.gallery.data.TreeAccess
import com.nomedia.gallery.data.sortItems
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The two views of the app: albums this app hid, and the normal gallery to pick from. */
enum class AppTab { HIDDEN, GALLERY }

/**
 * Folders the volume refused. They are retried once the user grants access to the folder, which
 * is the only write permission Android offers for a removable SD card. A batch action collects
 * every refused folder here so the card is picked once and all of them are retried together.
 */
data class TreeRequest(
    val paths: List<String>,
    val reason: String,
    val action: TreeAction = TreeAction.HIDE,
) {
    val path: String get() = paths.first()
}

/** What the grant is for: hidden folders are written to, visible ones have markers deleted. */
enum class TreeAction { HIDE, UNHIDE }

data class GalleryUiState(
    val hasAccess: Boolean = false,
    val scanning: Boolean = false,
    /** False until the first album scan finishes, so the app does not pick a tab too early. */
    val hasScanned: Boolean = false,
    val tab: AppTab = AppTab.HIDDEN,
    val albums: List<HiddenAlbum> = emptyList(),
    val galleryAlbums: List<GalleryAlbum> = emptyList(),
    val galleryScanning: Boolean = false,
    /** False until the first gallery scan finishes, so an empty list is not shown too early. */
    val hasGalleryScanned: Boolean = false,
    val pickerRoot: String? = null,
    val pickerPath: String? = null,
    val pickerState: HiddenState = HiddenState.NONE,
    val pickerFolders: List<FolderEntry> = emptyList(),
    val message: String? = null,
    val sortField: SortField = SortField.DATE_MODIFIED,
    val sortAscending: Boolean = false,
    /** Minimum width of an album card; smaller means bigger cards. */
    val albumGridDp: Int = Settings.DEFAULT_ALBUM_GRID_DP,
    /** Items of visible albums the user opened to look through, cached by folder path. */
    val visibleAlbumItems: Map<String, List<MediaItem>> = emptyMap(),
    /** Set when an SD card folder needs the user to hand over access before it can be hidden. */
    val treeRequest: TreeRequest? = null,
    /** Albums ticked in multi-select mode, by folder path. */
    val selected: Set<String> = emptySet(),
    /** Photos and videos ticked inside an album, by file path. */
    val selectedMedia: Set<String> = emptySet(),
    /** True while the ticked files are being moved, so the button can show progress. */
    val moving: Boolean = false,
)

class GalleryViewModel(application: Application) : AndroidViewModel(application) {
    private val settings = Settings(application)

    /**
     * Read before the first frame instead of on resume: the permission screen must never
     * flash for a split second over an app that already has the access.
     */
    private val accessAtStart = StorageAccess.hasAccess(application)

    private val _state = MutableStateFlow(
        GalleryUiState(
            hasAccess = accessAtStart,
            sortField = settings.sortField,
            sortAscending = settings.sortAscending,
            albumGridDp = settings.albumGridDp,
        ),
    )
    val state: StateFlow<GalleryUiState> = _state

    init {
        // Begin the first walk of storage immediately rather than in a LaunchedEffect, so the
        // scan runs while the first frame is drawn and the grid has albums to show sooner.
        if (accessAtStart) scanAlbums()
    }

    private var scanJob: Job? = null
    private var galleryJob: Job? = null
    private var lastScanAt = 0L
    private var lastGalleryScanAt = 0L

    /** Folders whose contents are being scanned right now, so a reload is not started twice. */
    private val visibleAlbumLoads = mutableSetOf<String>()

    /**
     * Re-checks storage access only. Scanning is driven by the tab becoming visible (see
     * [scanAlbumsIfStale]) so returning from another app while viewing a photo or video
     * does not kick off a full storage walk.
     */
    fun refreshAccess() {
        val hasAccess = StorageAccess.hasAccess(getApplication<Application>())
        _state.update { it.copy(hasAccess = hasAccess) }
    }

    fun setAlbumGridDp(value: Int) {
        val clamped = value.coerceIn(Settings.MIN_ALBUM_GRID_DP, Settings.MAX_ALBUM_GRID_DP)
        if (_state.value.albumGridDp == clamped) return
        settings.albumGridDp = clamped
        _state.update { it.copy(albumGridDp = clamped) }
    }

    fun selectTab(tab: AppTab) {
        if (_state.value.tab == tab) return
        _state.update { it.copy(tab = tab, selected = emptySet()) }
    }

    /** Long-press and taps in selection mode. */
    fun toggleSelected(path: String) {
        _state.update { current ->
            val next = if (path in current.selected) {
                current.selected - path
            } else {
                current.selected + path
            }
            current.copy(selected = next)
        }
    }

    /** Select all / select none from the selection top bar. */
    fun setSelected(paths: Collection<String>) {
        _state.update { it.copy(selected = paths.toSet()) }
    }

    fun clearSelection() {
        _state.update { if (it.selected.isEmpty()) it else it.copy(selected = emptySet()) }
    }

    /** Long-press and taps in an album's grid. */
    fun toggleSelectedMedia(path: String) {
        _state.update { current ->
            val next = if (path in current.selectedMedia) {
                current.selectedMedia - path
            } else {
                current.selectedMedia + path
            }
            current.copy(selectedMedia = next)
        }
    }

    fun setSelectedMedia(paths: Collection<String>) {
        _state.update { it.copy(selectedMedia = paths.toSet()) }
    }

    fun clearMediaSelection() {
        _state.update {
            if (it.selectedMedia.isEmpty()) it else it.copy(selectedMedia = emptySet())
        }
    }

    /**
     * Moves the ticked photos and videos into another album. Inside one volume that is a rename;
     * across volumes each file is copied, checked and deleted, and MediaStore hears about both
     * paths so other gallery apps drop the old entry and show the file in its new album.
     */
    fun moveSelectedMedia(destinationPath: String) {
        val paths = _state.value.selectedMedia.toList()
        if (paths.isEmpty() || _state.value.moving) return
        val context = getApplication<Application>()
        val destinationName = File(destinationPath).name
        _state.update { it.copy(moving = true) }
        viewModelScope.launch {
            val report = withContext(Dispatchers.IO) {
                MediaMover.move(context, paths, File(destinationPath))
            }
            val moved = report.moved.toHashSet()
            // A hidden album that received files has to be rebuilt from disk; a visible album
            // returns nothing here and is reloaded when it is next opened.
            val destination = if (moved.isEmpty()) null else withContext(Dispatchers.IO) {
                NomediaScanner.albumFor(File(destinationPath))
            }
            _state.update { current ->
                val albums = if (moved.isEmpty()) current.albums else current.albums.map { album ->
                    when {
                        album.path == destinationPath && destination != null -> destination.copy(
                            items = sortItems(
                                destination.items,
                                current.sortField,
                                current.sortAscending,
                            ),
                        )
                        album.items.any { it.path in moved } ->
                            album.copy(items = album.items.filterNot { it.path in moved })
                        else -> album
                    }
                }
                current.copy(
                    albums = albums,
                    visibleAlbumItems = if (moved.isEmpty()) {
                        current.visibleAlbumItems
                    } else {
                        current.visibleAlbumItems
                            .filterKeys { it != destinationPath }
                            .mapValues { (_, items) -> items.filterNot { it.path in moved } }
                    },
                    selectedMedia = emptySet(),
                    moving = false,
                    message = report.summary(destinationName),
                )
            }
            if (moved.isNotEmpty()) {
                // Both lists changed on disk, so the next visit must not trust a cached scan.
                lastScanAt = 0L
                lastGalleryScanAt = 0L
                if (_state.value.tab == AppTab.GALLERY) loadGalleryAlbums()
            }
        }
    }

    fun scanAlbumsIfStale() {
        if (!_state.value.hasAccess) return
        if (scanJob?.isActive == true) return
        if (System.currentTimeMillis() - lastScanAt < RESCAN_INTERVAL_MS) return
        scanAlbums()
    }

    fun scanAlbums() {
        val context = getApplication<Application>()
        val field = _state.value.sortField
        val ascending = _state.value.sortAscending
        val firstScan = !_state.value.hasScanned
        scanJob?.cancel()
        _state.update { it.copy(scanning = true) }
        scanJob = viewModelScope.launch {
            val albums = withContext(Dispatchers.IO) {
                NomediaScanner.scan(context)
            }
            val sorted = withContext(Dispatchers.Default) {
                albums.map { it.copy(items = sortItems(it.items, field, ascending)) }
            }
            lastScanAt = System.currentTimeMillis()
            _state.update { current ->
                // With nothing hidden, the gallery is the only useful thing to show.
                val tab = if (firstScan && sorted.isEmpty() && current.tab == AppTab.HIDDEN) {
                    AppTab.GALLERY
                } else {
                    current.tab
                }
                // Nothing changed: skip the state write so the album grid does not re-diff.
                if (current.albums == sorted && current.hasScanned && current.tab == tab) {
                    current.copy(scanning = false)
                } else {
                    current.copy(scanning = false, albums = sorted, hasScanned = true, tab = tab)
                }
            }
            if (_state.value.tab == AppTab.GALLERY) loadGalleryAlbums()
        }
    }

    fun scanGalleryIfStale() {
        if (!_state.value.hasAccess) return
        if (galleryJob?.isActive == true) return
        if (System.currentTimeMillis() - lastGalleryScanAt < RESCAN_INTERVAL_MS) return
        loadGalleryAlbums()
    }

    fun loadGalleryAlbums() {
        if (!_state.value.hasAccess) return
        val context = getApplication<Application>()
        if (galleryJob?.isActive == true) return
        _state.update { it.copy(galleryScanning = true) }
        galleryJob = viewModelScope.launch {
            val albums = withContext(Dispatchers.IO) {
                GalleryScanner.scan(context)
            }
            lastGalleryScanAt = System.currentTimeMillis()
            _state.update { current ->
                if (current.galleryAlbums == albums) {
                    current.copy(galleryScanning = false, hasGalleryScanned = true)
                } else {
                    current.copy(
                        galleryAlbums = albums,
                        galleryScanning = false,
                        hasGalleryScanned = true,
                    )
                }
            }
        }
    }

    fun setSort(field: SortField, ascending: Boolean) {
        if (_state.value.sortField == field && _state.value.sortAscending == ascending) return
        settings.sortField = field
        settings.sortAscending = ascending
        _state.update { it.copy(sortField = field, sortAscending = ascending) }
        viewModelScope.launch {
            val albums = _state.value.albums
            val opened = _state.value.visibleAlbumItems
            val (sorted, resorted) = withContext(Dispatchers.Default) {
                albums.map { album ->
                    album.copy(items = sortItems(album.items, field, ascending))
                } to opened.mapValues { (_, items) -> sortItems(items, field, ascending) }
            }
            _state.update { it.copy(albums = sorted, visibleAlbumItems = resorted) }
        }
    }

    /**
     * Loads the photos and videos of a folder that is still visible to other gallery apps.
     * Always rescans, so a reopened album reflects the files on disk right now; the previous
     * list stays on screen until the fresh one arrives.
     */
    fun loadVisibleAlbum(path: String) {
        if (!visibleAlbumLoads.add(path)) return
        viewModelScope.launch {
            try {
                val items = withContext(Dispatchers.IO) {
                    NomediaScanner.visibleAlbum(File(path))?.items ?: emptyList()
                }
                val sorted = withContext(Dispatchers.Default) {
                    sortItems(items, _state.value.sortField, _state.value.sortAscending)
                }
                _state.update { it.copy(visibleAlbumItems = it.visibleAlbumItems + (path to sorted)) }
            } finally {
                visibleAlbumLoads.remove(path)
            }
        }
    }

    fun openFolderPicker() {
        val context = getApplication<Application>()
        val root = NomediaScanner.storageRoots(context).firstOrNull() ?: return
        loadPicker(root.absolutePath, root.absolutePath)
    }

    fun openPickerPath(path: String) {
        val root = _state.value.pickerRoot ?: path
        loadPicker(root, path)
    }

    fun hideCurrentPickerFolder() {
        val path = _state.value.pickerPath ?: return
        hideFolder(path)
    }

    fun hideFolder(path: String) = hideFolders(listOf(path))

    /**
     * Hides every folder in one pass. Folders the volume refuses land in a single [TreeRequest],
     * so a batch hide asks for the SD card once instead of once per album.
     */
    fun hideFolders(paths: List<String>) {
        if (paths.isEmpty()) return
        val context = getApplication<Application>()
        viewModelScope.launch {
            val albums = mutableListOf<HiddenAlbum>()
            val hiddenPaths = mutableListOf<String>()
            val denied = mutableListOf<String>()
            var deniedReason = ""
            var failed = 0
            var failureReason = ""
            withContext(Dispatchers.IO) {
                for (path in paths) {
                    val folder = File(path)
                    when (val outcome = hide(folder)) {
                        is NomediaScanner.HideResult.Success -> {
                            MediaRescan.scanFolder(context, folder)
                            hiddenPaths += path
                            NomediaScanner.albumFor(folder)?.let { albums += it }
                        }
                        is NomediaScanner.HideResult.Denied -> {
                            denied += path
                            if (deniedReason.isEmpty()) deniedReason = outcome.reason
                        }
                        is NomediaScanner.HideResult.Failure -> {
                            failed++
                            if (failureReason.isEmpty()) failureReason = outcome.reason
                        }
                    }
                }
            }
            val ok = hiddenPaths.size
            _state.update { current ->
                // Update just these folders instead of rescanning all of storage.
                var merged = current.albums
                for (album in albums) merged = withAlbum(merged, album)
                current.copy(
                    albums = merged,
                    // MediaStore drops the albums on the rescan, so take them out right away.
                    galleryAlbums = if (ok == 0) {
                        current.galleryAlbums
                    } else {
                        current.galleryAlbums.filterNot { it.path in hiddenPaths }
                    },
                    selected = emptySet(),
                    treeRequest = if (denied.isEmpty()) null else TreeRequest(denied, deniedReason),
                    message = when {
                        // The grant dialog already explains a refused folder.
                        denied.isNotEmpty() -> null
                        failed == 0 -> if (ok == 1) {
                            "Album hidden from other galleries"
                        } else {
                            "$ok albums hidden from other galleries"
                        }
                        ok > 0 -> "$ok hidden, $failed could not be hidden"
                        paths.size == 1 -> "Could not hide this album: $failureReason"
                        else -> "Could not hide any of the $failed albums"
                    },
                )
            }
            // The lists are up to date now; defer the next full rescan.
            if (ok > 0) lastScanAt = System.currentTimeMillis()
            val pickerPath = _state.value.pickerPath
            if (pickerPath != null) loadPicker(_state.value.pickerRoot ?: pickerPath, pickerPath)
        }
    }

    /**
     * Direct file write first; when the volume refuses it, the folder the user handed over. Null
     * from [TreeAccess.hide] means no grant covers the folder yet, so a folder on a card turns
     * into a [NomediaScanner.HideResult.Denied] and the caller asks for the grant.
     */
    private fun hide(folder: File): NomediaScanner.HideResult {
        val context = getApplication<Application>()
        val outcome = NomediaScanner.hideFolder(folder)
        if (outcome is NomediaScanner.HideResult.Success) return outcome
        return when (TreeAccess.hide(context, folder)) {
            true -> NomediaScanner.HideResult.Success
            false -> NomediaScanner.HideResult.Failure(
                "the SD card refused the write even with folder access",
            )
            null -> {
                val reason = when (outcome) {
                    is NomediaScanner.HideResult.Denied -> outcome.reason
                    is NomediaScanner.HideResult.Failure -> outcome.reason
                    NomediaScanner.HideResult.Success -> ""
                }
                // On a card, a failure without a grant is worth one folder grant too: that is the
                // write path Android actually honours there, whatever the driver said.
                if (outcome is NomediaScanner.HideResult.Denied ||
                    TreeAccess.isRemovable(context, folder)
                ) {
                    NomediaScanner.HideResult.Denied(reason)
                } else {
                    outcome
                }
            }
        }
    }

    /** Keeps the folder the user picked and retries every action that was blocked. */
    fun onTreeGranted(uri: Uri, flags: Int) {
        val request = _state.value.treeRequest ?: return
        val paths = request.paths
        if (paths.isEmpty()) return
        if (!TreeAccess.persist(getApplication(), uri, flags)) {
            _state.update {
                it.copy(
                    treeRequest = null,
                    message = "Hush was not given access to that folder",
                )
            }
            return
        }
        // Retry every blocked folder of the batch with the grant in hand.
        _state.update { it.copy(treeRequest = null) }
        when (request.action) {
            TreeAction.HIDE -> hideFolders(paths)
            // Refresh the picker too, in case the unhide came from the folder browser.
            TreeAction.UNHIDE -> unhideFolders(paths, refreshPicker = true)
        }
    }

    fun dismissTreeRequest() {
        _state.update { it.copy(treeRequest = null) }
    }

    fun unhideFolder(path: String, refreshPicker: Boolean = false) =
        unhideFolders(listOf(path), refreshPicker)

    /** Unhides every folder in one pass, so multi-select works from the Hidden tab too. */
    fun unhideFolders(paths: List<String>, refreshPicker: Boolean = false) {
        if (paths.isEmpty()) return
        val context = getApplication<Application>()
        viewModelScope.launch {
            val visible = mutableListOf<String>()
            val blocked = mutableListOf<String>()
            var failureReason = ""
            withContext(Dispatchers.IO) {
                for (path in paths) {
                    val folder = File(path)
                    if (NomediaScanner.unhideFolder(folder)) {
                        MediaRescan.scanFolder(context, folder)
                        visible += path
                        continue
                    }
                    // The delete was refused: a card folder needs the SAF grant to take it.
                    when (TreeAccess.unhide(context, folder)) {
                        true -> {
                            MediaRescan.scanFolder(context, folder)
                            visible += path
                        }
                        // No grant covers it yet, so ask for one instead of failing.
                        null -> blocked += path
                        false -> if (failureReason.isEmpty()) {
                            failureReason =
                                "the SD card refused the write even with folder access"
                        }
                    }
                }
            }
            _state.update { current ->
                current.copy(
                    albums = if (visible.isEmpty()) {
                        current.albums
                    } else {
                        current.albums.filterNot { it.path in visible }
                    },
                    selected = emptySet(),
                    treeRequest = if (blocked.isEmpty()) {
                        null
                    } else {
                        TreeRequest(blocked, "unhide", TreeAction.UNHIDE)
                    },
                    message = when {
                        // The grant dialog already explains why nothing happened yet.
                        blocked.isNotEmpty() -> null
                        visible.size == paths.size -> if (paths.size == 1) {
                            "Album visible to the system gallery again"
                        } else {
                            "${visible.size} albums visible again"
                        }
                        visible.isEmpty() -> "Could not unhide this album" +
                            if (failureReason.isEmpty()) "" else ": $failureReason"
                        else -> "${visible.size} visible again, " +
                            "${paths.size - visible.size} could not be unhidden"
                    },
                )
            }
            if (visible.isNotEmpty()) {
                lastScanAt = System.currentTimeMillis()
                // These folders are back in MediaStore, so the gallery list has to be reloaded.
                lastGalleryScanAt = 0L
                if (_state.value.tab == AppTab.GALLERY) loadGalleryAlbums()
            }
            if (visible.isNotEmpty() && refreshPicker) reloadPicker()
        }
    }

    private fun withAlbum(albums: List<HiddenAlbum>, album: HiddenAlbum): List<HiddenAlbum> {
        val sorted = album.copy(
            items = sortItems(album.items, _state.value.sortField, _state.value.sortAscending),
        )
        return (albums.filterNot { it.path == sorted.path } + sorted).sortedBy { it.name.lowercase() }
    }

    fun consumeMessage() {
        _state.update { it.copy(message = null) }
    }

    fun album(path: String): HiddenAlbum? = _state.value.albums.find { it.path == path }

    private fun loadPicker(root: String, path: String) {
        viewModelScope.launch {
            val folder = File(path)
            val (folders, state) = withContext(Dispatchers.IO) {
                NomediaScanner.listFolders(folder) to NomediaScanner.hiddenState(folder)
            }
            _state.update {
                it.copy(
                    pickerRoot = root,
                    pickerPath = path,
                    pickerState = state,
                    pickerFolders = folders,
                )
            }
        }
    }

    private fun reloadPicker() {
        val pickerPath = _state.value.pickerPath ?: return
        loadPicker(_state.value.pickerRoot ?: pickerPath, pickerPath)
    }

    private companion object {
        /** How long a scan result is considered fresh before the list refreshes itself. */
        const val RESCAN_INTERVAL_MS = 30_000L
    }
}
