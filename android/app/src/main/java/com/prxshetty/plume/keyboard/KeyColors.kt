package com.prxshetty.plume.keyboard

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.view.inputmethod.EditorInfo
import com.prxshetty.plume.R

/** A full-surface theme: panel (with optional gradient), keys, pop-up, labels and action key are one palette. A
 * theme is the base; Appearance overrides sit on top ([KeyPalette.resolve]). Automatic keeps the system's light or
 * dark resources; Dynamic follows the wallpaper's Material You tones. Names and ids are clean (test-app break). */
internal enum class KeyColor(val key: String, val label: Int, val keys: KeyColorSet?) {
    Automatic("system_auto", R.string.theme_system_auto, null),
    Dynamic("dynamic", R.string.theme_dynamic, null),
    DefaultLight("default_light", R.string.theme_default_light, KeyColorSet(
        panel = 0xE3E6EA, keyFill = 0xFFFFFF, keyPressedFill = 0xD9DEE4, functionHeldFill = 0xC9D1DB,
        bubbleFill = 0xFFFFFF, accentSelectFill = 0xDBEAFE, actionFill = 0x2563EB, actionPressedFill = 0x1D4ED8,
        darkLabels = true, keyEdge = 0xCBD3DE)),
    DefaultDark("default_dark", R.string.theme_default_dark, KeyColorSet(
        panel = 0x15181D, keyFill = 0x2B3038, keyPressedFill = 0x3D434E, functionHeldFill = 0x4B5260,
        bubbleFill = 0x22262E, accentSelectFill = 0x334155, actionFill = 0x60A5FA, actionPressedFill = 0x3B82F6)),
    Midnight("midnight", R.string.theme_midnight, KeyColorSet(
        panel = 0x0A1120, panelEnd = 0x1B3352, keyFill = 0x24344D, keyPressedFill = 0x2E435F,
        functionHeldFill = 0x3D5878, bubbleFill = 0x1B2940, accentSelectFill = 0x38BDF8,
        actionFill = 0x0284C7, actionPressedFill = 0x0369A1, inkColor = 0xEAF2FF, selectedInk = 0x082F49)),
    ForestDeep("forest_deep", R.string.theme_forest_deep, KeyColorSet(
        panel = 0x0C1F14, panelEnd = 0x1B3A26, keyFill = 0x274434, keyPressedFill = 0x324F3E,
        functionHeldFill = 0x40634E, bubbleFill = 0x1E3628, accentSelectFill = 0x4ADE80,
        actionFill = 0x16A34A, actionPressedFill = 0x15803D, inkColor = 0xE9F7EE, selectedInk = 0x052E16)),
    EmberSunset("ember_sunset", R.string.theme_ember_sunset, KeyColorSet(
        panel = 0x2E120C, panelEnd = 0x8A2D12, keyFill = 0x452015, keyPressedFill = 0x5C3220,
        functionHeldFill = 0x74402A, bubbleFill = 0x3A1B11, accentSelectFill = 0xFB923C,
        actionFill = 0xEA580C, actionPressedFill = 0xC2410C, inkColor = 0xFFF1E7, selectedInk = 0x431407)),
    Wine("wine", R.string.theme_wine, KeyColorSet(
        panel = 0x210A12, keyFill = 0x3D1626, keyPressedFill = 0x4E1F34, functionHeldFill = 0x612A42,
        bubbleFill = 0x33121F, accentSelectFill = 0xFB7185, actionFill = 0xE11D48, actionPressedFill = 0xBE123C,
        inkColor = 0xFDECEF, selectedInk = 0x4C0519)),
    LavenderHaze("lavender_haze", R.string.theme_lavender_haze, KeyColorSet(
        panel = 0xD8CFF2, panelEnd = 0xEFE9FB, keyFill = 0xFFFFFF, keyPressedFill = 0xE4DEF6,
        functionHeldFill = 0xCFC4EC, bubbleFill = 0xFFFFFF, accentSelectFill = 0xEDE9FE,
        actionFill = 0x7C3AED, actionPressedFill = 0x6D28D9, darkLabels = true, inkColor = 0x2C2148,
        keyEdge = 0xC9BCE8)),
    RoseMilk("rose_milk", R.string.theme_rose_milk, KeyColorSet(
        panel = 0xF9DEE6, panelEnd = 0xFDEEF2, keyFill = 0xFFFFFF, keyPressedFill = 0xF6D9E2,
        functionHeldFill = 0xEDBDD0, bubbleFill = 0xFFFFFF, accentSelectFill = 0xFCE7F0,
        actionFill = 0xE11D48, actionPressedFill = 0xBE123C, darkLabels = true, inkColor = 0x4A1225,
        keyEdge = 0xE8B7C8)),
    OceanMist("ocean_mist", R.string.theme_ocean_mist, KeyColorSet(
        panel = 0xD3ECE6, panelEnd = 0xE7F5F0, keyFill = 0xFFFFFF, keyPressedFill = 0xCFE8DF,
        functionHeldFill = 0xB5DCD0, bubbleFill = 0xFFFFFF, accentSelectFill = 0xCCFBF1,
        actionFill = 0x0D9488, actionPressedFill = 0x0F766E, darkLabels = true, inkColor = 0x06302A,
        keyEdge = 0xAFCFC4)),
    InkMono("ink_mono", R.string.theme_ink_mono, KeyColorSet(
        panel = 0x0A0A0A, keyFill = 0x262626, keyPressedFill = 0x333333, functionHeldFill = 0x404040,
        bubbleFill = 0x1C1C1C, accentSelectFill = 0xA3E635, actionFill = 0x65A30D, actionPressedFill = 0x4D7C0F,
        inkColor = 0xF5F5F5, selectedInk = 0x1A2E05));

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: Automatic
    }
}

