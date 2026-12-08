package com.prxshetty.plume.speech

import org.junit.Assert.assertEquals
import org.junit.Test

/** The final text a streaming model hands back after ✓. */
class StreamingTextTest {
    @Test fun aCommittedPrefixAndItsTentativeSuffixAreBothKept() {
        assertEquals("hello world", streamingFinalText("hello \u001fworld".toByteArray()))
    }

    @Test fun aSnapshotWithoutASeamIsAllCommitted() {
        assertEquals("hello world", streamingFinalText("hello world".toByteArray()))
    }

    @Test fun aFailedFinalizeHasNoText() {
        assertEquals("", streamingFinalText(null))
    }

    @Test fun theTextIsTrimmed() {
        assertEquals("hello world", streamingFinalText("  hello\u001f world  ".toByteArray()))
    }

    @Test fun aCutKeepsOnlyTheWordsSaidAfterIt() {
        assertEquals("and more", transcriptAfterPrefix("hello world and more", "hello world"))
    }

    @Test fun noCutKeepsTheWholeTranscript() {
        assertEquals("hello world", transcriptAfterPrefix("hello world", ""))
    }

    @Test fun aRevisedTentativeTailIsNotDuplicated() {
        // The model first offered "hello wor", then finalized "hello world": only the new tail goes in.
        assertEquals("ld", transcriptAfterPrefix("hello world", "hello wor"))
    }
}
