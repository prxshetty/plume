package ly.anoma.hex.ask

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AskInputTest {
    @Test fun aSelectionIsTheTextAndTheRestIsTheInstruction() {
        val input = splitAskInput(before = "make it friendly\n", selected = "Hey", after = "")
        assertEquals("Hey", input.text)
        assertEquals("make it friendly", input.instruction)
        assertEquals("Hey", input.original)
        assertTrue(input.wasSelection)
    }

    @Test fun theLastBlankLineSeparatesTextFromInstruction() {
        val input = splitAskInput("First para.\n\nSecond para.\n\nmake it shorter", null, "")
        assertEquals("First para.\n\nSecond para.", input.text)
        assertEquals("make it shorter", input.instruction)
        assertEquals("First para.\n\nSecond para.\n\nmake it shorter", input.original)
        assertFalse(input.wasSelection)
    }

    @Test fun withNoBlankLineTheWholeFieldIsTheInstruction() {
        val input = splitAskInput("write a reply", null, "")
        assertEquals("", input.text)
        assertEquals("write a reply", input.instruction)
        assertEquals("write a reply", input.original)
    }

    @Test fun anEmptyFieldIsEmpty() {
        assertEquals(AskInput("", "", "", false), splitAskInput("", null, ""))
    }
}
