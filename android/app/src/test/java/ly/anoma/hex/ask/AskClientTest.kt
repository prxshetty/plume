package ly.anoma.hex.ask

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AskClientTest {
    @Test fun readsAnOpenAiCompatibleReply() {
        val body = """{"choices":[{"message":{"role":"assistant","content":"Sounds good, see you at 8."}}]}"""
        assertEquals("Sounds good, see you at 8.", replyText(body))
    }

    @Test fun joinsContentSentAsParts() {
        val body = """{"choices":[{"message":{"content":[{"type":"text","text":"See you "},{"type":"text","text":"at 8."}]}}]}"""
        assertEquals("See you at 8.", replyText(body))
    }

    @Test fun anErrorOrEmptyAnswerIsNotAReply() {
        assertNull(replyText("""{"error":{"message":"Invalid model"}}"""))
        assertNull(replyText("""{"choices":[{"message":{"content":""}}]}"""))
        assertNull(replyText("not json"))
    }

    @Test fun theEndpointsOwnErrorIsKeptShort() {
        assertEquals("Invalid model", serverError("""{"error":{"message":"Invalid model"}}"""))
        assertNull(serverError("""{"choices":[]}"""))
    }
}
