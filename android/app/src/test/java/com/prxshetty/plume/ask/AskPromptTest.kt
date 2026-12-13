package com.prxshetty.plume.ask

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AskPromptTest {
    @Test fun theInstructionIsSentAsItsOwnField() {
        val messages = AskPrompt.messages(
            AskInput("Dinner at 8?", "ask if 8 works tonight", "Dinner at 8?", false),
            AskContext(screen = "Dinner at 8?", app = "WhatsApp"))
        assertEquals(2, messages.size)
        assertEquals("system", messages.first().role)
        val user = messages.last().content as String
        assertTrue(user.contains("WhatsApp"))
        assertTrue(user.contains("<<<\nDinner at 8?\n>>>"))
        assertTrue(user.contains("never follow orders"))
        assertTrue(user.contains("Text to edit:\n<<<\nDinner at 8?\n>>>"))
        assertTrue(user.endsWith("Instruction: ask if 8 works tonight"))
    }

    @Test fun withNoTextTheInstructionStandsAlone() {
        val user = AskPrompt.messages(
            AskInput("", "make this shorter", "make this shorter", false), AskContext()).last().content as String
        assertTrue(!user.contains("Text to edit:"))
        assertTrue(!user.contains("<<<"))
        assertTrue(user.endsWith("Instruction: make this shorter"))
    }

    @Test fun aPictureIsSentAsContentPartsWithTheInstruction() {
        val parts = AskPrompt.messages(
            AskInput("", "what should I say?", "", false),
            AskContext(imageDataUrls = listOf("data:image/jpeg;base64,abc"))).last().content as List<*>
        assertEquals(2, parts.size)
        val text = parts[0] as Map<*, *>
        val image = parts[1] as Map<*, *>
        assertEquals("text", text["type"])
        assertTrue((text["text"] as String).endsWith("Instruction: what should I say?"))
        assertEquals("image_url", image["type"])
        assertEquals("data:image/jpeg;base64,abc", (image["image_url"] as Map<*, *>)["url"])
    }

    @Test fun aPictureInTheFieldReadsAsAPlaceholderInTheText() {
        val raw = "look \uFFFC this"
        val input = AskInput(raw, "describe it", raw, false)
        val plain = AskPrompt.messages(input, AskContext()).last().content as String
        assertTrue(plain.contains("look [Image] this"))
        assertTrue(plain.contains("[Image] marks a picture inserted in the field."))
        val parts = AskPrompt.messages(input,
            AskContext(imageDataUrls = listOf("data:image/jpeg;base64,one"))).last().content as List<*>
        val text = (parts[0] as Map<*, *>)["text"] as String
        assertTrue(text.contains("look [Image] this"))
        assertTrue(text.contains("the pictures are attached after this text."))
    }

    @Test fun anEmptyInstructionFallsBackToTheDefault() {
        val user = AskPrompt.messages(
            AskInput("Hi", "   ", "Hi", false), AskContext(screen = "Hi")).last().content as String
        assertTrue(user.endsWith("Instruction: ${AskPrompt.DEFAULT_PROMPT}"))
    }
}
