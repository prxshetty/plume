package com.prxshetty.plume.ask

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PersistableBundle
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputContentInfo

/** Groundwork for local reaction images: Android's standard route from an IME into an editor, plus a clipboard
 * fallback. No Ask result is an image yet, but the result page can grow one without changing its shape. */
internal object ImageCommit {
    private val IMAGE_TYPES = listOf("image/png", "image/jpeg", "image/webp", "image/gif", "image/*")

    /** Whether the focused editor says it accepts images. Apps that do not should see no image reactions. */
    fun accepts(info: EditorInfo?): Boolean {
        val types = info?.contentMimeTypes ?: return false
        return types.any { offered -> IMAGE_TYPES.any { accepted ->
            offered.equals(accepted, ignoreCase = true) ||
                (accepted == "image/*" && offered.startsWith("image/", ignoreCase = true))
        } }
    }

    /** Hands a content URI to the editor as an image. The URI must come from a provider that grants permissions. */
    fun commit(context: Context, ic: InputConnection, uri: Uri, label: String): Boolean {
        if (ic.commitContent(InputContentInfo(uri, ClipDescription(label, arrayOf("image/*")), null),
                InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)) return true
        return false
    }

    /** When commitContent is refused, put the image on the clipboard instead. Marked as Hex's own copy, so
     * Clipboard history does not take it again as a fresh copy (and re-offer it) when the announcement lands. */
    fun copyToClipboard(context: Context, uri: Uri, label: String): Boolean {
        return try {
            context.grantUriPermission(null, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val clip = ClipData.newUri(context.contentResolver, label, uri) ?: return false
            clip.description.extras = PersistableBundle().apply {
                putBoolean(com.prxshetty.plume.keyboard.ClipboardRules.OWN, true)
            }
            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
            true
        } catch (e: SecurityException) {
            false
        }
    }
}
