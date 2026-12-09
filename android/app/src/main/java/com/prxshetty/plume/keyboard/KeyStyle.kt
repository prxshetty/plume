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

/** One versioned appearance descriptor in "typing" prefs: the shape plus every colour override. The chosen
 * [KeyColor] theme stays a separate preference and is the base palette; null here means "use the theme/derived
 * colour". Clean break at v4: older values are ignored and the keyboard returns to its defaults. */
internal data class KeyStyle(
    val version: Int = VERSION,
    val shape: KeyShape = KeyShape.Rounded,
    val radiusDp: Float = 7f,
    /** Key face. Its pressed state and, unless [popup] is set, the pop-up colours derive from it. */
    val key: Int? = null,
    /** Label ink. Null uses [autoText] to choose between contrast and the theme's own ink. */
    val text: Int? = null,
    val panel: Int? = null,
    val panelEnd: Int? = null,
    /** The user turned the panel gradient off, so a theme's gradient end does not apply. */
    val noGradient: Boolean = false,
    /** On-tap pop-up bubble; its rim and selected option derive from it. */
    val popup: Int? = null,
    /** With no explicit [text], choose black or white for contrast on overridden surfaces; off keeps theme inks. */
    val autoText: Boolean = true,
    /** A photo behind the panel (files/appearance/panel.jpg); [panelScrim] is its darkening overlay alpha. */
    val panelImage: Boolean = false,
    val panelScrim: Float = 0.45f,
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
        put("key", key?.let { hex(it) })
        put("text", text?.let { hex(it) })
        put("panel", panel?.let { hex(it) })
        put("panelEnd", panelEnd?.let { hex(it) })
        put("noGradient", noGradient)
        put("popup", popup?.let { hex(it) })
        put("autoText", autoText)
        put("panelImage", panelImage)
        put("panelScrim", panelScrim.toDouble())
    }.toString()

    companion object {
        /** Clean break: earlier versions are ignored rather than migrated. */
        const val VERSION = 4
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
                    key = json.stringColour("key"),
                    text = json.stringColour("text"),
                    panel = json.stringColour("panel"),
                    panelEnd = json.stringColour("panelEnd"),
                    noGradient = json.optBoolean("noGradient", false),
                    popup = json.stringColour("popup"),
                    autoText = json.optBoolean("autoText", Default.autoText),
                    panelImage = json.optBoolean("panelImage", false),
                    panelScrim = json.optDouble("panelScrim", Default.panelScrim.toDouble()).toFloat()
                        .coerceIn(0f, 0.75f),
                    version = VERSION)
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
