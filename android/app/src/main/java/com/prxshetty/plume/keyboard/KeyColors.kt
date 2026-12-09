package com.prxshetty.plume.keyboard

import android.content.Context
import android.graphics.Color
import android.view.inputmethod.EditorInfo
import com.prxshetty.plume.R

/** Labs › Keyboard › Key colors: iPhone Hex's key themes (KeyboardTheme.swift), in the same colours so the two apps
 * match. A theme colours the keys only: every keycap, the special keys included, a pressed key, the pop-up and the
 * held key's options, an action field's enter key and the labels. The keyboard's background, the strip, the emoji
 * panel's grid and the Hex menu keep the system's light or dark. Automatic is the keys as they always were. */
internal enum class KeyColor(val key: String, val label: Int, val keys: KeyColorSet?) {
    Automatic("automatic", R.string.settings_automatic, null),
    /** Black keys with white labels, on whichever background the phone shows. */
    Black("black", R.string.key_color_black, KeyColorSet(keyFill = 0x000000, keyPressedFill = 0x2C2C2E,
        functionHeldFill = 0x48484A, bubbleFill = 0x1C1C1E, accentSelectFill = 0x3A3A3C, actionFill = 0x007AFF,
        actionPressedFill = 0x0062CC)),
    /** White keys with black labels: the light keys, kept in dark mode too. */
    White("white", R.string.key_color_white, KeyColorSet(darkLabels = true, keyFill = 0xFFFFFF, keyPressedFill = 0xD8DCE4,
        functionHeldFill = 0xC5C5C9, bubbleFill = 0xFFFFFF, accentSelectFill = 0xE3E3E6, actionFill = 0x007AFF,
        actionPressedFill = 0x0062CC)),
    // The tinted themes are OKLCH lightness 0.40 keys, each state a fixed step lighter at the theme's hue
    // (KeyboardTheme.swift has the recipe), and the theme's own action colour.
    Navy("navy", R.string.key_color_navy, KeyColorSet(keyFill = 0x294875, keyPressedFill = 0x416190,
        functionHeldFill = 0x4F70A0, bubbleFill = 0x345381, accentSelectFill = 0x4F70A0, actionFill = 0x2563EB,
        actionPressedFill = 0x1D4ED8)),
    Forest("forest", R.string.key_color_forest, KeyColorSet(keyFill = 0x215339, keyPressedFill = 0x3B6D51,
        functionHeldFill = 0x4A7B5F, bubbleFill = 0x2D5E44, accentSelectFill = 0x4A7B5F, actionFill = 0x1F7A4C,
        actionPressedFill = 0x186B41)),
    Ember("ember", R.string.key_color_ember, KeyColorSet(keyFill = 0x6E3524, keyPressedFill = 0x894E3C,
        functionHeldFill = 0x995D4A, bubbleFill = 0x7A402E, accentSelectFill = 0x995D4A, actionFill = 0xC2410C,
        actionPressedFill = 0x9A3412)),
    Burgundy("burgundy", R.string.key_color_burgundy, KeyColorSet(keyFill = 0x6F303C, keyPressedFill = 0x8B4955,
        functionHeldFill = 0x9B5763, bubbleFill = 0x7C3B47, accentSelectFill = 0x9B5763, actionFill = 0xBC4059,
        actionPressedFill = 0x9E354A));

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Automatic
    }
}

/** One theme's key colours (0xRRGGBB, opaque), the same in light and dark: iPhone Hex's KeyboardThemeColors, named
 * as there. Android has one pressed state for every key, so the iPhone's held steps are not used, except the special
 * key's held step as the pop-up's rim. */
internal class KeyColorSet(val darkLabels: Boolean = false, keyFill: Int, keyPressedFill: Int, functionHeldFill: Int,
                           bubbleFill: Int, accentSelectFill: Int, actionFill: Int, actionPressedFill: Int) {
    val keyFill = opaque(keyFill)
    val keyPressedFill = opaque(keyPressedFill)
    val functionHeldFill = opaque(functionHeldFill)
    val bubbleFill = opaque(bubbleFill)
    val accentSelectFill = opaque(accentSelectFill)
    val actionFill = opaque(actionFill)
    val actionPressedFill = opaque(actionPressedFill)
    /** A label or icon on a key, its pop-up or a held key's options. */
    val ink = if (darkLabels) Color.BLACK else Color.WHITE
    /** Row 1's digits, the space bar's language and a phone key's letters: white at 0.7 on tinted keys keeps 5:1 or
     * more, and on White iPhone Hex's grey. */
    val quiet = if (darkLabels) opaque(0x525763) else 0xB3FFFFFF.toInt()
    private companion object { fun opaque(rgb: Int) = rgb or 0xFF000000.toInt() }
}

