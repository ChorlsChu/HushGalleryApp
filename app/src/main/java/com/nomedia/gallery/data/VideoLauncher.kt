package com.nomedia.gallery.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File

object VideoLauncher {
    private const val MIME_TYPE = "video/*"

    /**
     * Hands the video off to whatever video player the phone has set as default.
     * The file is shared through the app's FileProvider because hidden folders are
     * outside the MediaStore index and the player has no all-files access.
     */
    fun play(context: Context, path: String): Boolean {
        val file = File(path)
        if (!file.isFile) {
            Toast.makeText(context, "This video is no longer available", Toast.LENGTH_SHORT).show()
            return false
        }
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, MIME_TYPE)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No video player found", Toast.LENGTH_SHORT).show()
            false
        } catch (_: IllegalArgumentException) {
            Toast.makeText(context, "Could not open this video", Toast.LENGTH_SHORT).show()
            false
        }
    }
}
