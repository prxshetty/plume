package com.prxshetty.plume.ask

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AskInputTest {
    @Test fun aSelectionIsTheTextAndTheRestIsTheInstruction() {
        val input = splitAskInput(before = "make it friendly\n", selected = "Hey", after = "")
        assertEquals("Hey", input.text)
        assertEquals("make it friendly", input.instruction)
        assertEquals("Hey", input.original)
        assertEquals("make it friendly\n", input.before)
        assertEquals("", input.after)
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

    @Test fun theInstructionBeforeTheSelectionIsRemoved() {
        val span = instructionRemoval(splitAskInput("make it friendly\n", "Hey", ""))!!
        assertEquals("make it friendly\n".length, span.before)
        assertEquals(0, span.after)
        // Undo puts the instruction and the old text back.
        assertEquals("make it friendly\nHey", span.undo)
    }

    @Test fun theInstructionAfterTheSelectionIsRemoved() {
        val span = instructionRemoval(splitAskInput("", "Hey", "\nmake it friendly"))!!
        assertEquals(0, span.before)
        assertEquals("\nmake it friendly".length, span.after)
        assertEquals("Hey\nmake it friendly", span.undo)
    }

    @Test fun textOnBothSidesLeavesTheInstructionAlone() {
        assertNull(instructionRemoval(splitAskInput("more ", "Hey", " please")))
    }

    @Test fun withNoSelectionNothingIsRemoved() {
        assertNull(instructionRemoval(splitAskInput("write a reply", null, "")))
    }
}