/** The palette, in one place:
 *
 * - [KeyColor] sets every colour: key face, modifier, pressed, popup, held-option, labels and action key.
 * - Appearance's [KeyStyle.keyFill] is a child of that theme. When set, it replaces the face and *every* colour
 *   derived from it (pressed, popup, its rim, the held option and the labels), so a custom fill never leaves
 *   pop-ups in the old theme's colours. The action key keeps the theme's action colour.
 * - Choosing a theme clears the custom fill, so the theme applies again in full. That reset happens in Settings.
 * - Shape "None" [KeyShape.Flat] draws no face at all: there is nothing to fill, so the custom fill is ignored
 *   here and in Settings, and the theme's palette is used for the pop-ups.
 */
internal class KeyPaints(context: Context, val color: KeyColor, val style: KeyStyle = KeyStyle.Default) {
    private val set = color.keys
    private val custom = style.keyFill?.takeIf { style.shape != KeyShape.Flat }
    private val light = custom?.let(::isLight) ?: false
    private fun derived(amount: Float) = custom?.let { blend(it, if (light) Color.BLACK else Color.WHITE, amount) }

    /** Letters, special keys and the custom fill share one face colour, as under a theme. */
    val key = custom ?: set?.keyFill ?: context.getColor(R.color.key)
    val modifier = custom ?: set?.keyFill ?: context.getColor(R.color.modifier)
    val pressed = derived(0.18f) ?: set?.keyPressedFill ?: context.getColor(R.color.pressed)

    /** A custom fill chooses black or white labels unless auto contrast was turned off; a theme keeps its own ink. */
    val ink = if (custom != null && style.autoContrast) KeyStyle.labelOn(key).first
    else set?.ink ?: context.getColor(R.color.ink)
    val quiet = if (custom != null && style.autoContrast) quietOn(ink)
    else set?.quiet ?: context.getColor(R.color.quiet)

    /** The pop-up and held-option colours follow the same custom fill, not the theme it replaced. */
    val popup = derived(0.10f) ?: set?.bubbleFill ?: context.getColor(R.color.sheet)
    val popupRim = derived(0.25f) ?: set?.functionHeldFill ?: context.getColor(R.color.modifier)
    val choice = derived(0.30f) ?: set?.accentSelectFill ?: context.getColor(R.color.ink)
    val choiceInk = if (custom != null && style.autoContrast) KeyStyle.labelOn(choice).first
    else set?.ink ?: context.getColor(R.color.page)

    /** Send, Go, Search and Done stay in the theme's action colour; it is not a key-face colour. */
    fun action(editorAction: Int): Int? = set?.actionFill?.takeIf { isAction(editorAction) }
    val actionPressed get() = set?.actionPressedFill ?: pressed

    companion object {
        private fun isLight(c: Int) = KeyStyle.labelOn(c).first == Color.BLACK
        private fun blend(c: Int, toward: Int, amount: Float): Int {
            fun part(from: Int, to: Int) = (from * (1f - amount) + to * amount).toInt().coerceIn(0, 255)
            return Color.rgb(part(Color.red(c), Color.red(toward)), part(Color.green(c), Color.green(toward)),
                part(Color.blue(c), Color.blue(toward)))
        }
        private fun quietOn(ink: Int) = if (ink == Color.BLACK) opaque(0x525763) else 0xB3FFFFFF.toInt()
        private fun opaque(rgb: Int) = rgb or 0xFF000000.toInt()
        fun isAction(editorAction: Int) = editorAction == EditorInfo.IME_ACTION_SEND || editorAction == EditorInfo.IME_ACTION_GO ||
            editorAction == EditorInfo.IME_ACTION_SEARCH || editorAction == EditorInfo.IME_ACTION_DONE
    }
}
