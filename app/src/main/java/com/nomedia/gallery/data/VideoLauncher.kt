package com.nomedia.gallery.data

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

object VideoLauncher {
    private const val FALLBACK_MIME_TYPE = "video/*"

    /**
     * Hands the video off to whatever video player the phone has set as default, the same
     * way the system gallery does. The file is shared through the app's FileProvider because
     * hidden folders are outside the MediaStore index and the player has no all-files access.
     */
    fun play(context: Context, path: String): Boolean {
        val file = File(path)
        if (!file.isFile) {
            Toast.makeText(context, "This video is no longer available", Toast.LENGTH_SHORT).show()
            return false
        }
        val uri = try {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
        } catch (_: IllegalArgumentException) {
            Toast.makeText(context, "Could not open this video", Toast.LENGTH_SHORT).show()
            return false
        }
        // Offer the real container first, so a player that only declares e.g.
        // video/x-matroska is preferred over a generic one, then fall back to video/*.
        for (mimeType in mimeTypesFor(file)) {
            try {
                context.startActivity(viewIntent(uri, mimeType))
                return true
            } catch (_: ActivityNotFoundException) {
                continue
            } catch (_: SecurityException) {
                continue
            }
        }
        Toast.makeText(context, "No video player can open this format", Toast.LENGTH_SHORT).show()
        return false
    }

    private fun viewIntent(uri: Uri, mimeType: String) = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mimeType)
        // Granting through the clip data too keeps older players able to read the file.
        clipData = ClipData.newRawUri(null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** The specific type for this container, then the generic one. */
    private fun mimeTypesFor(file: File): List<String> {
        val specific = when (file.extension.lowercase()) {
            "mp4", "m4v" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "webm" -> "video/webm"
            "3gp", "3gpp" -> "video/3gpp"
            "mov", "qt" -> "video/quicktime"
            "avi" -> "video/x-msvideo"
            "ts", "m2ts", "mts" -> "video/mp2t"
            "flv" -> "video/x-flv"
            "wmv", "asf" -> "video/x-ms-wmv"
            else -> return listOf(FALLBACK_MIME_TYPE)
        }
        return listOf(specific, FALLBACK_MIME_TYPE)
    }
}
