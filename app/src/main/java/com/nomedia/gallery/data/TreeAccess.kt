package com.nomedia.gallery.data

import android.content.Context
import android.content.Intent
import android.content.UriPermission
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.util.Log
import java.io.File

/**
 * Writes the hide markers through a folder the user handed over with the Storage Access
 * Framework.
 *
 * All files access is enough for internal shared storage, and Android documents that it also
 * opens the *root* of an SD card, but it does not promise write access there: on many devices a
 * plain `File.createNewFile()` inside a card folder still answers EACCES. A persisted SAF tree
 * grant is the one thing the platform does honour on every volume, so this is the fallback used
 * when a direct write is denied.
 */
object TreeAccess {
    /** The system provider that backs "Internal storage" and SD cards in the folder picker. */
    const val AUTHORITY = "com.android.externalstorage.documents"

    private const val READ_WRITE =
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    /** True when a persisted grant already covers this folder, so no dialog is needed. */
    fun hasGrant(context: Context, folder: File): Boolean = resolve(context, folder) != null

    /** Asks the user for the smallest tree that can contain [folder], starting at its volume. */
    fun requestIntent(context: Context, folder: File): Intent {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(READ_WRITE or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        val root = volumeRoot(context, folder)
        val initial = root?.let { documentUri(it) }
        if (initial != null) intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI, initial)
        return intent
    }

    /** Keeps the grant across restarts. [flags] are the flags the picker reported. */
    fun persist(context: Context, uri: Uri, flags: Int): Boolean {
        val usable = flags and READ_WRITE
        if (usable == 0) return false
        return try {
            context.contentResolver.takePersistableUriPermission(uri, usable)
            true
        } catch (error: SecurityException) {
            Log.w("Hush", "Could not keep access to $uri", error)
            false
        }
    }

    /**
     * Writes both markers through a grant. Null means no grant covers the folder, so the caller
     * can offer one; false means the grant exists but the write still failed.
     */
    fun hide(context: Context, folder: File): Boolean? {
        if (resolve(context, folder) == null) return null
        val owned = writeMarker(context, folder, NomediaScanner.MARKER_OWNED)
        val omit = writeMarker(context, folder, NomediaScanner.MARKER_OMIT)
        return owned && omit && File(folder, NomediaScanner.MARKER_OMIT).isFile
    }

    /**
     * Deletes the markers through a grant, for a card whose plain deletes are denied. Null means
     * no grant covers the folder yet, so the caller can offer one; false means the grant exists
     * but the markers are still there.
     */
    fun unhide(context: Context, folder: File): Boolean? {
        if (resolve(context, folder) == null) return null
        deleteMarker(context, folder, NomediaScanner.MARKER_OMIT)
        deleteMarker(context, folder, NomediaScanner.MARKER_OWNED)
        return !File(folder, NomediaScanner.MARKER_OMIT).exists()
    }

    /**
     * True when [folder] lives on a card rather than internal shared storage. A card is the
     * volume whose plain file writes Android does not promise, so it is the one worth asking a
     * folder grant for. An unknown volume is treated as a card: better one extra prompt than a
     * hide that silently fails.
     */
    fun isRemovable(context: Context, folder: File): Boolean {
        val root = volumeRoot(context, folder) ?: return true
        return root.absolutePath != Environment.getExternalStorageDirectory().absolutePath
    }

    private fun writeMarker(context: Context, folder: File, name: String): Boolean {
        val (treeUri, parent) = resolve(context, folder) ?: return false
        if (child(context, treeUri, parent, name) != null) return true
        val resolver = context.contentResolver
        val created = try {
            DocumentsContract.createDocument(resolver, parent, "application/octet-stream", name)
        } catch (error: Exception) {
            Log.w("Hush", "Could not create $name in $folder", error)
            null
        }
        if (created != null) {
            if (displayName(context, created) == name) return true
            // Some providers append an extension based on the MIME type; rename to the exact name.
            val renamed = try {
                DocumentsContract.renameDocument(resolver, created, name)
            } catch (_: Exception) {
                null
            }
            if (renamed != null && displayName(context, renamed) == name) return true
            try {
                DocumentsContract.deleteDocument(resolver, created)
            } catch (_: Exception) {
                // Nothing else to try.
            }
        }
        return child(context, treeUri, parent, name) != null
    }

