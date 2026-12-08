package com.prxshetty.plume.speech

import org.junit.Assert.assertEquals
import org.junit.Test

/** Where the cursor lands when streaming text is post-processed. */
class StreamCursorTest {
    @Test fun keepLeavesTheCursorWhereTheUserPutIt() {
        assertEquals(12, cursorAfter(StreamCursor.Keep, 12, 30))
    }

    @Test fun endMovesTheCursorAfterTheInsertedText() {
        assertEquals(30, cursorAfter(StreamCursor.EndOfDictation, 12, 30))
    }
}
