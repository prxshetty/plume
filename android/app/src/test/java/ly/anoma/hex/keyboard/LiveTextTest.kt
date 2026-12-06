package ly.anoma.hex.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A field the test edits as a person would, with the cursor anywhere in it. */
private class LiveField(var text: String = "", var cursor: Int = text.length) : KeyboardTextTarget {
    override val connected = true
    override fun before(length: Int) = text.substring(maxOf(0, cursor - length), cursor)
    override fun after(length: Int) = text.substring(cursor, minOf(text.length, cursor + length))
    override fun selected() = ""
    override fun capsMode(mask: Int) = 0
    override fun commit(text: String) = insert(text)
    override fun deleteBefore(length: Int) = delete(minOf(length, cursor))
    override fun deleteCodePointsBefore(count: Int) = delete(minOf(count, cursor))
    override fun beginBatch() {}
    override fun endBatch() {}
    override fun setSelection(start: Int, end: Int): Boolean {
        cursor = start.coerceIn(0, text.length)
        return true
    }
    override fun performEditorAction(id: Int) = true
    override fun defaultEditorAction() = true
    override fun sendKey(code: Int) {}

    fun insert(value: String): Boolean {
        text = text.substring(0, cursor) + value + text.substring(cursor)
        cursor += value.length
        return true
    }

    fun delete(count: Int): Boolean {
        if (count > cursor) return false
        text = text.substring(0, cursor - count) + text.substring(cursor)
        cursor -= count
        return true
    }
}

/** One provisional span for streaming text: replace it on each snapshot, never append to it. */
class LiveTextTest {
    @Test fun theFirstSnapshotIsInsertedWhereTheCursorIs() {
        val field = LiveField("Hi ")
        assertEquals("hello".length, LiveText.replace(field, "", 0, "hello"))
        assertEquals("Hi hello", field.text)
    }

    @Test fun aNewSnapshotReplacesTheOldOneRatherThanAppending() {
        val field = LiveField("Hi ")
        val first = LiveText.replace(field, "", 0, "hel")!!
        val second = LiveText.replace(field, "hel", first, "hello world")!!
        assertEquals("Hi hello world", field.text)
        assertEquals("hello world".length, second)
    }

    @Test fun aUserTypingInTheSpanFreezesLiveUpdates() {
        val field = LiveField("Hi ")
        val first = LiveText.replace(field, "", 0, "hello")!!
        field.insert("!")
        assertNull(LiveText.replace(field, "hello", first, "hello there"))
        assertEquals("Hi hello!", field.text)
    }

    @Test fun aCursorMovedIntoTheSpanFreezesLiveUpdates() {
        val field = LiveField("Hi ")
        val first = LiveText.replace(field, "", 0, "hello")!!
        field.cursor = 4 // inside the provisional "hello"
        assertNull(LiveText.replace(field, "hello", first, "hello there"))
        assertEquals("Hi hello", field.text)
    }

    @Test fun theFinalTranscriptTakesTheProvisionalSpanOut() {
        val field = LiveField("Hi ")
        val length = LiveText.replace(field, "", 0, "hello")!!
        assertTrue(LiveText.remove(field, "hello", length))
        assertEquals("Hi ", field.text)
    }

    @Test fun aSpanThePersonEditedIsNotRemovedBeforeTheFinalTranscript() {
        val field = LiveField("Hi ")
        val length = LiveText.replace(field, "", 0, "hello")!!
        field.delete(2)
        assertFalse(LiveText.remove(field, "hello", length))
        assertEquals("Hi hel", field.text)
    }
}
