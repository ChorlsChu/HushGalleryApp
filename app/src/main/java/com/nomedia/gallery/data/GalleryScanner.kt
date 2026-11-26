package com.nomedia.gallery.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.io.File

/**
 * Lists the albums MediaStore knows about, which is exactly what Samsung Gallery and other
 * media apps show. Folders with a `.nomedia` are already excluded by MediaStore itself, so
 * this view never offers to hide something that is hidden, and hiding an album makes it
 * disappear from both apps at once.
 */
object GalleryScanner {

    private class Bucket(
        var name: String,
        var path: String,
        var coverId: Long,
        var coverBase: Uri,
        var coverIsVideo: Boolean,
        var coverDate: Long,
        var count: Int,
    )

    fun scan(context: Context): List<GalleryAlbum> {
        val buckets = LinkedHashMap<String, Bucket>()
        query(context, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, images = true, buckets)
        query(context, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, images = false, buckets)
        val roots = NomediaScanner.storageRoots(context).mapTo(HashSet()) { it.absolutePath }
        return buckets.values
            .asSequence()
            .filter { it.count > 0 && it.path !in roots && isVisibleAlbum(it.path) }
            .map { bucket ->
                GalleryAlbum(
                    path = bucket.path,
                    name = bucket.name.ifBlank { File(bucket.path).name },
                    coverUri = ContentUris.withAppendedId(bucket.coverBase, bucket.coverId),
                    coverIsVideo = bucket.coverIsVideo,
                    count = bucket.count,
                )
            }
            .sortedBy { it.name.lowercase() }
            .toList()
    }

    /** MediaStore already drops `.nomedia` folders, but check again before offering one. */
    private fun isVisibleAlbum(path: String): Boolean {
        val folder = File(path)
        if (!folder.isDirectory) return false
        if (File(folder, NomediaScanner.MARKER_OMIT).isFile) return false
        if (NomediaScanner.isIgnoredDirectory(folder.name)) return false
        val parentName = folder.parentFile?.name
        return !(parentName.equals("Android", true) &&
            (folder.name.equals("data", true) || folder.name.equals("obb", true)))
    }

    private fun query(
        context: Context,
        base: Uri,
        images: Boolean,
        out: MutableMap<String, Bucket>,
    ) {
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DATA,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
        )
        val cursor = try {
            context.contentResolver.query(
                base,
                projection,
                null,
                null,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC",
            )
        } catch (_: Exception) {
            null
        } ?: return

        cursor.use { rows ->
            val idColumn = rows.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val dataColumn = rows.getColumnIndexOrThrow(MediaStore.MediaColumns.DATA)
            val dateColumn = rows.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_MODIFIED)
            val nameColumn = rows.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            while (rows.moveToNext()) {
                // The folder is the album; bucket ids are not stable across volumes.
                val data = rows.getString(dataColumn) ?: continue
                val folder = File(data).parent ?: continue
                val id = rows.getLong(idColumn)
                val date = rows.getLong(dateColumn) * 1000L
                val bucket = out[folder]
                if (bucket == null) {
                    out[folder] = Bucket(
                        name = rows.getString(nameColumn) ?: File(folder).name,
                        path = folder,
                        coverId = id,
                        coverBase = base,
                        coverIsVideo = !images,
                        coverDate = date,
                        count = 1,
                    )
                    continue
                }
                bucket.count++
                // A still image reads better as a cover, so a newer video only replaces an
                // older video, never an image.
                val betterCover = when {
                    bucket.coverIsVideo && images -> true
                    !bucket.coverIsVideo && !images -> false
                    else -> date > bucket.coverDate
                }
                if (betterCover) {
                    bucket.coverId = id
                    bucket.coverBase = base
                    bucket.coverIsVideo = !images
                    bucket.coverDate = date
                }
            }
        }
    }
}
