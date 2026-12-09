package com.prxshetty.plume.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyStyleTest {
    @Test fun `an absent or unknown descriptor keeps today's keyboard`() {
        assertEquals(KeyStyle.Default, KeyStyle.decode(null))
        assertEquals(KeyStyle.Default, KeyStyle.decode(""))
        assertEquals(KeyStyle.Default, KeyStyle.decode("""{"v":99,"shape":"Flat"}"""))
        assertEquals(KeyStyle.Default, KeyStyle.decode("not json"))
    }

    @Test fun `a descriptor survives one versioned value`() {
        val style = KeyStyle(shape = KeyShape.Pill, radiusDp = 12f,
            key = 0xFFFFFFFF.toInt(), text = 0xFF191C20.toInt(), panel = 0xFF3A4A5A.toInt(),
            panelEnd = 0xFF2E6B4F.toInt(), popup = 0xFF8A3A3A.toInt(), autoText = false)
        assertEquals(style, KeyStyle.decode(style.encode()))
    }

    @Test fun `an old border value is dropped without losing the other choices`() {
        val old = """{"v":1,"shape":"Pill","radius":12.0,"border":true,"borderDp":2.0,"borderColor":"ff123456","keyFill":"ffffffff","autoContrast":true}"""
        assertEquals(KeyStyle(shape = KeyShape.Pill, radiusDp = 12f, key = 0xFFFFFFFF.toInt()),
            KeyStyle.decode(old))
    }

    @Test fun `a v2 fill and auto contrast become key and auto text`() {
        val old = """{"v":2,"shape":"Rounded","radius":7.0,"keyFill":"ff111111","panelEnd":"ff222222","autoContrast":false}"""
        assertEquals(KeyStyle(key = 0xFF111111.toInt(), panelEnd = 0xFF222222.toInt(), autoText = false),
            KeyStyle.decode(old))
    }

    @Test fun `a pill radius is half the shorter side and flat draws nothing`() {
        assertEquals(30f, KeyStyle(shape = KeyShape.Pill).radius(80, 60, 1f))
        assertEquals(0f, KeyStyle(shape = KeyShape.Flat).radius(80, 60, 1f))
        assertEquals(7f, KeyStyle().radius(80, 60, 1f))
    }

    @Test fun `labels choose the readable colour and call out low contrast`() {
        val (darkFill, darkRatio) = KeyStyle.labelOn(0xFF111111.toInt())
        assertEquals(-1, darkFill)
        assertTrue(darkRatio > 4.5)
        val (lightFill, lightRatio) = KeyStyle.labelOn(0xFFFFFFFF.toInt())
        assertEquals(0xFF000000.toInt(), lightFill)
        assertTrue(lightRatio > 4.5)
        // With a fixed white label (auto contrast off), a mid grey is the low-contrast case.
        assertTrue(KeyStyle.contrast(0xFF777777.toInt(), -1) < 4.5)
    }
}
