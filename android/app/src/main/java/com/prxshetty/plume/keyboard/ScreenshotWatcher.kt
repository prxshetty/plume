package com.prxshetty.plume.keyboard

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import com.prxshetty.plume.typing.TypingPreferences
import java.util.concurrent.Executors

/** The screenshot rules without Android, so they can be checked in a plain unit test. */
internal object ScreenshotRules {
    /** MediaStore's DATE_ADDED is seconds since the epoch, while history's timestamps are milliseconds. Some
     * devices or providers hand back milliseconds, so accept either: anything this large is already ms. */
    fun dateToMillis(value: Long): Long =
        if (value > 100_000_000_000L) value else value * 1000L

    /** Whether a saved picture reads as a screenshot: the Screenshots folder or the "Screenshot_" filename Pixel
     * and most other phones use. */
    fun isScreenshot(relativePath: String?, displayName: String?): Boolean {
        val path = relativePath.orEmpty()
        val name = displayName.orEmpty()
        return path.contains("screenshot", ignoreCase = true) ||
            name.startsWith("screenshot", ignoreCase = true)
    }
}

/** Settings › Clipboard › Add screenshots: Android saves a screenshot without putting it on the clipboard, so a
 * clipboard listener alone never sees one. While Clipboard history, images and this switch are on and photo access
 * is granted, a MediaStore observer watches for newly saved pictures; the ones Android names as screenshots are
 * handed to [ClipboardHistory] through the same path as a copied image. Nothing older than the moment watching
 * started is taken, so enabling it never imports a person's existing gallery. */
internal object ScreenshotWatcher {
    /** Android 13 split storage into media permissions; below it the old external-storage permission covers photos. */
    fun permission(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Manifest.permission.READ_MEDIA_IMAGES
        else Manifest.permission.READ_EXTERNAL_STORAGE

    fun granted(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, permission()) == PackageManager.PERMISSION_GRANTED

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "Hex screenshots").apply { isDaemon = true } }
    private var observer: ContentObserver? = null
    /** Newest DATE_ADDED already taken: nothing saved before the switch went on (or before the last scan) is added. */
    private var lastSeen = 0L

    /** Whether the observer should run now: every clipboard/metadata/permission condition in one place. */
    fun shouldRun(prefs: TypingPreferences): Boolean =
        prefs.clipboardHistory && prefs.includeClipboardImages && prefs.clipboardScreenshots

    /** Starts or stops watching as the settings change. Starting sets the low-water mark to now, so existing
     * screenshots are left alone; stopping forgets it so a later start begins fresh. */
    @Synchronized fun sync(context: Context, prefs: TypingPreferences) {
        val want = shouldRun(prefs) && granted(context)
        if (want && observer == null) {
            lastSeen = System.currentTimeMillis()
            val watcher = object : ContentObserver(main) {
                override fun onChange(selfChange: Boolean) = scan(context.applicationContext)
                override fun onChange(selfChange: Boolean, uri: Uri?) = scan(context.applicationContext)
            }
            context.applicationContext.contentResolver.registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, watcher)
            observer = watcher
        } else if (!want && observer != null) {
            val watcher = observer ?: return
            context.applicationContext.contentResolver.unregisterContentObserver(watcher)
            observer = null
            lastSeen = 0L
        }
    }

    @Synchronized fun stop(context: Context) {
        observer?.let { context.applicationContext.contentResolver.unregisterContentObserver(it) }
        observer = null
        lastSeen = 0L
    }

    /** A MediaStore change, read off the main thread: only pictures saved after [lastSeen] and named as screenshots
     * go to Clipboard history. DATE_ADDED is the save time, so a screenshot reads as a copy made at that moment. */
    private fun scan(context: Context) {
        worker.execute {
            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.RELATIVE_PATH,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.MIME_TYPE,
            )
            val since = synchronized(this) { lastSeen }
            val found = mutableListOf<Triple<Uri, String, Long>>()
            var newest = since
            runCatching {
                // DATE_ADDED is in seconds; lastSeen is in milliseconds (see [dateToMillis]).
                context.contentResolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, projection,
                    "${MediaStore.Images.Media.DATE_ADDED} >= ?", arrayOf((since / 1000L).toString()),
                    "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { rows ->
                    val id = rows.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    val at = rows.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                    val path = rows.getColumnIndex(MediaStore.Images.Media.RELATIVE_PATH)
                    val name = rows.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
                    val type = rows.getColumnIndex(MediaStore.Images.Media.MIME_TYPE)
                    while (rows.moveToNext()) {
                        val date = ScreenshotRules.dateToMillis(rows.getLong(at))
                        if (date <= since) continue
                        if (date > newest) newest = date
                        if (!ScreenshotRules.isScreenshot(if (path >= 0) rows.getString(path) else null,
                                if (name >= 0) rows.getString(name) else null)) continue
                        val mime = if (type >= 0) rows.getString(type) else null
                        found += Triple(ContentUris.withAppendedId(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, rows.getLong(id)),
                            mime?.takeIf { it.startsWith("image/") } ?: "image/png", date)
                    }
                }
            }
            val watching = synchronized(this) {
                if (observer != null && newest > since) lastSeen = maxOf(lastSeen, newest)
                observer != null
            }
            // A scan that was still running when the switch went off adds nothing.
            if (watching) found.forEach { (uri, mime, at) -> ClipboardHistory.addScreenshot(context, uri, mime, at) }
        }
    }
}
