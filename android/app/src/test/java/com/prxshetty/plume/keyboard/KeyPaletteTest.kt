package com.prxshetty.plume.keyboard

import com.prxshetty.plume.panelBrush
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyPaletteTest {
    // Dark-mode Automatic: the selected background is the inverted (light) ink, its designed ink is near-black.
    private val darkAuto = KeyPalette.Base(
        key = 0xFF32363D.toInt(), modifier = 0xFF434952.toInt(), pressed = 0xFF585F69.toInt(),
        popup = 0xFF202329.toInt(), popupRim = 0xFF434952.toInt(), popupInk = 0xFFF5F6F7.toInt(),
        choice = 0xFFF5F6F7.toInt(), choiceInk = 0xFF111316.toInt(), ink = 0xFFF5F6F7.toInt(),
        quiet = 0xFFAEB3BC.toInt(), panel = 0xFF191C20.toInt(), panelEnd = null, keyEdge = null)

    // A light curated theme: pale panel, white keys, dark ink, pale selected tint.
    private val lightTheme = KeyPalette.Base(
        key = 0xFFFFFFFF.toInt(), modifier = 0xFFF6D9E2.toInt(), pressed = 0xFFF6D9E2.toInt(),
        popup = 0xFFFFFFFF.toInt(), popupRim = 0xFFF6D9E2.toInt(), popupInk = 0xFF4A1225.toInt(),
        choice = 0xFFFCE7F0.toInt(), choiceInk = 0xFF4A1225.toInt(), ink = 0xFF4A1225.toInt(),
        quiet = 0xFF525763.toInt(), panel = 0xFFF9DEE6.toInt(), panelEnd = 0xFFFDEEF2.toInt(),
        keyEdge = 0xFFE8B7C8.toInt())

    @Test fun `a solid panel brush needs two stops and must not crash`() {
        // Regression: the gallery passed a one-colour list to verticalGradient, which requires at least two.
        panelBrush(0xFF112233.toInt(), null)
        panelBrush(0xFF112233.toInt(), 0xFF445566.toInt())
    }

    @Test fun `automatic with no overrides keeps its designed ink pairs`() {
        val resolved = KeyPalette.resolve(KeyStyle(), darkAuto)
        assertEquals(darkAuto.choice, resolved.choice)
        assertEquals(darkAuto.choiceInk, resolved.choiceInk)
        assertEquals(darkAuto.popupInk, resolved.popupInk)
        assertEquals(darkAuto.ink, resolved.ink)
        assertEquals(darkAuto.quiet, resolved.quiet)
    }

    @Test fun `every curated theme keeps its labels readable on its own surfaces`() {
        KeyColor.entries.forEach { theme ->
            val set = theme.keys ?: return@forEach
            assertTrue("${theme.key} key", KeyStyle.contrast(set.keyFill, set.ink) >= 4.5)
            assertTrue("${theme.key} popup", KeyStyle.contrast(set.bubbleFill, set.ink) >= 4.5)
            assertTrue("${theme.key} choice", KeyStyle.contrast(set.accentSelectFill, set.selectedInk) >= 4.5)
        }
    }

    @Test fun `a key colour derives pressed and popup colours from itself`() {
        val fill = 0xFF294875.toInt()
        val resolved = KeyPalette.resolve(KeyStyle(key = fill), lightTheme)
        assertEquals(fill, resolved.key)
        assertEquals(fill, resolved.modifier)
        assertNotEquals(fill, resolved.pressed)
        assertNotEquals(lightTheme.popup, resolved.popup)
        assertEquals(KeyStyle.labelOn(resolved.popup).first, resolved.popupInk)
        assertEquals(KeyStyle.labelOn(resolved.choice).first, resolved.choiceInk)
    }

    @Test fun `changing only the panel does not recalculate popup ink`() {
        val resolved = KeyPalette.resolve(KeyStyle(panel = 0xFF191C20.toInt()), lightTheme)
        assertEquals(0xFF191C20.toInt(), resolved.panel)
        assertEquals(lightTheme.popupInk, resolved.popupInk)
        assertEquals(lightTheme.choiceInk, resolved.choiceInk)
        assertEquals(lightTheme.ink, resolved.ink)
    }

    @Test fun `an explicit popup colour stands on its own`() {
        val bubble = 0xFF6E3524.toInt()
        val resolved = KeyPalette.resolve(KeyStyle(key = 0xFFFFFFFF.toInt(), popup = bubble), lightTheme)
        assertEquals(bubble, resolved.popup)
        assertNotEquals(lightTheme.popupRim, resolved.popupRim)
        assertNotEquals(lightTheme.choice, resolved.choice)
        assertEquals(-1, resolved.choiceInk)
    }

    @Test fun `explicit text wins on every surface`() {
        val resolved = KeyPalette.resolve(KeyStyle(text = 0xFF123456.toInt(), key = 0xFFFFFFFF.toInt()), lightTheme)
        assertEquals(0xFF123456.toInt(), resolved.ink)
        assertEquals(0xFF123456.toInt(), resolved.popupInk)
        assertEquals(0xFF123456.toInt(), resolved.choiceInk)
    }

    @Test fun `shape none ignores the key colour and contrasts text with the panel`() {
        val resolved = KeyPalette.resolve(KeyStyle(shape = KeyShape.Flat, key = 0xFFFFFFFF.toInt(),
            panel = 0xFF191C20.toInt()), lightTheme)
        assertEquals(lightTheme.key, resolved.key)
        assertEquals(0xFF191C20.toInt(), resolved.panel)
        assertEquals(-1, resolved.ink)
        assertEquals(null, resolved.keyEdge)
    }

    @Test fun `a theme gradient applies unless turned off`() {
        assertEquals(0xFFFDEEF2.toInt(), KeyPalette.resolve(KeyStyle(), lightTheme).panelEnd)
        assertEquals(null, KeyPalette.resolve(KeyStyle(noGradient = true), lightTheme).panelEnd)
        assertEquals(0xFF111111.toInt(),
            KeyPalette.resolve(KeyStyle(panelEnd = 0xFF111111.toInt()), lightTheme).panelEnd)
    }

    @Test fun `a photo background floors face opacity so labels stay readable`() {
        val translucent = KeyStyle(key = 0x80294875.toInt(), panelImage = true)
        val resolved = KeyPalette.resolve(translucent, lightTheme)
        assertTrue((resolved.key ushr 24) and 0xFF >= 204)
        assertTrue((resolved.popup ushr 24) and 0xFF >= 204)
    }

    @Test fun `photo scrim grows with photo brightness and stays in range`() {
        assertEquals(0.60f, PanelPhoto.scrim(0f), 0.001f)
        assertEquals(0.35f, PanelPhoto.scrim(1f), 0.001f)
        assertTrue(PanelPhoto.scrim(0.5f) in 0.35f..0.60f)
        assertTrue(PanelPhoto.scrim(0.25f) > PanelPhoto.scrim(0.75f))
    }

    @Test fun `dynamic tones map to a readable palette in both modes`() {
        fun grey(dark: Boolean, slot: DynamicTone): Int {
            fun rgb(v: Int) = 0xFF000000.toInt() or (v shl 16) or (v shl 8) or v
            return if (dark) when (slot) {
                DynamicTone.Panel -> rgb(0x11)
                DynamicTone.Key -> rgb(0x33)
                DynamicTone.Pressed -> rgb(0x44)
                DynamicTone.Modifier -> rgb(0x55)
                DynamicTone.Popup -> rgb(0x22)
                DynamicTone.Ink -> rgb(0xFF)
                DynamicTone.Choice -> rgb(0xDD)
                DynamicTone.SelectedInk -> rgb(0x11)
                DynamicTone.Action, DynamicTone.ActionPressed -> rgb(0x66)
                DynamicTone.Edge -> rgb(0x55)
            } else when (slot) {
                DynamicTone.Panel -> rgb(0xDD)
                DynamicTone.Key -> rgb(0xFF)
                DynamicTone.Pressed -> rgb(0xBB)
                DynamicTone.Modifier -> rgb(0xAA)
                DynamicTone.Popup -> rgb(0xFF)
                DynamicTone.Ink -> rgb(0x11)
                DynamicTone.Choice -> rgb(0x55)
                DynamicTone.SelectedInk -> rgb(0xFF)
                DynamicTone.Action, DynamicTone.ActionPressed -> rgb(0x33)
                DynamicTone.Edge -> rgb(0x99)
            }
        }
        val light = dynamicSet(false) { grey(false, it) }
        assertEquals(grey(false, DynamicTone.Key), light.keyFill)
        assertEquals(grey(false, DynamicTone.Panel), light.panel)
        assertTrue(KeyStyle.contrast(light.keyFill, light.ink) >= 4.5)
        assertTrue(KeyStyle.contrast(light.accentSelectFill, light.selectedInk) >= 4.5)
        val dark = dynamicSet(true) { grey(true, it) }
        assertEquals(grey(true, DynamicTone.Key), dark.keyFill)
        assertTrue(KeyStyle.contrast(dark.keyFill, dark.ink) >= 4.5)
        assertTrue(KeyStyle.contrast(dark.accentSelectFill, dark.selectedInk) >= 4.5)
    }
}
