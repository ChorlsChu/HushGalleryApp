package com.nomedia.gallery.data

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.BasicFileAttributes

object NomediaScanner {
    /** Written by Android and by other apps. On its own it only means "somebody hid this". */
    const val MARKER_OMIT = ".nomedia"

    /** Written only by this app, so a folder with both markers is one this app hid. */
    const val MARKER_OWNED = ".HiddenMedia"

    private val imageExt = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp", "dng")
    private val videoExt = setOf("mp4", "mkv", "webm", "3gp", "mov", "avi", "m4v")
    private val skipDirNames = setOf(
        ".thumbnails",
        "lost.dir",
        "lost+found",
        "system volume information",
        "windows",
        "\$recycle.bin",
    )

    fun storageRoots(context: Context): List<File> {
        val roots = mutableListOf<File>()
        val manager = context.getSystemService(StorageManager::class.java)
        if (manager != null) {
            for (volume in manager.storageVolumes) {
                val directory = volumeDirectory(volume) ?: continue
                if (directory.exists()) roots += directory
            }
        }
        val primary = Environment.getExternalStorageDirectory()
        if (primary.exists() && roots.none { it.absolutePath == primary.absolutePath }) {
            roots += primary
        }
        return roots.distinctBy { it.absolutePath }
    }

    fun scan(context: Context): List<HiddenAlbum> = albumsFrom(findMarkers(storageRoots(context)))

    /**
     * Builds the album for a single folder without walking all of storage.
     * Used after hiding a folder so the album list only pays for that folder.
     */
    fun albumFor(folder: File): HiddenAlbum? {
        if (!folder.isDirectory) return null
        return albumsFrom(findMarkers(listOf(folder))).firstOrNull()
    }

    fun listFolders(directory: File): List<FolderEntry> {
        val children = directory.listFiles() ?: return emptyList()
        return children
            .filter { it.isDirectory && !isIgnoredDirectory(it.name) }
            .sortedBy { it.name.lowercase() }
            .map { child ->
                val nested = child.listFiles()
                FolderEntry(
                    path = child.absolutePath,
                    name = child.name,
                    state = hiddenState(child),
                    mediaCount = nested?.count { it.isFile && isMediaName(it.name) } ?: 0,
                    childCount = nested?.count { it.isDirectory } ?: 0,
                )
            }
    }

    fun hiddenState(folder: File): HiddenState {
        val omit = File(folder, MARKER_OMIT).isFile
        val owned = File(folder, MARKER_OWNED).isFile
        return when {
            omit && owned -> HiddenState.OWNED
            omit -> HiddenState.FOREIGN
            owned -> HiddenState.BROKEN
            else -> HiddenState.NONE
        }
    }

    /**
     * Writes both markers. This also adopts a folder something else hid and repairs one
     * whose `.nomedia` disappeared, because it only fills in whatever is missing.
     */
    fun hideFolder(folder: File): Boolean {
        if (!folder.isDirectory) return false
        return try {
            // The app's marker goes first: a hide interrupted halfway looks BROKEN, which
            // the folder picker can repair, instead of claiming a folder that is still visible.
            touch(File(folder, MARKER_OWNED))
            touch(File(folder, MARKER_OMIT))
            File(folder, MARKER_OMIT).isFile && File(folder, MARKER_OWNED).isFile
        } catch (_: Exception) {
            false
        }
    }

    fun unhideFolder(folder: File): Boolean {
        val omit = File(folder, MARKER_OMIT)
        val owned = File(folder, MARKER_OWNED)
        if (omit.exists() && !omit.delete()) return false
        owned.delete()
        return true
    }

    fun isMediaFile(file: File): Boolean = isMediaName(file.name)

    fun isVideo(file: File): Boolean = isVideoName(file.name)

    fun isIgnoredDirectory(name: String): Boolean = name.lowercase() in skipDirNames

    private fun touch(file: File) {
        if (!file.exists()) file.createNewFile()
    }

