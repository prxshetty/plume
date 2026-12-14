package com.prxshetty.plume.keyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Labs › Keyboard › Offer what I just copied (JustCopied.kt, #3188): which kept copy the strip offers, once, and that
 * with the lab off or the strip taken nothing is read. */
class JustCopiedTest {
    private val now = 10 * JustCopied.FRESH_MS
    private val second = 1000L
    private fun copied(text: String, ago: Long, pinned: Boolean = false) = CopiedText(text, now - ago, pinned)

    @Test fun theNewestCopyFromTheLastTwoMinutesIsOffered() {
        val items = listOf(copied("older", 60 * second), copied("newest", 30 * second))
        assertEquals("newest", (JustCopied.fresh(items, now, offered = 0) as? CopiedText)?.text)
    }

    @Test fun aCopyTwoMinutesOldIsNotOffered() {
        assertNull(JustCopied.fresh(listOf(copied("old", JustCopied.FRESH_MS)), now, offered = 0))
        assertEquals("new", (JustCopied.fresh(listOf(copied("new", JustCopied.FRESH_MS - 1)), now, offered = 0) as? CopiedText)?.text)
    }

    @Test fun onlyTheNewestCopyCountsEvenWhenAnOlderOneIsPinned() {
        // The kept list puts pinned texts first; the newest copy is what was just copied.
        val items = listOf(copied("pinned", 10 * second, pinned = true), copied("just now", 5 * second))
        assertEquals("just now", (JustCopied.fresh(items, now, offered = 0) as? CopiedText)?.text)
        // An older copy never stands in for one already offered.
        assertNull(JustCopied.fresh(items, now, offered = now - 5 * second))
    }

    @Test fun aCopyTappedOrDismissedIsNeverOfferedAgainButTheNextCopyIs() {
        val first = copied("link", 30 * second)
        assertNull(JustCopied.fresh(listOf(first), now, offered = first.copiedAt))
        val next = copied("code", 10 * second)
        assertEquals("code", (JustCopied.fresh(listOf(next, first), now, offered = first.copiedAt) as? CopiedText)?.text)
    }

    @Test fun nothingIsOfferedWhenNothingIsKept() {
        // Hex's own copies (dictations) never join the kept texts, so with only those copied there is nothing.
        assertNull(JustCopied.fresh(emptyList(), now, offered = 0))
    }

    @Test fun aCopyDatedAfterNowByAClockSetBackIsNotOffered() {
        assertNull(JustCopied.fresh(listOf(CopiedText("later", now + second)), now, offered = 0))
    }

    @Test fun aFreshImageIsOfferedLikeAText() {
        val image = CopiedImage("file", "thumb", "image/png", now - second)
        val items = listOf(copied("older", 60 * second), image)
        assertEquals(image, JustCopied.fresh(items, now, offered = 0))
        // Offered once, as a text is.
        assertNull(JustCopied.fresh(items, now, offered = image.copiedAt))
    }

    @Test fun theChipShowsTheFirstLine() {
        assertEquals("https://example.com/a", JustCopied.label("\n  https://example.com/a  \nsecond line"))
    }

    @Test fun theChipShowsOnlyTheFirstThreeWordsOfALongText() {
        assertEquals("one two three\u2026", JustCopied.shortLabel("one two three four five"))
        assertEquals("one two three", JustCopied.shortLabel("one two three"))
        assertEquals("hello", JustCopied.shortLabel("  hello  "))
    }

    @Test fun aLongSingleTokenIsCutByCharacters() {
        assertEquals("x".repeat(28) + "\u2026", JustCopied.shortLabel("x".repeat(40)))
    }

    @Test fun theShortLabelStillStartsAtTheFirstLine() {
        assertEquals("first line here\u2026", JustCopied.shortLabel("\n first line here now\nsecond"))
    }

    private val item = CopiedText("text", now)
    private fun offer(enabled: Boolean = true, history: Boolean = true, tools: Boolean = true, busy: Boolean = false,
                      secure: Boolean = false) =
        JustCopied.offer(enabled, history, tools, busy, secure = { secure }, fresh = { item })

    @Test fun theChipTakesTheToolsPlaceOnlyWhileTheToolsWouldShow() {
        assertEquals(item, offer())
        assertNull(offer(busy = true))
        assertNull(offer(tools = false))
    }

    @Test fun neverInAPasswordField() = assertNull(offer(secure = true))

    @Test fun offTheChipNeverShows() {
        assertNull(offer(enabled = false))
        assertNull(offer(history = false))
    }

    @Test fun nothingIsReadWithTheLabOffOrWhileTheStripIsBusy() {
        var asked = 0
        JustCopied.offer(false, true, true, false, secure = { asked++; false }, fresh = { asked++; item })
        JustCopied.offer(true, false, true, false, secure = { asked++; false }, fresh = { asked++; item })
        JustCopied.offer(true, true, true, true, secure = { asked++; false }, fresh = { asked++; item })
        assertEquals(0, asked)
        // A password field reads the field only, never the kept texts.
        JustCopied.offer(true, true, true, false, secure = { asked++; true }, fresh = { asked++; item })
        assertEquals(1, asked)
    }

    // The clipboard edge chip beside the suggestions (ClipboardEdge): persistent while history has
    // entries, so the clipboard is reachable mid-word; never the just-copied offer's consumption.

    @Test fun theEdgeChipShowsBesideSuggestionsWhenHistoryHasEntries() {
        assertTrue(ClipboardEdge.show(history = true, secure = false, idleLine = true) { true })
    }

    @Test fun theEdgeChipHidesWithoutEntriesOrSuggestions() {
        assertFalse(ClipboardEdge.show(history = true, secure = false, idleLine = true) { false })
        assertFalse(ClipboardEdge.show(history = true, secure = false, idleLine = false) { true })
    }

    @Test fun theEdgeChipNeverShowsInAPasswordField() =
        assertFalse(ClipboardEdge.show(history = true, secure = true, idleLine = true) { true })

    @Test fun withHistoryOffNothingIsReadForTheEdgeChip() {
        var asked = 0
        assertFalse(ClipboardEdge.show(history = false, secure = false, idleLine = true) { asked++; true })
        assertEquals(0, asked)
    }
}
