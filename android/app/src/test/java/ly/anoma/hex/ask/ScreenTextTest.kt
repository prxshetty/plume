package ly.anoma.hex.ask

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test fun keepsTheNewestTextWhenTheScreenIsTooLong() {
        val long = (1..200).joinToString("\n") { "line $it" }
        val trimmed = ScreenText.flatten(node(text = long), maxChars = 80)
        assertFalse(trimmed.contains("line 1\n"))
        assertEquals("line 200", trimmed.lines().last())
        assertEquals(true, trimmed.length <= 80)
        // A cut lands on a line, never inside one.
        assertEquals(true, trimmed.lines().first().startsWith("line "))
    }

    @Test fun aBlankScreenFlattensToNothing() {
        assertEquals("", ScreenText.flatten(node(node(text = "   "))))
    }
}
