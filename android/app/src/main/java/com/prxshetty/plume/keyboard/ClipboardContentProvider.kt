package com.prxshetty.plume.keyboard

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileNotFoundException

/** Serves kept clipboard images to editors we handed them to. Gboard keeps its clipboard images behind a custom
 * provider like this one rather than a stock FileProvider, and loaders in chat apps ask it MediaStore-style
 * questions (display name, size, mime type, dimensions) that FileProvider's narrow cursor cannot answer — they
 * read that as a broken file. This provider answers those columns from the stored file itself, and grants are
 * still made explicitly to the editor's package before a commit or clipboard put. */
internal class ClipboardContentProvider : ContentProvider() {

    private fun fileFor(uri: Uri): File? {
        val parts = uri.pathSegments
        if (parts.isEmpty() || parts.size > 2) return null
        val name = Uri.decode(parts.last())
        if (name.isBlank() || name.contains('/') || name.contains("..")) return null
        val context = context ?: return null
        // Short-lived GIF search results live in cache and are deliberately outside clipboard-history sweeping.
        val root = if (parts.size == 2 && parts.first() == "gifs") File(context.cacheDir, "gifs")
            else File(context.filesDir, ClipboardHistory.IMAGES_DIR_NAME)
        val dir = root.canonicalFile
        val file = File(dir, name).canonicalFile
        return file.takeIf { it.parentFile == dir }
    }

    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?,
                       selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val file = fileFor(uri) ?: return MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME))
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(file.path, bounds) }
        val mime = getType(uri)
        val values: Map<String, Any?> = mapOf(
            OpenableColumns.DISPLAY_NAME to file.name,
            OpenableColumns.SIZE to file.length(),
            "mime_type" to mime,
            "width" to bounds.outWidth,
            "height" to bounds.outHeight,
        )
        val columns = projection?.toList() ?: values.keys.toList()
        return MatrixCursor(columns.toTypedArray()).apply {
            addRow(columns.map { values[it] }.toTypedArray())
        }
    }

    override fun getType(uri: Uri): String? {
        val file = fileFor(uri) ?: return null
        val ext = file.name.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: ClipboardHistory.items(context!!).filterIsInstance<CopiedImage>()
                .firstOrNull { it.file == file.name }?.mime
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r" && mode != "rt") throw FileNotFoundException("read-only: $mode")
        val file = fileFor(uri)?.takeIf { it.isFile } ?: throw FileNotFoundException(uri.toString())
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri = uri
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
