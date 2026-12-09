package com.prxshetty.plume.keyboard

/** Resolves the final palette in one order: explicit override, derived from its parent, theme, system default.
 * Pure so the precedence and the "None" shape can be tested without Android. */
internal object KeyPalette {
    /** What the chosen theme (or Automatic's resources) supplies. */
    data class Base(val key: Int, val modifier: Int, val pressed: Int, val popup: Int,
                    val popupRim: Int, val choice: Int, val ink: Int, val panel: Int)

    data class Resolved(val key: Int, val modifier: Int, val pressed: Int, val ink: Int, val quiet: Int,
                        val popup: Int, val popupRim: Int, val choice: Int, val choiceInk: Int,
                        val panel: Int, val panelEnd: Int?)

    fun resolve(style: KeyStyle, base: Base): Resolved {
        // Shape None draws no face: there is nothing to fill, so the key override is ignored. Labels sit on the
        // panel instead, so auto text contrasts against the resolved panel and an explicit text still applies.
        val flat = style.shape == KeyShape.Flat
        val customKey = if (flat) null else style.key
        val panel = style.panel ?: base.panel
        val key = customKey ?: base.key
        val modifier = customKey ?: base.modifier
        val toward = if (isLight(key)) BLACK else WHITE
        val pressed = customKey?.let { blend(it, toward, 0.18f) } ?: base.pressed

        // A popup override stands on its own; otherwise the popup follows a custom key, else the theme.
        val bubble = style.popup
        val popup = bubble ?: customKey?.let { blend(it, toward, 0.10f) } ?: base.popup
        val popupRim = bubble?.let { blend(it, if (isLight(it)) BLACK else WHITE, 0.15f) }
            ?: customKey?.let { blend(it, toward, 0.25f) } ?: base.popupRim
        val choice = bubble?.let { blend(it, if (isLight(it)) BLACK else WHITE, 0.25f) }
            ?: customKey?.let { blend(it, toward, 0.30f) } ?: base.choice

        val background = if (flat) panel else key
        val ink = style.text ?: if (style.autoText) KeyStyle.labelOn(background).first else base.ink
        val choiceInk = style.text ?: if (style.autoText) KeyStyle.labelOn(popup).first else base.ink
        val quiet = if (isDark(ink)) opaque(0x525763) else 0xB3FFFFFF.toInt()
        return Resolved(key, modifier, pressed, ink, quiet, popup, popupRim, choice, choiceInk,
            panel, style.panelEnd)
    }

    private fun isLight(c: Int) = KeyStyle.labelOn(c).first == BLACK
    private fun isDark(c: Int) = KeyStyle.labelOn(c).first == WHITE

    private fun opaque(rgb: Int) = rgb or (0xFF shl 24)

    private fun blend(c: Int, toward: Int, amount: Float): Int {
        fun part(shift: Int): Int {
            val from = (c shr shift) and 0xFF
            val to = (toward shr shift) and 0xFF
            return (from * (1f - amount) + to * amount).toInt().coerceIn(0, 255)
        }
        return opaque(0) or (part(16) shl 16) or (part(8) shl 8) or part(0)
    }

    private const val BLACK = 0xFF000000.toInt()
    private const val WHITE = -1
}
