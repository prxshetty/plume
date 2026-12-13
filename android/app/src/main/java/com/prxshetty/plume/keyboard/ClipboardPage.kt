package com.prxshetty.plume.keyboard

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import com.prxshetty.plume.R
import com.prxshetty.plume.useInter
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** The Hex menu's Clipboard page (Settings › Tools › Clipboard history): a line saying what a tap and a hold do, with
 * Clear set apart at its end, then the kept copies in two columns on key-coloured tiles, pinned first — each copy
 * under the column currently shorter, so a short text does not leave a row-mate's worth of empty tile under it and
 * the next picture nestles under the text instead of waiting below a tall image. Texts show their own lines (to five,
 * ellipsized); images show their thumbnail large enough in the cell to see the picture, with no caption needed. A tap
 * types the text or inserts the image and closes the menu, and a hold floats Pin/Unpin and Delete icons over the
 * copy on a small frosted pill — the tile's height does not change for them. A pin is shown by an icon, never a
 * word. Clear keeps no line of its own here: it sits in
 * the strip beside Done while this page shows, asking once before unpinned copies go and pinned ones stay. The tiles
 * take the theme's key colours, as the rest of the menu does. */
internal class ClipboardPage(private val context: Context, private val body: LinearLayout, private val paints: KeyPaints,
                             private val paste: (String) -> Unit, private val pasteImage: (CopiedImage) -> Unit,
                             private val redraw: () -> Unit) {
    /** The copy whose pin/delete buttons are showing, by its key; null when none. */
    var holding: String? = null
    private val density = context.resources.displayMetrics.density
    private fun dp(n: Float) = (density * n).roundToInt()
    private fun s(id: Int) = context.getString(id)
    private fun color(id: Int) = context.getColor(id)

    fun fill() {
        val items = ClipboardHistory.items(context)
        if (items.isEmpty()) {
            body.addView(text(s(R.string.keyboard_clipboard_empty), 14f, 450, paints.quiet).apply {
                gravity = Gravity.CENTER; setPadding(dp(16f), dp(28f), dp(16f), dp(28f))
            }, LinearLayout.LayoutParams(-1, -2))
            return
        }
        // Two columns, each new copy under the shorter one (by estimated heights, below): the next picture of a
        // short text sits under the text, not under a whole row's tallest tile.
        val columns = Array(2) { LinearLayout(context).apply { orientation = LinearLayout.VERTICAL } }
        val line = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        columns.forEachIndexed { index, column ->
            line.addView(column, LinearLayout.LayoutParams(0, -2, 1f).apply {
                if (index > 0) marginStart = dp(KeyboardMetrics.GAP.toFloat())
            })
        }
        val heights = floatArrayOf(0f, 0f)
        items.forEach { item ->
            val target = if (heights[0] <= heights[1]) 0 else 1
            // Both block kinds span their column: a text wraps its lines, an image fills the width edge to edge.
            columns[target].addView(tile(item), LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = dp(KeyboardMetrics.GAP)
            })
            heights[target] += estimate(item) + dp(KeyboardMetrics.GAP.toFloat())
        }
        val side = dp(KeyboardMetrics.SIDE + KeyboardMetrics.GAP / 2)
        body.addView(line, LinearLayout.LayoutParams(-1, -2).apply {
            marginStart = side; marginEnd = side; topMargin = dp(KeyboardMetrics.GAP)
        })
        body.addView(View(context), LinearLayout.LayoutParams(-1, dp(KeyboardMetrics.GAP)))
    }

    private fun tile(item: CopiedItem): View {
        val held = item.key == holding
        // A frame, so a held copy's actions overlay it instead of growing it.
        val tile = FrameLayout(context).apply {
            background = keyShape(held)
            // An image fills its tile edge to edge; the tile's own rounded shape clips its corners instead of
            // a padded frame sitting around it.
            if (item is CopiedImage) {
                clipToOutline = true
                outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            }
        }
        val face = LinearLayout(context).apply {
            orientation = if (item is CopiedImage) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            if (item is CopiedImage) setPadding(0, 0, 0, 0) else setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
            // A text tile is only as tall as its lines (to the five it shows); an image's thumbnail sets its own.
            isFocusable = true; contentDescription = when (item) {
                is CopiedText -> item.text
                is CopiedImage -> s(R.string.keyboard_clipboard_image)
            } + if (item.pinned) ", " + s(R.string.keyboard_clipboard_pinned) else ""
            setOnClickListener {
                when (item) {
                    is CopiedText -> paste(item.text)
                    is CopiedImage -> pasteImage(item)
                }
            }
            // A hold floats the Pin/Unpin and Delete icons over the copy; tap still pastes.
            setOnLongClickListener { holding = if (held) null else item.key; redraw(); true }
            // TalkBack's actions in place of the hold.
            ViewCompat.addAccessibilityAction(this, s(if (item.pinned) R.string.keyboard_clipboard_unpin else R.string.keyboard_clipboard_pin)) { _, _ ->
                ClipboardHistory.pin(context, item, !item.pinned); redraw(); true
            }
            ViewCompat.addAccessibilityAction(this, s(R.string.keyboard_clipboard_delete)) { _, _ ->
                ClipboardHistory.delete(context, item); redraw(); true
            }
        }
        when (item) {
            is CopiedText -> {
                face.addView(text(ClipboardRules.preview(item.text), 15f, 450, paints.ink).apply {
                    maxLines = 5; ellipsize = TextUtils.TruncateAt.END
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }, LinearLayout.LayoutParams(-1, -2))
            }
            is CopiedImage -> {
                val framed = FrameLayout(context)
                val thumb = ImageView(context).apply {
                    // Width fills the column and the height is capped (see imageSize): CENTER_CROP fills that
                    // box edge to edge, cropping a tall screenshot's overflow instead of letterboxing it or
                    // letting it stretch a whole column down.
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                framed.addView(thumb, FrameLayout.LayoutParams(-1, imageSize(item).second))
                thumbInto(thumb, item)
                face.addView(framed, LinearLayout.LayoutParams(-1, -2))
            }
        }
        tile.addView(face, FrameLayout.LayoutParams(-1, -2))
        if (item.pinned) {
            // Just the pin itself, floating at the top-right: no circle, no shadow, and nothing in the layout
            // moves for it — it may sit over the copy's own corner, which is fine for a preview.
            tile.addView(pinIcon().apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, FrameLayout.LayoutParams(dp(16f), dp(16f), Gravity.TOP or Gravity.END).apply {
                marginEnd = dp(6f); topMargin = dp(6f)
            })
        }
        if (held) {
            // The same two icons, floating over the copy's bottom-right corner on a small pill in the keyboard
            // panel's own colour gone nearly opaque, so its boundary reads against any tile while holding never
            // makes the tile taller. Icons stay at the pinned marker's size (16dp).
            val pill = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = GradientDrawable().apply {
                    cornerRadius = dp(15f).toFloat()
                    setColor((paints.panel and 0x00FFFFFF) or (238 shl 24))
                }
                setPadding(dp(3f), dp(1f), dp(3f), dp(1f))
                elevation = dp(4f).toFloat()
            }
            fun action(icon: Int, label: String, act: () -> Unit) {
                val button = FrameLayout(context).apply {
                    contentDescription = label; isFocusable = true
                    setOnClickListener { act(); holding = null; redraw() }
                    addView(android.widget.ImageView(context).apply {
                        scaleType = ImageView.ScaleType.CENTER
                        setImageDrawable(context.getDrawable(icon)?.mutate()?.apply {
                            setTint(paints.ink); setBounds(0, 0, dp(16f), dp(16f))
                        })
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }, FrameLayout.LayoutParams(dp(16f), dp(16f), Gravity.CENTER))
                }
                pill.addView(button, LinearLayout.LayoutParams(dp(30f), dp(28f)))
            }
            action(R.drawable.ic_pin,
                s(if (item.pinned) R.string.keyboard_clipboard_unpin else R.string.keyboard_clipboard_pin)) {
                ClipboardHistory.pin(context, item, !item.pinned)
            }
            action(R.drawable.ic_trash, s(R.string.keyboard_clipboard_delete)) {
                ClipboardHistory.delete(context, item)
            }
            tile.addView(pill, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply {
                marginEnd = dp(6f); bottomMargin = dp(6f)
            })
            tile.post { tile.requestRectangleOnScreen(Rect(0, 0, tile.width, tile.height)) }
        }
        return tile
    }

    /** The width a column can give a tile, in pixels: the menu's full width less its two side margins and the gap
     * between the columns, halved. */
    private fun columnWidth(): Int {
        val screen = context.resources.displayMetrics.widthPixels
        val side = dp(KeyboardMetrics.SIDE + KeyboardMetrics.GAP / 2f)
        return ((screen - 2 * side - dp(KeyboardMetrics.GAP.toFloat())) / 2).coerceAtLeast(dp(100f))
    }

    /** A picture's display size in pixels: the full column width, with the height following its own aspect
     * ratio up to a cap of about two stacked text cards, so a tall screenshot does not take a whole column's
     * height. Head-only decode (no pixels). */
    private fun imageSize(image: CopiedImage): Pair<Int, Int> {
        val file = ClipboardHistory.imageFile(context, image)
        val src = if (file.isFile) file else ClipboardHistory.imageThumbFile(context, image)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { if (src != null) BitmapFactory.decodeFile(src.path, bounds) }
        if (bounds.outWidth <= 0 && src !== file) runCatching {
            BitmapFactory.decodeFile(file.path, bounds)
        }
        val w = bounds.outWidth.takeIf { it > 0 } ?: return columnWidth() to dp(100f)
        val h = bounds.outHeight.takeIf { it > 0 } ?: return columnWidth() to dp(100f)
        val width = columnWidth()
        val height = (width.toFloat() * h / w).roundToInt().coerceAtLeast(dp(48f))
        return width to minOf(height, dp(IMAGE_MAX_HEIGHT_DP))
    }

    /** A copy's height in pixels, estimated before any tile is measured, to place it under the shorter column:
     * an image's own sized thumbnail plus its padding, a text's lines at a cell's width (to the five shown).
     * Approximate is enough — the columns only ever drift by a tile's slack. */
    private fun estimate(item: CopiedItem): Float {
        val base = when (item) {
            is CopiedImage -> imageSize(item).second.toFloat()
            is CopiedText -> {
                val lines = ClipboardRules.preview(item.text).lines()
                    .sumOf { ((it.length + 19) / 20).coerceAtLeast(1) }
                dp(20f).toFloat() + lines.coerceAtMost(5) * dp(19f)
            }
        }
        return base
    }

    /** Fills [view] with the image's picture, decoded sampled off the main thread (the page is built on it) and
     * cached, so a redraw after Pin or Delete does not decode again. The stored thumbnail stands in when the
     * full bytes will not decode. */
    private fun thumbInto(view: ImageView, image: CopiedImage) {
        val key = image.file
        synchronized(cache) { cache[key] }?.let { view.setImageBitmap(it); return }
        val original = ClipboardHistory.imageFile(context, image)
        val thumb = ClipboardHistory.imageThumbFile(context, image)
        val (targetW, targetH) = imageSize(image)
        executor.execute {
            val bitmap = decodeSampled(original, targetW, targetH) ?: thumb?.let { decodeSampled(it, targetW, targetH) }
            if (bitmap != null) {
                synchronized(cache) { if (cache.size >= MAX_CACHED) cache.clear(); cache[key] = bitmap }
                view.post { view.setImageBitmap(bitmap) }
            }
        }
    }

    /** Decodes [file] at the largest sampled size that still covers the tile's box in both dimensions, so a
     * cropped tall image stays sharp at cell width without decoding the whole picture. */
    private fun decodeSampled(file: File, targetW: Int, targetH: Int): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= targetW && bounds.outHeight / (sample * 2) >= targetH) sample *= 2
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()

    /** A key's own look: its colour and corner, darker while pressed; a held tile keeps the pressed colour. */
    private fun keyShape(held: Boolean): StateListDrawable {
        fun shape(c: Int) = GradientDrawable().apply { cornerRadius = KeyboardMetrics.CORNER * density; setColor(c) }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), shape(paints.pressed))
            addState(intArrayOf(), shape(if (held) paints.modifier else paints.key))
        }
    }

    /** The pinned marker, tinted to the tile's ink: an icon instead of the word Pinned. */
    private fun pinIcon() = android.widget.ImageView(context).apply {
        setImageResource(R.drawable.ic_pin); setColorFilter(paints.quiet)
    }

    private fun text(value: String, size: Float, weight: Int, color: Int) = TextView(context).apply {
        text = value; setTextSize(TypedValue.COMPLEX_UNIT_DIP, size); useInter(weight); includeFontPadding = false
        setTextColor(color)
    }

    private companion object {
        /** Tallest an image tile may be, about two stacked text cards, however tall the picture itself is. */
        const val IMAGE_MAX_HEIGHT_DP = 176f
        const val MAX_CACHED = 10
        val executor = Executors.newSingleThreadExecutor { Thread(it, "Hex clipboard thumbs").apply { isDaemon = true } }
        val cache = mutableMapOf<String, Bitmap>()
    }
}
