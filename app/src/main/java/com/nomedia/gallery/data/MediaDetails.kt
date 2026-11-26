package com.nomedia.gallery.data

import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever

data class MediaDetails(
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long? = null,
)

object MediaDetailsLoader {
    fun load(item: MediaItem): MediaDetails =
        if (item.isVideo) videoDetails(item.path) else imageDetails(item.path)

    private fun imageDetails(path: String): MediaDetails {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, options)
        return MediaDetails(width = options.outWidth, height = options.outHeight)
    }

    private fun videoDetails(path: String): MediaDetails {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            MediaDetails(
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 0,
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 0,
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull(),
            )
        } catch (_: Exception) {
            MediaDetails()
        } finally {
            runCatching { retriever.release() }
        }
    }
}
