package com.nomedia.gallery.data

import android.net.Uri

data class HiddenAlbum(
    val path: String,
    val name: String,
    val items: List<MediaItem>,
) {
    val cover: MediaItem? get() = items.firstOrNull()
}

data class MediaItem(
    val path: String,
    val name: String,
    val isVideo: Boolean,
    val lastModified: Long,
    val dateCreated: Long,
    val sizeBytes: Long,
)

/**
 * Who hid a folder.
 *
 * `.nomedia` alone can be written by Android or any other app, so it is not proof that
 * this app hid the folder. Only a folder with both markers is [OWNED] and shown as an album.
 */
enum class HiddenState {
    /** No marker: a normal album that other media apps can see. */
    NONE,

    /** `.nomedia` only: hidden by Android, another app, or an older build of this app. */
    FOREIGN,

    /** Both markers: hidden by this app. */
    OWNED,

    /** `.HiddenMedia` only: our marker survived but `.nomedia` was deleted, so it is visible again. */
    BROKEN,
}

data class FolderEntry(
    val path: String,
    val name: String,
    val state: HiddenState,
    val mediaCount: Int,
    val childCount: Int,
)

/** An album as MediaStore knows it: exactly what Samsung Gallery would show. */
data class GalleryAlbum(
    val path: String,
    val name: String,
    val coverUri: Uri?,
    val coverIsVideo: Boolean,
    val count: Int,
)
