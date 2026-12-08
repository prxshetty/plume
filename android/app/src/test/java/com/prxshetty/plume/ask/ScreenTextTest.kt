package com.prxshetty.plume.ask

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenTextTest {
    private fun node(vararg children: ScreenNode, text: String? = null, description: String? = null,
                     password: Boolean = false, visible: Boolean = true) =
        ScreenNode(text = text, description = description, password = password, visible = visible, children = children.toList())

    @Test fun keepsTheConversationInOrderWithoutRepeats() {
        val tree = node(
            node(text = "Ana", description = "Ana"), // the same words twice, as containers often give them
            node(text = "Dinner at 8?"),
            node(text = "Sounds good"),
        )
        assertEquals("Ana\nDinner at 8?\nSounds good", ScreenText.flatten(tree))
    }

    @Test fun neverReadsPasswordFieldsOrHiddenParts() {
        val tree = node(
            node(text = "Visible"),
            node(text = "hunter2", password = true),
            node(text = "Off screen", visible = false),
        )
        assertEquals("Visible", ScreenText.flatten(tree))
    }

    @Test fun prefersTextOverADescription() {
        val tree = node(node(text = "Dinner at 8?", description = "Message"))
        assertEquals("Dinner at 8?", ScreenText.flatten(tree))
    }

    @Test fun keepsAllTheVisibleText() {
        val long = (1..200).joinToString("\n") { "line $it" }
        val text = ScreenText.flatten(node(text = long))
        assertTrue(text.startsWith("line 1"))
        assertTrue(text.endsWith("line 200"))
    }

    @Test fun aBlankScreenFlattensToNothing() {
        assertEquals("", ScreenText.flatten(node(node(text = "   "))))
    }
}
