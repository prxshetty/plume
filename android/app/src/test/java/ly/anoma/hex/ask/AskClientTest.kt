package ly.anoma.hex.ask

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AskClientTest {
    @Test fun readsEveryCandidateInOrder() {
        val body = """{"choices":[{"message":{"content":"Yes, 8 works"}},{"message":{"content":"See you at 8"}}]}"""
        assertEquals(listOf("Yes, 8 works", "See you at 8"), replyTexts(body))
    }

    @Test fun joinsContentSentAsParts() {
        val body = """{"choices":[{"message":{"content":[{"type":"text","text":"See you "},{"type":"text","text":"at 8."}]}}]}"""
        assertEquals(listOf("See you at 8."), replyTexts(body))
    }

    @Test fun anErrorOrEmptyAnswerIsNotAReply() {
        assertEquals(emptyList<String>(), replyTexts("""{"error":{"message":"Invalid model"}}"""))
        assertEquals(emptyList<String>(), replyTexts("""{"choices":[{"message":{"content":""}}]}"""))
        assertEquals(emptyList<String>(), replyTexts("not json"))
    }

    @Test fun aFollowUpCarriesTheEarlierRepliesAndAsksForADifferentOne() {
        val first = AskPrompt.messages("ask if 8 works", AskContext())
        val second = askFollowUp(first, listOf("Yes, 8 works"))
        assertEquals(4, second.size)
        assertEquals("assistant", second[2].role)
        assertEquals("Yes, 8 works", second[2].content)
        assertTrue((second.last().content as String).contains("different alternative"))
    }

    @Test fun theEndpointsOwnErrorIsKeptShort() {
        assertEquals("Invalid model", serverError("""{"error":{"message":"Invalid model"}}"""))
        assertNull(serverError("""{"choices":[]}"""))
    }
}
