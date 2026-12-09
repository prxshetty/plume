package com.prxshetty.plume.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

/** The optional photo behind the keyboard panel ("My themes" in Colours). One downscaled JPEG in private
 * storage; the palette's key colours still draw on top, with [scrim] darkening derived from the photo. */
internal object PanelPhoto {
    fun file(context: Context): File = File(File(context.filesDir, "appearance"), "panel.jpg")

    fun delete(context: Context) { file(context).delete() }

    /** Scrim alpha for a photo of the given average luminance (0..1): brighter photos get a heavier scrim. */
    fun scrim(luminance: Float): Float = (0.62f - luminance.coerceIn(0f, 1f) * 0.35f).coerceIn(0.35f, 0.60f)

    /** Copies [uri] into private storage, downscaled to at most [MAX_EDGE] px, and returns its scrim alpha. */
    fun save(context: Context, uri: Uri): Float? = runCatching {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return null
        val scaled = if (max(decoded.width, decoded.height) > MAX_EDGE) {
            val ratio = MAX_EDGE.toFloat() / max(decoded.width, decoded.height)
            Bitmap.createScaledBitmap(decoded,
                (decoded.width * ratio).toInt().coerceAtLeast(1), (decoded.height * ratio).toInt().coerceAtLeast(1), true)
        } else decoded
        val target = file(context)
        target.parentFile?.mkdirs()
        FileOutputStream(target).use { out -> scaled.compress(Bitmap.CompressFormat.JPEG, 80, out) }
        val tiny = Bitmap.createScaledBitmap(scaled, 24, 24, true)
        var sum = 0.0
        for (x in 0 until tiny.width) for (y in 0 until tiny.height) {
            val p = tiny.getPixel(x, y)
            sum += 0.2126 * ((p shr 16) and 0xFF) + 0.7152 * ((p shr 8) and 0xFF) + 0.0722 * (p and 0xFF)
        }
        scrim((sum / (24 * 24) / 255.0).toFloat())
    }.getOrNull()

    private const val MAX_EDGE = 1080
}
