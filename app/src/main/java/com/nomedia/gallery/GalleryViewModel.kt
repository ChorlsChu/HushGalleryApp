package com.nomedia.gallery

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nomedia.gallery.data.FolderEntry
import com.nomedia.gallery.data.GalleryAlbum
import com.nomedia.gallery.data.GalleryScanner
import com.nomedia.gallery.data.HiddenAlbum
import com.nomedia.gallery.data.HiddenState
import com.nomedia.gallery.data.MediaRescan
import com.nomedia.gallery.data.NomediaScanner
import com.nomedia.gallery.data.Settings
import com.nomedia.gallery.data.SortField
import com.nomedia.gallery.data.StorageAccess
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

data class GalleryUiState(
    val hasAccess: Boolean = false,
    val scanning: Boolean = false,
    /** False until the first album scan finishes, so the app does not pick a tab too early. */
    val hasScanned: Boolean = false,
    val tab: AppTab = AppTab.HIDDEN,
    val albums: List<HiddenAlbum> = emptyList(),
    val galleryAlbums: List<GalleryAlbum> = emptyList(),
    val galleryScanning: Boolean = false,
    val pickerRoot: String? = null,
    val pickerPath: String? = null,
    val pickerState: HiddenState = HiddenState.NONE,
    val pickerFolders: List<FolderEntry> = emptyList(),
    val message: String? = null,
    val sortField: SortField = SortField.DATE_MODIFIED,
    val sortAscending: Boolean = false,
)

class GalleryViewModel(application: Application) : AndroidViewModel(application) {
    private val settings = Settings(application)
    private val _state = MutableStateFlow(
        GalleryUiState(
            sortField = settings.sortField,
            sortAscending = settings.sortAscending,
        ),
    )
    val state: StateFlow<GalleryUiState> = _state

    private var scanJob: Job? = null
    private var galleryJob: Job? = null
    private var lastScanAt = 0L
    private var lastGalleryScanAt = 0L

    /**
     * Re-checks storage access only. Scanning is driven by the tab becoming visible (see
     * [scanAlbumsIfStale]) so returning from another app while viewing a photo or video
     * does not kick off a full storage walk.
     */
    fun refreshAccess() {
        val hasAccess = StorageAccess.hasAccess(getApplication<Application>())
        _state.update { it.copy(hasAccess = hasAccess) }
    }

    fun selectTab(tab: AppTab) {
        if (_state.value.tab == tab) return
        _state.update { it.copy(tab = tab) }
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
                    current.copy(galleryScanning = false)
                } else {
                    current.copy(galleryAlbums = albums, galleryScanning = false)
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
            val sorted = withContext(Dispatchers.Default) {
                _state.value.albums.map { album ->
                    album.copy(items = sortItems(album.items, field, ascending))
                }
            }
            _state.update { it.copy(albums = sorted) }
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

    fun hideFolder(path: String) {
        val context = getApplication<Application>()
        viewModelScope.launch {
            val (ok, album) = withContext(Dispatchers.IO) {
                val folder = File(path)
                val hidden = NomediaScanner.hideFolder(folder)
                if (hidden) MediaRescan.scanFolder(context, folder)
                hidden to if (hidden) NomediaScanner.albumFor(folder) else null
            }
            _state.update { current ->
                current.copy(
                    // Update just this folder instead of rescanning all of storage.
                    albums = if (album == null) current.albums else withAlbum(current.albums, album),
                    // MediaStore drops the album on the rescan, so take it out right away.
                    galleryAlbums = if (ok) {
                        current.galleryAlbums.filterNot { it.path == path }
                    } else {
                        current.galleryAlbums
                    },
                    message = if (ok) "Album hidden from other galleries" else "Could not hide this album",
                )
            }
            // The lists are up to date now; defer the next full rescan.
            if (ok) lastScanAt = System.currentTimeMillis()
            val pickerPath = _state.value.pickerPath
            if (pickerPath != null) loadPicker(_state.value.pickerRoot ?: pickerPath, pickerPath)
        }
    }

    fun unhideFolder(path: String, refreshPicker: Boolean = false) {
        val context = getApplication<Application>()
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                val folder = File(path)
                val visible = NomediaScanner.unhideFolder(folder)
                if (visible) MediaRescan.scanFolder(context, folder)
                visible
            }
            _state.update { current ->
                current.copy(
                    albums = if (ok) current.albums.filterNot { it.path == path } else current.albums,
                    message = if (ok) "Album visible to the system gallery again" else "Could not unhide this album",
                )
            }
            if (ok) {
                lastScanAt = System.currentTimeMillis()
                // The folder is back in MediaStore, so the gallery list has to be reloaded.
                lastGalleryScanAt = 0L
                if (_state.value.tab == AppTab.GALLERY) loadGalleryAlbums()
            }
            if (ok && refreshPicker) reloadPicker()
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
