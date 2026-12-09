package com.prxshetty.plume.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class KeyPaletteTest {
    private val base = KeyPalette.Base(
        key = 0xFFFFFFFF.toInt(), modifier = 0xFFCED3DA.toInt(), pressed = 0xFFB7BDC6.toInt(),
        popup = 0xFFF0F2F5.toInt(), popupRim = 0xFFCED3DA.toInt(), choice = 0xFF191C20.toInt(),
        ink = 0xFF191C20.toInt(), panel = 0xFFE5E8EC.toInt())

    @Test fun `with no overrides the theme palette is used as it is`() {
        val resolved = KeyPalette.resolve(KeyStyle(), base)
        assertEquals(base.key, resolved.key)
        assertEquals(base.pressed, resolved.pressed)
        assertEquals(base.popup, resolved.popup)
        assertEquals(base.choice, resolved.choice)
        assertEquals(base.panel, resolved.panel)
        assertEquals(null, resolved.panelEnd)
    }

    @Test fun `a key colour derives pressed and popup colours from itself`() {
        val fill = 0xFF294875.toInt()
        val resolved = KeyPalette.resolve(KeyStyle(key = fill), base)
        assertEquals(fill, resolved.key)
        assertEquals(fill, resolved.modifier)
        assertNotEquals(fill, resolved.pressed)
        assertNotEquals(base.popup, resolved.popup)
        assertNotEquals(base.popupRim, resolved.popupRim)
        assertEquals(-1, resolved.ink)
    }

    @Test fun `an explicit popup colour stands on its own`() {
        val bubble = 0xFF6E3524.toInt()
        val resolved = KeyPalette.resolve(KeyStyle(key = 0xFFFFFFFF.toInt(), popup = bubble), base)
        assertEquals(bubble, resolved.popup)
        assertNotEquals(base.popupRim, resolved.popupRim)
        assertNotEquals(base.choice, resolved.choice)
    }

    @Test fun `explicit text and panel win over theme and auto`() {
        val resolved = KeyPalette.resolve(KeyStyle(text = 0xFF123456.toInt(), panel = 0xFF8A3A3A.toInt()), base)
        assertEquals(0xFF123456.toInt(), resolved.ink)
        assertEquals(0xFF123456.toInt(), resolved.choiceInk)
        assertEquals(0xFF8A3A3A.toInt(), resolved.panel)
    }

    @Test fun `auto text follows the lighter of the key and panel`() {
        val darkKey = KeyPalette.resolve(KeyStyle(key = 0xFF191C20.toInt()), base)
        assertEquals(-1, darkKey.ink)
        val lightKey = KeyPalette.resolve(KeyStyle(key = 0xFFFFFFFF.toInt()), base)
        assertEquals(0xFF000000.toInt(), lightKey.ink)
    }

    @Test fun `shape none ignores the key colour and contrasts text with the panel`() {
        val darkPanel = 0xFF191C20.toInt()
        val resolved = KeyPalette.resolve(KeyStyle(shape = KeyShape.Flat, key = 0xFFFFFFFF.toInt(),
            panel = darkPanel), base)
        assertEquals(base.key, resolved.key)
        assertEquals(darkPanel, resolved.panel)
        assertEquals(-1, resolved.ink)
    }
}
