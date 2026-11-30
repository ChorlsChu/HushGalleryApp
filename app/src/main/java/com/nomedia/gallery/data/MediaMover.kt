package com.nomedia.gallery.data

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Moves photos and videos between albums.
 *
 * An album here is a folder, so a move is a file move. Inside one volume that is just a rename,
 * which takes no measurable time and copies no bytes. Internal storage and an SD card are
 * separate filesystems, so between them the file has to be copied and the original deleted
 * afterwards; the original is only removed once the copy is on disk at the expected size, and a
 * failed delete takes the copy back out so the library never ends up with a duplicate.
 *
 * MediaStore is told about both the old and the new path, which is what makes other gallery apps
 * drop the old entry and show the file in its new album.
 */
object MediaMover {

    data class Report(
        /** Sources that made it to the destination, in the order they were tried. */
        val moved: List<String> = emptyList(),
        val failed: List<String> = emptyList(),
        val reason: String = "",
    ) {
        /** One line for the toast, covering full, partial and total failure. */
        fun summary(destinationName: String): String = when {
            moved.isEmpty() -> if (reason.isEmpty()) {
                "Nothing could be moved"
            } else {
                "Could not move anything: $reason"
            }
            failed.isEmpty() -> if (moved.size == 1) {
                "Moved to $destinationName"
            } else {
                "${moved.size} items moved to $destinationName"
            }
            else -> "${moved.size} moved to $destinationName, " +
                "${failed.size} could not be moved"
        }
    }

    fun move(context: Context, paths: List<String>, destination: File): Report {
        if (!destination.isDirectory && !destination.mkdirs()) {
            return Report(failed = paths, reason = "that album could not be created")
        }
        val moved = mutableListOf<String>()
        val failed = mutableListOf<String>()
        // Both ends need a scan: the old row has to go, the new one has to appear.
        val rescan = mutableListOf<String>()
        var reason = ""
        for (path in paths) {
            val source = File(path)
            val target = uniqueTarget(destination, source.name)
            val outcome = moveOne(context, source, target)
            if (outcome == null) {
                moved += path
                rescan += path
                rescan += target.absolutePath
            } else {
                failed += path
                if (reason.isEmpty()) reason = outcome
            }
        }
        if (rescan.isNotEmpty()) MediaRescan.scanFiles(context, rescan)
        if (moved.isNotEmpty()) MediaRescan.scanFolder(context, destination)
        return Report(moved, failed, reason)
    }

    /** Null on success, or the reason the file stayed put. */
    private fun moveOne(context: Context, source: File, target: File): String? {
        if (!source.isFile) return "the file is no longer there"
        if (source.absolutePath == target.absolutePath) return "it is already in that album"
        // Same volume: a rename is instant, so try it before anything touches the bytes.
        if (sameVolume(context, source, target) && source.renameTo(target)) return null
        return copyThenDelete(source, target)
    }

    private fun copyThenDelete(source: File, target: File): String? {
        val expected = source.length()
        try {
            FileInputStream(source).use { input ->
                FileOutputStream(target).use { output ->
                    input.copyTo(output, 128 * 1024)
                    output.fd.sync()
                }
            }
        } catch (error: Exception) {
            Log.w("Hush", "Could not copy ${source.absolutePath}", error)
            target.delete()
            return describe(error)
        }
        if (target.length() != expected) {
            target.delete()
            return "the copy came out incomplete"
        }
        if (!source.delete()) {
            // Keep exactly one copy of the file: the original, where the user last saw it.
            target.delete()
            return "the original could not be removed"
        }
        return null
    }

    /** "photo .jpg" keeps its name; anything already in the album gets a numbered sibling. */
    private fun uniqueTarget(destination: File, name: String): File {
        val direct = File(destination, name)
        if (!direct.exists()) return direct
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var index = 1
        while (true) {
            val numbered = if (ext.isEmpty()) "$base ($index)" else "$base ($index).$ext"
            val candidate = File(destination, numbered)
            if (!candidate.exists()) return candidate
            index++
        }
    }

    private fun sameVolume(context: Context, first: File, second: File): Boolean {
        val roots = NomediaScanner.storageRoots(context)
        return volumeOf(roots, first) == volumeOf(roots, second)
    }

    /** The storage root a file sits under, or its parent when no volume claims it. */
    private fun volumeOf(roots: List<File>, file: File): String {
        val path = file.absolutePath
        val root = roots
            .filter { path == it.absolutePath || path.startsWith(it.absolutePath + File.separator) }
            .maxByOrNull { it.absolutePath.length }
        return root?.absolutePath ?: file.parent.orEmpty()
    }

    private fun describe(error: Exception): String {
        val text = error.message.orEmpty().lowercase()
        return when {
            "enospc" in text || "no space" in text -> "the destination is full"
            "eacces" in text || "eperm" in text || "permission denied" in text ||
                error is SecurityException -> "storage access was denied"
            "erofs" in text || "read-only" in text -> "the volume is mounted read-only"
            else -> "the file could not be copied"
        }
    }
}
