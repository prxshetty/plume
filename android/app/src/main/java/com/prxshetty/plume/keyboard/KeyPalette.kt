package com.prxshetty.plume.keyboard

/** Resolves the final palette in one order: explicit override, derived from its parent, theme, system default.
 * Auto text derivation is per surface: it only fills in where the user overrode that surface (or, for shape None,
 * the panel labels sit on). With no overrides the theme's designed pairs are returned untouched.
 * Pure so the precedence and the "None" shape can be tested without Android. */
internal object KeyPalette {
    /** What the chosen theme (or Automatic's resources) supplies, including its designed ink pairs. */
    data class Base(val key: Int, val modifier: Int, val pressed: Int, val popup: Int,
                    val popupRim: Int, val popupInk: Int, val choice: Int, val choiceInk: Int, val ink: Int,
                    val quiet: Int, val panel: Int, val panelEnd: Int?, val keyEdge: Int?)

    data class Resolved(val key: Int, val modifier: Int, val pressed: Int, val ink: Int, val quiet: Int,
                        val popup: Int, val popupRim: Int, val popupInk: Int, val choice: Int, val choiceInk: Int,
                        val panel: Int, val panelEnd: Int?, val keyEdge: Int?, val panelImage: Boolean)

    fun resolve(style: KeyStyle, base: Base): Resolved {
        // Shape None draws no face: there is nothing to fill, so the key override is ignored. Labels sit on the
        // panel instead, so auto text contrasts against the resolved panel and an explicit text still applies.
        val flat = style.shape == KeyShape.Flat
        val customKey = if (flat) null else style.key
        val keyOverridden = customKey != null
        val popupOverridden = style.popup != null
        val key = customKey ?: base.key
        val modifier = customKey ?: base.modifier
        val toward = if (isLight(key)) BLACK else WHITE
        val pressed = customKey?.let { blend(it, toward, 0.18f) } ?: base.pressed
        val keyEdge = if (flat) null else customKey?.let { blend(it, toward, 0.25f) } ?: base.keyEdge

        // A popup override stands on its own; otherwise the popup follows a custom key, else the theme.
        val bubble = style.popup
        val popup = bubble ?: customKey?.let { blend(it, toward, 0.10f) } ?: base.popup
        val popupRim = bubble?.let { blend(it, if (isLight(it)) BLACK else WHITE, 0.15f) }
            ?: customKey?.let { blend(it, toward, 0.25f) } ?: base.popupRim
        val choice = bubble?.let { blend(it, if (isLight(it)) BLACK else WHITE, 0.25f) }
            ?: customKey?.let { blend(it, toward, 0.30f) } ?: base.choice

        val panel = style.panel ?: base.panel
        val panelEnd = style.panelEnd ?: if (style.noGradient) null else base.panelEnd
        val derivePopupInk = style.autoText && (popupOverridden || keyOverridden)
        val background = if (flat) panel else key
        val ink = style.text ?: if (style.autoText && (keyOverridden || flat))
            KeyStyle.labelOn(background).first else base.ink
        val popupInk = style.text ?: if (derivePopupInk) KeyStyle.labelOn(popup).first else base.popupInk
        val choiceInk = style.text ?: if (derivePopupInk) KeyStyle.labelOn(choice).first else base.choiceInk
        val quiet = if (style.text != null || keyOverridden || flat) quietOn(ink) else base.quiet

        // A photo can be busy: keep every face near-opaque so it cannot bleed through labels.
        fun floor(c: Int) = if (style.panelImage) alphaFloor(c, 204) else c
        return Resolved(floor(key), floor(modifier), floor(pressed), ink, quiet,
            floor(popup), floor(popupRim), popupInk, floor(choice), choiceInk, panel, panelEnd, keyEdge,
            style.panelImage)
    }

    private fun isLight(c: Int) = KeyStyle.labelOn(c).first == BLACK

    private fun opaque(rgb: Int) = rgb or (0xFF shl 24)

    private fun alphaFloor(c: Int, alpha: Int): Int {
        val have = (c ushr 24) and 0xFF
        return if (have >= alpha) c else (alpha shl 24) or (c and 0xFFFFFF)
    }

    private fun quietOn(ink: Int) = if (ink == BLACK) opaque(0x525763) else 0xB3FFFFFF.toInt()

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
