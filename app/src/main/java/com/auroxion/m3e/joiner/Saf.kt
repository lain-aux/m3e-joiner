package com.auroxion.m3e.joiner

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns

/**
 * Everything this app does with files goes through the Storage Access Framework: it holds no
 * storage permission, only the per-file grants the pickers hand back.
 */
object Saf {

    data class Info(val uri: Uri, val name: String, val size: Long?, val isDirectory: Boolean)

    fun info(resolver: ContentResolver, uri: Uri): Info? {
        val projection = arrayOf(
            OpenableColumns.DISPLAY_NAME,
            OpenableColumns.SIZE,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
        )
        return try {
            resolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@use null
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                val mimeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val name = if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                    cursor.getString(nameIndex)
                } else {
                    uri.lastPathSegment ?: "unnamed"
                }
                val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else null
                val mime = if (mimeIndex >= 0 && !cursor.isNull(mimeIndex)) cursor.getString(mimeIndex) else null
                Info(uri, name, size, mime == DocumentsContract.Document.MIME_TYPE_DIR)
            }
        } catch (t: Throwable) {
            null
        }
    }

    fun name(resolver: ContentResolver, uri: Uri): String? = info(resolver, uri)?.name

    fun size(resolver: ContentResolver, uri: Uri): Long? = info(resolver, uri)?.size

    /** Files directly inside a picked folder. Subfolders are skipped, not walked. */
    fun children(resolver: ContentResolver, treeUri: Uri): List<Info> {
        val parentId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (t: Throwable) {
            return emptyList()
        }
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        )
        val result = ArrayList<Info>()
        try {
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIndex = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                while (cursor.moveToNext()) {
                    val mime = if (mimeIndex >= 0 && !cursor.isNull(mimeIndex)) cursor.getString(mimeIndex) else null
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    if (idIndex < 0 || cursor.isNull(idIndex)) continue
                    val childUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, cursor.getString(idIndex))
                    val name = if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                        cursor.getString(nameIndex)
                    } else {
                        childUri.lastPathSegment ?: "unnamed"
                    }
                    val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else null
                    result += Info(childUri, name, size, false)
                }
            }
        } catch (t: Throwable) {
            return emptyList()
        }
        return result
    }

    fun delete(resolver: ContentResolver, uri: Uri): Boolean = try {
        DocumentsContract.deleteDocument(resolver, uri)
    } catch (t: Throwable) {
        false
    }
}
