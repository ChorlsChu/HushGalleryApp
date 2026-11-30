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
        scanFiles(context, paths)
    }

    /**
     * Scans exact paths. Used after a move: the destination files appear as new rows, and the
     * paths that no longer exist are dropped from MediaStore instead of lingering as broken
     * entries in other gallery apps.
     */
    fun scanFiles(context: Context, paths: List<String>) {
        if (paths.isEmpty()) return
        MediaScannerConnection.scanFile(
            context,
            paths.toTypedArray(),
            null,
            null,
        )
    }
}
