package com.prxshetty.plume.keyboard

import com.prxshetty.plume.R
import org.json.JSONObject
import kotlin.math.min

/** Drawn shape of a keycap. The whole key view stays the touch target: only [face] is shaped. */
internal enum class KeyShape { Rounded, Pill, Square, Flat, Custom }

internal val KeyShape.label get() = when (this) {
    KeyShape.Rounded -> R.string.appearance_shape_rounded
    KeyShape.Pill -> R.string.appearance_shape_pill
    KeyShape.Square -> R.string.appearance_shape_square
    KeyShape.Flat -> R.string.appearance_shape_flat
    KeyShape.Custom -> R.string.appearance_shape_custom
}

/** One versioned value in "typing" prefs. Defaults are the keyboard as it was, so an existing install sees no change.
 * A value with an unknown version falls back to the defaults rather than drawing older keys with new meanings. */
internal data class KeyStyle(
    val version: Int = VERSION,
    val shape: KeyShape = KeyShape.Rounded,
    val radiusDp: Float = 7f,
    val border: Boolean = false,
    val borderDp: Float = 1f,
    val borderColor: Int? = null,
    val keyFill: Int? = null,
    val panelEnd: Int? = null,
    val autoContrast: Boolean = true,
) {
    /** The keycap radius for this size, in pixels. A pill is half the shorter side; Flat has no face to round. */
    fun radius(width: Int, height: Int, density: Float): Float = when (shape) {
        KeyShape.Rounded -> 7f * density
        KeyShape.Pill -> min(width, height) / 2f
        KeyShape.Square -> 0f
        KeyShape.Flat -> 0f
        KeyShape.Custom -> radiusDp.coerceIn(0f, 32f) * density
    }

    fun encode(): String = JSONObject().apply {
        put("v", VERSION)
        put("shape", shape.name)
        put("radius", radiusDp.toDouble())
        put("border", border)
        put("borderDp", borderDp.toDouble())
        put("borderColor", borderColor?.let { hex(it) })
        put("keyFill", keyFill?.let { hex(it) })
        put("panelEnd", panelEnd?.let { hex(it) })
        put("autoContrast", autoContrast)
    }.toString()

    companion object {
        const val VERSION = 1
        val Default = KeyStyle()

        /** A few colours for the custom overrides, beside "from theme". Opaque ARGB values. */
        val Swatches = listOf(0xFFFFFFFF.toInt(), 0xFF191C20.toInt(), 0xFF3A4A5A.toInt(), 0xFF2E6B4F.toInt(),
            0xFF8A3A3A.toInt(), 0xFF4A3A75.toInt(), 0xFF8A6A2A.toInt(), 0xFF007AFF.toInt())

        fun decode(value: String?): KeyStyle {
            if (value.isNullOrEmpty()) return Default
            return try {
                val json = JSONObject(value)
                if (json.optInt("v", -1) != VERSION) return Default
                Default.copy(
                    shape = runCatching { KeyShape.valueOf(json.getString("shape")) }.getOrDefault(Default.shape),
                    radiusDp = json.optDouble("radius", Default.radiusDp.toDouble()).toFloat().coerceIn(0f, 32f),
                    border = json.optBoolean("border", Default.border),
                    borderDp = json.optDouble("borderDp", Default.borderDp.toDouble()).toFloat().coerceIn(0f, 4f),
                    borderColor = json.stringColour("borderColor"),
                    keyFill = json.stringColour("keyFill"),
                    panelEnd = json.stringColour("panelEnd"),
                    autoContrast = json.optBoolean("autoContrast", Default.autoContrast))
            } catch (_: Throwable) { Default }
        }

        private fun hex(colour: Int) = colour.toUInt().toString(16).padStart(8, '0')

        private fun JSONObject.stringColour(name: String): Int? {
            val value = optString(name, "")
            if (value.isEmpty()) return null
            return runCatching { value.toUInt(16).toInt() }.getOrNull()
        }

        /** Which of the two readable label colours wins on [fill], and the resulting contrast ratio. */
        fun labelOn(fill: Int): Pair<Int, Double> {
            val dark = contrast(fill, BLACK)
            val light = contrast(fill, WHITE)
            return if (dark >= light) BLACK to dark else WHITE to light
        }

        /** WCAG relative-luminance contrast. A ratio under 4.5 is called out in Settings. */
        fun contrast(a: Int, b: Int): Double {
            val x = luminance(a); val y = luminance(b)
            return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
        }

        private fun luminance(c: Int): Double {
            fun channel(v: Int): Double {
                val s = v / 255.0
                return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * channel((c shr 16) and 0xFF) + 0.7152 * channel((c shr 8) and 0xFF) +
                0.0722 * channel(c and 0xFF)
        }

        private const val BLACK = 0xFF000000.toInt()
        private const val WHITE = -1
    }
}
