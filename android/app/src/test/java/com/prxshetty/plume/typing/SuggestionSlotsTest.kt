package com.prxshetty.plume.typing

import com.prxshetty.plume.typing.Suggestion.Kind
import org.junit.Assert.assertEquals
import org.junit.Test

/** Settings › Tools › Suggestions (Suggestion.place/withEmoji/clampSlots): how many slots the strip
 * shows, at every count from 1 to 5, with 3 exactly as it always was. */
class SuggestionSlotsTest {
    private fun word(s: String) = Suggestion(s, Kind.Word)
    private fun typed(s: String) = Suggestion(s, Kind.Typed)
    private fun texts(slots: List<Suggestion?>) = slots.map { it?.text }

    @Test fun theCountIsClampedToOneThroughFive() {
        assertEquals(1, Suggestion.clampSlots(0))
        assertEquals(3, Suggestion.clampSlots(3))
        assertEquals(5, Suggestion.clampSlots(9))
    }

    @Test fun oneSlotShowsTheLikeliestWordAlone() {
        val words = listOf(word("gone"), word("good"), word("going"))
        assertEquals(listOf("gone"), texts(Suggestion.place(words, 1)))
        // The emoji never takes the only slot there is.
        val emoji = Suggestion("😊", Kind.Emoji)
        assertEquals(listOf("gone"), texts(Suggestion.place(words + emoji, 1)))
        // withEmoji leaves the slots alone at one; place() is what truncates to the likeliest.
        assertEquals(words, Suggestion.withEmoji(words, "😊", 1))
    }

    @Test fun twoSlotsPutTheLikeliestOnTheLeft() {
        assertEquals(listOf("gone", "good"), texts(Suggestion.place(listOf(word("gone"), word("good"), word("going")), 2)))
    }

    @Test fun threeSlotsAreAsTheyAlwaysWere() {
        assertEquals(listOf("good", "gone", "going"),
            texts(Suggestion.place(listOf(word("gone"), word("good"), word("going")))))
        assertEquals(listOf("good", "gone", null),
            texts(Suggestion.place(listOf(word("gone"), word("good")), 3)))
    }

    @Test fun fourAndFiveExpandOutwardFromTheCentre() {
        val words = (1..5).map { word("w$it") }
        assertEquals(listOf("w2", "w1", "w3", "w4"), texts(Suggestion.place(words, 4)))
        assertEquals(listOf("w4", "w2", "w1", "w3", "w5"), texts(Suggestion.place(words, 5)))
    }

    @Test fun theEmojiKeepsTheLastOfFiveWithoutDisplacingTheCentre() {
        val emoji = Suggestion("😊", Kind.Emoji)
        val words = (1..5).map { word("w$it") }
        assertEquals(listOf("w4", "w2", "w1", "w3", emoji.text),
            texts(Suggestion.place(Suggestion.withEmoji(words, "😊", 5), 5)))
    }

    @Test fun whatWasTypedKeepsItsPriorityAtEveryCount() {
        val emoji = Suggestion("😊", Kind.Emoji)
        val words = listOf(typed("gon"), word("gone"), word("good"), word("going"))
        assertEquals(listOf("gon", "gone", "good", "going"),
            texts(Suggestion.place(words, 4)))
        assertEquals(listOf("gon", "gone", "good", "going", emoji.text),
            texts(Suggestion.place(Suggestion.withEmoji(words, "😊", 5), 5)))
    }
}
