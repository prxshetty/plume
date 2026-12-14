package com.prxshetty.plume.ask

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.content.Context
import android.net.Uri
import android.os.PersistableBundle
import android.webkit.MimeTypeMap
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

    /** Hands a content URI to the editor as an image. The URI must come from a provider that grants permissions:
     * [targetPackage] (the editor's own) is granted read access first, because the grant flag below alone does
     * not let the editor open the stream — it then reports the image as unloadable. */
    fun commit(context: Context, ic: InputConnection, uri: Uri, label: String, mime: String = "image/*",
               targetPackage: String? = null): Boolean {
        if (targetPackage != null) runCatching {
            context.grantUriPermission(targetPackage, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (ic.commitContent(InputContentInfo(uri, ClipDescription(label, arrayOf(mime)), null),
                InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null)) return true
        return false
    }

    /** When commitContent is refused, put the image on the clipboard instead. Marked as Hex's own copy, so
     * Clipboard history does not take it again as a fresh copy (and re-offer it) when the announcement lands.
     * The clipboard service itself grants a pasting app read access to the clip's Uri, so no manual grant is
     * made here (a null-target grant throws on current Android). */
    fun copyToClipboard(context: Context, uri: Uri, label: String, targetPackage: String? = null): Boolean {
        return try {
            // The app that will paste needs read access to our provider Uri; without an explicit grant it
            // can see the clip but cannot open the image ("something is wrong with this file").
            if (targetPackage != null) runCatching {
                context.grantUriPermission(targetPackage, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            // Built by hand rather than ClipData.newUri: newUri asks the resolver for the Uri's type, and that
            // provider query can crash (an ActivityThread acquireProvider NPE) for our own FileProvider on
            // some Android versions. The clip carries the type itself, from the file extension when there is one.
            val mime = uri.lastPathSegment?.substringAfterLast('.', "")?.let {
                MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.lowercase())
            } ?: "image/*"
            val clip = ClipData(ClipDescription(label, arrayOf(mime)), ClipData.Item(uri))
            clip.description.extras = PersistableBundle().apply {
                putBoolean(com.prxshetty.plume.keyboard.ClipboardRules.OWN, true)
            }
            context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(clip)
            true
        } catch (e: Exception) {
            // The keyboard must never die for a failed paste: the fallback simply does not happen.
            false
        }
    }
}
