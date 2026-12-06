package ly.anoma.hex.speech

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
        assertEquals("hello world", streamingFinalText("  hello  \u001f world  ".toByteArray()))
    }
}
