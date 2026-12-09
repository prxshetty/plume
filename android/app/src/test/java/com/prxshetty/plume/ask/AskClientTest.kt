package com.prxshetty.plume.ask

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    @Test fun aDelimitedReplyBecomesThreeOptions() {
        assertEquals(listOf("Yes", "No", "Maybe"), parseAskReply("Yes\n---\nNo\n---\nMaybe"))
    }

    @Test fun anUndelimitedReplyIsOneItem() {
        assertEquals(listOf("Because it was late."), parseAskReply("Because it was late."))
    }

    @Test fun aSeparatorWithBlankLinesSplits() {
        assertEquals(listOf("Yes", "No", "Maybe"), parseAskReply("Yes\n\n---\n\nNo\n\n---\n\nMaybe"))
    }

    @Test fun starsAndUnderscoresSplitToo() {
        assertEquals(listOf("Yes", "No"), parseAskReply("Yes\n***\nNo"))
        assertEquals(listOf("Yes", "No"), parseAskReply("Yes ___ No"))
    }

    @Test fun numberedOptionsLoseTheirLabels() {
        assertEquals(listOf("Yes", "No"), parseAskReply("1. Yes\n---\n2) No"))
        assertEquals(listOf("Yes", "No"), parseAskReply("Option 1: Yes\n---\nOption 2: No"))
    }

    @Test fun blankPartsAreDropped() {
        assertEquals(listOf("Yes"), parseAskReply("  Yes \n---\n   "))
    }

    @Test fun theEndpointsOwnErrorIsKeptShort() {
        assertEquals("Invalid model", serverError("""{"error":{"message":"Invalid model"}}"""))
        assertNull(serverError("""{"choices":[]}"""))
    }
}
