package com.prxshetty.plume.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A field that tracks Android's composing region as the real InputConnection does. */
private class LiveField(var text: String = "", var cursor: Int = text.length) : KeyboardTextTarget {
    private var composing: IntRange? = null

    override val connected = true
    override fun before(length: Int) = text.substring(maxOf(0, cursor - length), cursor)
    override fun after(length: Int) = text.substring(cursor, minOf(text.length, cursor + length))
    override fun selected() = ""
    override fun capsMode(mask: Int) = 0
    override fun commit(value: String): Boolean {
        composing?.let {
            text = text.substring(0, it.first) + value + text.substring(it.last + 1)
            cursor = it.first + value.length
        } ?: insert(value)
        composing = null
        return true
    }
    override fun setComposingText(value: String): Boolean {
        val start = composing?.first ?: cursor
        val end = composing?.last?.plus(1) ?: cursor
        text = text.substring(0, start) + value + text.substring(end)
        cursor = start + value.length
        composing = start until cursor
        return true
    }
    override fun finishComposingText(): Boolean { composing = null; return true }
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

/** A rolling snapshot is one composition: replaced in place, never appended, detached when edited. */
class LiveTextTest {
    @Test fun theFirstSnapshotIsComposedAtTheCursor() {
        val field = LiveField("Hi ")
        assertTrue(LiveText.replace(field, "", "hello"))
        assertEquals("Hi hello", field.text)
    }

    @Test fun aNewSnapshotReplacesTheOldCompositionRatherThanAppending() {
        val field = LiveField("Hi ")
        assertTrue(LiveText.replace(field, "", "hel"))
        assertTrue(LiveText.replace(field, "hel", "hello world"))
        assertEquals("Hi hello world", field.text)
    }

    @Test fun enterFinishesTheOldCompositionAndTheNextSnapshotShowsOnlyNewWords() {
        val field = LiveField("Hi ")
        assertTrue(LiveText.replace(field, "", "hello"))
        LiveText.remove(field) // finished before Enter's commitText replaces the composing text
        field.commit("\n")
        assertTrue(LiveText.matches(field, "hello"))
        val next = LiveText.afterCut("hello world", "hello")
        assertEquals("world", next)
        assertTrue(LiveText.replace(field, "", next))
        assertEquals("Hi hello\nworld", field.text)
    }

    @Test fun aCutLeavesOnlyTheWordsSaidAfterIt() {
        assertEquals("and more", LiveText.afterCut("hello world and more", "hello world"))
        assertEquals("hello world", LiveText.afterCut("hello world", ""))
    }

    @Test fun aCursorMovedAwayKeepsTheOldSnapshotIntact() {
        val field = LiveField("Hi ")
        assertTrue(LiveText.replace(field, "", "hello"))
        field.setSelection(0, 0)
        assertTrue(LiveText.matches(field, "hello"))
    }

    @Test fun anEditInsideTheSnapshotDetachesInsteadOfDuplicating() {
        val field = LiveField("Hi ")
        assertTrue(LiveText.replace(field, "", "hello"))
        field.text = "Hi heXllo " // the person edited inside the composition
        assertFalse(LiveText.matches(field, "hello"))
        assertFalse(LiveText.replace(field, "hello", "hello there"))
        assertEquals("Hi heXllo ", field.text)
    }

    @Test fun finishingTheCompositionLeavesTheTextForTheFinalTranscript() {
        val field = LiveField("Hi ")
        assertTrue(LiveText.replace(field, "", "hello"))
        assertTrue(LiveText.remove(field))
        assertEquals("Hi hello", field.text)
    }

    @Test fun clearingTheCompositionLetsTheFinalTranscriptReplaceItInsteadOfAppending() {
        val field = LiveField("Hi ")
        assertTrue(LiveText.replace(field, "", "hello"))
        LiveText.clear(field)
        assertEquals("Hi ", field.text)
        field.insert("hello world") // what engine.insertDictation does at the cursor
        assertEquals("Hi hello world", field.text)
    }

    @Test fun aFieldClearedAfterEnterGetsTheNewSegmentNotTheOldOne() {
        val field = LiveField("Hi ")
        assertTrue(LiveText.replace(field, "", "hello"))
        LiveText.clear(field) // the segment before Enter was formatted, then the app sent and cleared
        field.text = ""
        field.setSelection(0, 0)
        assertFalse(LiveText.matches(field, "hello")) // final insert must not try to replace a vanished span
        field.insert("world") // words said after the send
        assertEquals("world", field.text)
    }
}