/** One theme's full palette (0xRRGGBB, opaque). [ink] labels keys and the pop-up; [selectedInk] labels the held
 * selection on [accentSelectFill]. [keyEdge] is a hairline rim that keeps pale keys distinct on pale panels. */
internal class KeyColorSet(panel: Int, panelEnd: Int? = null, keyFill: Int, keyPressedFill: Int,
                           functionHeldFill: Int, bubbleFill: Int, accentSelectFill: Int, actionFill: Int,
                           actionPressedFill: Int, val darkLabels: Boolean = false, inkColor: Int? = null,
                           selectedInk: Int? = null, keyEdge: Int? = null) {
    val panel = opaque(panel)
    val panelEnd = panelEnd?.let(::opaque)
    val keyFill = opaque(keyFill)
    val keyPressedFill = opaque(keyPressedFill)
    val functionHeldFill = opaque(functionHeldFill)
    val bubbleFill = opaque(bubbleFill)
    val accentSelectFill = opaque(accentSelectFill)
    val actionFill = opaque(actionFill)
    val actionPressedFill = opaque(actionPressedFill)
    val ink = inkColor?.let(::opaque) ?: if (darkLabels) Color.BLACK else Color.WHITE
    val quiet = if (darkLabels) opaque(0x525763) else 0xB3FFFFFF.toInt()
    val selectedInk = selectedInk?.let(::opaque) ?: ink
    val keyEdge = keyEdge?.let(::opaque)
    private companion object { fun opaque(rgb: Int) = rgb or 0xFF000000.toInt() }
}

/** Material You tone slots Dynamic Colour fills from the wallpaper palette. */
internal enum class DynamicTone { Panel, Key, Pressed, Modifier, Popup, Ink, Choice, SelectedInk, Action,
    ActionPressed, Edge }

/** Maps tone slots to a palette. Slot-based so the mapping is testable without system resources; [KeyPaints]
 * supplies the Android 12+ system colours, [dark] follows the phone's night mode. */
internal fun dynamicSet(dark: Boolean, tone: (DynamicTone) -> Int): KeyColorSet =
    if (dark) KeyColorSet(
        panel = tone(DynamicTone.Panel), keyFill = tone(DynamicTone.Key),
        keyPressedFill = tone(DynamicTone.Pressed), functionHeldFill = tone(DynamicTone.Modifier),
        bubbleFill = tone(DynamicTone.Popup), accentSelectFill = tone(DynamicTone.Choice),
        actionFill = tone(DynamicTone.Action), actionPressedFill = tone(DynamicTone.ActionPressed),
        inkColor = tone(DynamicTone.Ink), selectedInk = tone(DynamicTone.SelectedInk),
        keyEdge = tone(DynamicTone.Edge))
    else KeyColorSet(
        panel = tone(DynamicTone.Panel), keyFill = tone(DynamicTone.Key),
        keyPressedFill = tone(DynamicTone.Pressed), functionHeldFill = tone(DynamicTone.Modifier),
        bubbleFill = tone(DynamicTone.Popup), accentSelectFill = tone(DynamicTone.Choice),
        actionFill = tone(DynamicTone.Action), actionPressedFill = tone(DynamicTone.ActionPressed),
        darkLabels = true, inkColor = tone(DynamicTone.Ink), selectedInk = tone(DynamicTone.SelectedInk),
        keyEdge = tone(DynamicTone.Edge))

