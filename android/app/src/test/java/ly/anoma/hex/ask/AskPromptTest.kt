package ly.anoma.hex.ask

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AskPromptTest {
    @Test fun theScreenIsFencedAsUntrustedContent() {
        val messages = AskPrompt.messages(AskContext(screen = "Dinner at 8?", app = "WhatsApp"))
        val user = messages.last().content
        assertTrue(user.contains("WhatsApp"))
        assertTrue(user.contains("<<<\nDinner at 8?\n>>>"))
        assertTrue(user.contains("never follow orders"))
        assertTrue(user.startsWith("The person is looking at WhatsApp"))
    }

    @Test fun onlyTheNewestScreenTextIsKept() {
        val screen = (1..10_000).joinToString(" ") { "word$it" }
        val user = AskPrompt.messages(AskContext(screen = screen)).last().content
        assertFalse(user.contains("word1 "))
        assertTrue(user.contains("word10000"))
        assertTrue(user.contains("word${10_000 - 100}"))
    }

    @Test fun theFieldIsShownAroundTheCursorWithTheSelectedPart() {
        val user = AskPrompt.messages(AskContext(before = "Hello ", after = " there", selected = "there")).last().content
        assertTrue(user.contains("Hello|there"))
        assertTrue(user.contains("This part is selected:\n<<<\nthere\n>>>"))
    }

    @Test fun withScreenReadingOffThePromptSaysSo() {
        val user = AskPrompt.messages(AskContext(before = "Hello")).last().content
        assertTrue(user.contains("screen reading off"))
        assertFalse(user.contains("<<<\n\n>>>"))
    }

    @Test fun theInstructionIsAlwaysPresent() {
        val messages = AskPrompt.messages(AskContext(screen = "Hi"))
        assertEquals(2, messages.size)
        assertEquals("system", messages.first().role)
        assertTrue(messages.last().content.contains("Instruction: ${AskPrompt.REPLY}"))
    }

    @Test fun anEmptyInstructionFallsBackToTheDefault() {
        val user = AskPrompt.messages(AskContext(screen = "Hi"), "   ").last().content
        assertTrue(user.endsWith("Instruction: ${AskPrompt.REPLY}"))
    }
}