    private fun deleteMarker(context: Context, folder: File, name: String) {
        val (treeUri, parent) = resolve(context, folder) ?: return
        val document = child(context, treeUri, parent, name) ?: return
        try {
            DocumentsContract.deleteDocument(context.contentResolver, document)
        } catch (error: Exception) {
            Log.w("Hush", "Could not delete $name in $folder", error)
        }
    }

    private fun displayName(context: Context, document: Uri): String? {
        val projection = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
        return try {
            context.contentResolver.query(document, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    /** The tree plus document of [folder], using the longest persisted grant that covers it. */
    private fun resolve(context: Context, folder: File): Pair<Uri, Uri>? {
        val path = folder.absolutePath
        val grants = context.contentResolver.persistedUriPermissions
            .filter { it.isReadPermission && it.isWritePermission }
            .sortedByDescending { root(it)?.absolutePath?.length ?: 0 }
        for (grant in grants) {
            val base = root(grant) ?: continue
            if (path != base.absolutePath && !path.startsWith(base.absolutePath + File.separator)) {
                continue
            }
            val document = document(context, grant.uri, base, folder) ?: continue
            return grant.uri to document
        }
        return null
    }

    private fun root(grant: UriPermission): File? = root(grant.uri)

    /** Where a persisted tree starts on disk. Null for trees this fallback cannot use. */
    private fun root(uri: Uri): File? {
        if (uri.authority != AUTHORITY) return null
        val id = try {
            DocumentsContract.getTreeDocumentId(uri)
        } catch (_: Exception) {
            return null
        }
        val volume = id.substringBefore(':')
        val nested = id.substringAfter(':', "").trim('/')
        if (volume.isEmpty()) return null
        val base = if (volume.equals("primary", ignoreCase = true)) {
            Environment.getExternalStorageDirectory()
        } else {
            File("/storage/$volume")
        }
        return if (nested.isEmpty()) base else File(base, nested)
    }

    /** Walks the grant's children by display name, so any provider's id format works. */
    private fun document(context: Context, treeUri: Uri, base: File, folder: File): Uri? {
        val nested = folder.absolutePath.removePrefix(base.absolutePath).trim('/')
        var current = try {
            DocumentsContract.buildDocumentUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri),
            )
        } catch (_: Exception) {
            return null
        }
        if (nested.isEmpty()) return current
        for (segment in nested.split('/')) {
            if (segment.isEmpty()) continue
            current = child(context, treeUri, current, segment) ?: return null
        }
        return current
    }

    private fun child(context: Context, treeUri: Uri, parent: Uri, name: String): Uri? {
        val id = try {
            DocumentsContract.getDocumentId(parent)
        } catch (_: Exception) {
            return null
        }
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, id)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        )
        return try {
            context.contentResolver.query(children, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    if (cursor.getString(1) == name) {
                        return DocumentsContract.buildDocumentUriUsingTree(treeUri, cursor.getString(0))
                    }
                }
                null
            }
        } catch (error: Exception) {
            Log.w("Hush", "Could not list $parent", error)
            null
        }
    }

    /** The storage volume [folder] sits on, used as the picker's starting point. */
    private fun volumeRoot(context: Context, folder: File): File? {
        val path = folder.absolutePath
        return NomediaScanner.storageRoots(context)
            .filter {
                path == it.absolutePath || path.startsWith(it.absolutePath + File.separator)
            }
            .maxByOrNull { it.absolutePath.length }
    }

    private fun documentUri(volumeRoot: File): Uri? {
        val path = volumeRoot.absolutePath
        val primary = Environment.getExternalStorageDirectory().absolutePath
        val id = if (path == primary || path == "/storage/emulated/0") {
            "primary:"
        } else {
            val volume = path.substringAfterLast('/')
            if (volume.isEmpty() || !path.startsWith("/storage/")) null else "$volume:"
        } ?: return null
        return DocumentsContract.buildDocumentUri(AUTHORITY, id)
    }
}