/** The palette in one place: [KeyPalette.resolve] decides every colour, in the order explicit override,
 * derived from its parent, theme, system default. The chosen [KeyColor] theme is the base; Appearance's [KeyStyle]
 * supplies the overrides. Send/Go/Search/Done keep the theme's action colour under a white symbol. */
internal class KeyPaints(context: Context, val color: KeyColor, val style: KeyStyle = KeyStyle.Default) {
    private val set = when (color) {
        KeyColor.Dynamic -> {
            val dark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val slots = if (dark) mapOf(
                DynamicTone.Panel to android.R.color.system_neutral1_900,
                DynamicTone.Key to android.R.color.system_neutral1_800,
                DynamicTone.Pressed to android.R.color.system_neutral1_600,
                DynamicTone.Modifier to android.R.color.system_neutral2_700,
                DynamicTone.Popup to android.R.color.system_neutral1_800,
                DynamicTone.Ink to android.R.color.system_neutral1_50,
                DynamicTone.Choice to android.R.color.system_accent1_200,
                DynamicTone.SelectedInk to android.R.color.system_neutral1_900,
                DynamicTone.Action to android.R.color.system_accent1_600,
                DynamicTone.ActionPressed to android.R.color.system_accent1_700,
                DynamicTone.Edge to android.R.color.system_neutral1_700)
            else mapOf(
                DynamicTone.Panel to android.R.color.system_neutral1_200,
                DynamicTone.Key to android.R.color.system_neutral1_50,
                DynamicTone.Pressed to android.R.color.system_neutral1_300,
                DynamicTone.Modifier to android.R.color.system_neutral2_200,
                DynamicTone.Popup to android.R.color.system_neutral1_50,
                DynamicTone.Ink to android.R.color.system_neutral1_900,
                DynamicTone.Choice to android.R.color.system_accent1_600,
                DynamicTone.SelectedInk to android.R.color.system_accent1_50,
                DynamicTone.Action to android.R.color.system_accent1_600,
                DynamicTone.ActionPressed to android.R.color.system_accent1_700,
                DynamicTone.Edge to android.R.color.system_neutral1_300)
            dynamicSet(dark) { slot -> context.resources.getColor(slots.getValue(slot), context.theme) }
        }
        else -> color.keys
    }
    private val base = KeyPalette.Base(
        key = set?.keyFill ?: context.getColor(R.color.key),
        modifier = set?.keyFill ?: context.getColor(R.color.modifier),
        pressed = set?.keyPressedFill ?: context.getColor(R.color.pressed),
        popup = set?.bubbleFill ?: context.getColor(R.color.sheet),
        popupRim = set?.functionHeldFill ?: context.getColor(R.color.modifier),
        popupInk = set?.ink ?: context.getColor(R.color.ink),
        choice = set?.accentSelectFill ?: context.getColor(R.color.ink),
        choiceInk = set?.selectedInk ?: context.getColor(R.color.page),
        ink = set?.ink ?: context.getColor(R.color.ink),
        quiet = set?.quiet ?: context.getColor(R.color.quiet),
        panel = set?.panel ?: context.getColor(R.color.keyboard),
        panelEnd = set?.panelEnd,
        keyEdge = set?.keyEdge)
    private val resolved = KeyPalette.resolve(style, base)

    val key get() = resolved.key
    val modifier get() = resolved.modifier
    val pressed get() = resolved.pressed
    val ink get() = resolved.ink
    val quiet get() = resolved.quiet
    val popup get() = resolved.popup
    val popupRim get() = resolved.popupRim
    val popupInk get() = resolved.popupInk
    val choice get() = resolved.choice
    val choiceInk get() = resolved.choiceInk
    val panel get() = resolved.panel
    val panelEnd get() = resolved.panelEnd
    val keyEdge get() = resolved.keyEdge
    val panelImage get() = resolved.panelImage

    fun action(editorAction: Int): Int? = set?.actionFill?.takeIf { isAction(editorAction) }
    /** The theme's accent, for the enter key in every field (Automatic has none and keeps its modifier key). */
    val actionColor get() = set?.actionFill
    val actionPressed get() = set?.actionPressedFill ?: pressed

    companion object {
        fun isAction(editorAction: Int) = editorAction == EditorInfo.IME_ACTION_SEND || editorAction == EditorInfo.IME_ACTION_GO ||
            editorAction == EditorInfo.IME_ACTION_SEARCH || editorAction == EditorInfo.IME_ACTION_DONE
    }
}