    private fun isMediaName(name: String): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        return ext in imageExt || ext in videoExt
    }

    private fun isVideoName(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase() in videoExt

    private class Markers {
        val omitDirs = LinkedHashSet<File>()
        val ownedDirs = LinkedHashSet<File>()
    }

    private fun findMarkers(roots: List<File>): Markers {
        val markers = Markers()
        for (root in roots) {
            collectMarkers(root, markers, depth = 0, parentIsAndroid = false)
        }
        return markers
    }

    private fun albumsFrom(markers: Markers): List<HiddenAlbum> {
        // Any .nomedia hides media from MediaStore, so a nested folder that only has that
        // marker still has to be skipped when walking a parent album's files.
        val omitPaths = markers.omitDirs.mapTo(HashSet()) { it.absolutePath }
        return markers.ownedDirs
            // One stat per owned folder, in case its .nomedia was removed since discovery.
            .filter { File(it, MARKER_OMIT).isFile }
            .map { buildAlbum(it, omitPaths) }
            // Hidden folders without any images or videos would just be empty cards.
            .filter { it.items.isNotEmpty() }
            .sortedBy { it.name.lowercase() }
    }

    private fun buildAlbum(dir: File, omitPaths: Set<String>): HiddenAlbum =
        HiddenAlbum(
            path = dir.absolutePath,
            name = dir.name.ifBlank { dir.absolutePath },
            items = collectMedia(dir, omitPaths),
        )

    private fun collectMarkers(
        dir: File,
        out: Markers,
        depth: Int,
        parentIsAndroid: Boolean,
    ) {
        if (depth > 18 || !dir.isDirectory) return
        val name = dir.name
        if (isIgnoredDirectory(name)) return
        if (parentIsAndroid && (name.equals("data", true) || name.equals("obb", true))) return

        val children = dir.listFiles() ?: return
        var hasOmit = false
        var hasOwned = false
        for (child in children) {
            if (!child.isFile) continue
            if (child.name == MARKER_OMIT) hasOmit = true else if (child.name == MARKER_OWNED) hasOwned = true
        }
        if (hasOmit) out.omitDirs += dir
        if (hasOwned) out.ownedDirs += dir

        val isAndroid = name.equals("Android", ignoreCase = true)
        for (child in children) {
            if (child.isDirectory) {
                collectMarkers(child, out, depth + 1, parentIsAndroid = isAndroid)
            }
        }
    }

    private fun collectMedia(albumDir: File, omitPaths: Set<String>): List<MediaItem> {
        val items = mutableListOf<MediaItem>()
        walkMedia(albumDir, albumDir.absolutePath, omitPaths, items)
        return items
    }

    private fun walkMedia(
        dir: File,
        albumPath: String,
        omitPaths: Set<String>,
        out: MutableList<MediaItem>,
    ) {
        val children = dir.listFiles() ?: return
        for (child in children) {
            val attributes = readAttributes(child)
            val isDirectory = attributes?.isDirectory ?: child.isDirectory
            if (isDirectory) {
                val path = child.absolutePath
                if (path != albumPath && path in omitPaths) continue
                if (isIgnoredDirectory(child.name)) continue
                walkMedia(child, albumPath, omitPaths, out)
            } else {
                val name = child.name
                if (!isMediaName(name)) continue
                val modified = attributes?.lastModifiedTime()?.toMillis() ?: child.lastModified()
                out += MediaItem(
                    path = child.absolutePath,
                    name = name,
                    isVideo = isVideoName(name),
                    lastModified = modified,
                    dateCreated = attributes?.creationTime()?.toMillis()?.takeIf { it > 0 } ?: modified,
                    sizeBytes = attributes?.size() ?: child.length(),
                )
            }
        }
    }

    /** One stat per entry instead of the several java.io.File calls it replaces. */
    private fun readAttributes(file: File): BasicFileAttributes? =
        try {
            Files.readAttributes(file.toPath(), BasicFileAttributes::class.java)
        } catch (_: Exception) {
            null
        }

    private fun volumeDirectory(volume: android.os.storage.StorageVolume): File? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            volume.directory
        } else {
            try {
                val method = volume.javaClass.getMethod("getPathFile")
                method.invoke(volume) as? File
            } catch (_: Exception) {
                null
            }
        }
    }
}
