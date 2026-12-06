package ly.anoma.hex.keyboard

/** The live transcript is Android's composing text: a new composition replaces the old one wherever the cursor is,
 * so Enter, cursor moves and the engine's own commits need no offsets of ours to go stale.
 *
 * A rolling snapshot must never be inserted twice. [matches] checks that the last snapshot is still present in the
 * text around the cursor: if the person edited inside it, the helper detaches instead of overwriting their edit. */
internal object LiveText {
    /** Replaces the provisional text, returning false when it was edited and must be detached. */
    fun replace(target: KeyboardTextTarget, published: String, text: String): Boolean {
        if (!matches(target, published)) return false
        return target.setComposingText(text)
    }

    /** Leaves the provisional text where it is as ordinary text, ready for the final transcript at the cursor. */
    fun remove(target: KeyboardTextTarget) = target.finishComposingText()

    /** Takes the provisional text out of the field so the final transcript replaces it instead of being appended
     * after it. An empty composition erases the span; finishing it leaves no stray composing state behind. */
    fun clear(target: KeyboardTextTarget) {
        target.setComposingText("")
        target.finishComposingText()
    }

    /** A rolling snapshot after a cut contains [cutChars] characters already committed in the field. Position, not
     * string equality: a formatting difference must not make the span grow to the whole transcript (and then erase it). */
    fun afterCut(text: String, cutChars: Int): String = when {
        cutChars <= 0 -> text
        text.length > cutChars -> text.substring(cutChars).trimStart()
        else -> ""
    }

    /** Whether [published] is still intact near the cursor. Edits outside the span leave it intact; an edit inside
     * the span changes it, and inserting a full rolling snapshot there would duplicate what was already said. */
    fun matches(target: KeyboardTextTarget, published: String): Boolean {
        if (published.isEmpty()) return true
        return contains(target, published)
    }

    /** Whether the field still holds [text] anywhere near the cursor. */
    fun contains(target: KeyboardTextTarget, text: String): Boolean {
        if (text.isEmpty()) return true
        val before = target.before(WINDOW) ?: return false
        val after = target.after(WINDOW) ?: ""
        return (before + target.selected().orEmpty() + after).contains(text)
    }

    private const val WINDOW = 8192
}
