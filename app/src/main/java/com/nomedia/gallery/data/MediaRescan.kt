package com.nomedia.gallery.data

import android.content.Context
import android.media.MediaScannerConnection
import java.io.File

object MediaRescan {
    fun scanFolder(context: Context, folder: File) {
        val paths = mutableListOf<String>()
        paths += folder.absolutePath
        val marker = File(folder, ".nomedia")
        paths += marker.absolutePath
        folder.listFiles()
            ?.asSequence()
            ?.filter { NomediaScanner.isMediaFile(it) }
            ?.take(300)
            ?.forEach { paths += it.absolutePath }
        MediaScannerConnection.scanFile(
            context,
            paths.toTypedArray(),
            null,
            null,
        )
    }
}
