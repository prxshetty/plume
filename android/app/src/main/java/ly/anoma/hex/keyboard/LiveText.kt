package ly.anoma.hex.keyboard

/** A streaming transcript shown in the editor as one provisional span: every new snapshot replaces the previous one
 * instead of appending to it (the snapshot is rolling, so appending would duplicate words).
 *
 * The text before the cursor is checked before touching it. If it no longer ends with [old], the person typed,
 * deleted or moved the cursor into the span: the caller freezes live updates rather than destroying their edit. */
internal object LiveText {
    /** Replaces [old] (of [oldLength] UTF-16 chars, 0 for none) with [text]. Returns the new length, or null when
     * the span was no longer where it was put, or the editor refused the edit. */
    fun replace(target: KeyboardTextTarget, old: String, oldLength: Int, text: String): Int? {
        if (!matches(target, old, oldLength)) return null
        target.beginBatch()
        try {
            if (oldLength > 0 && !target.deleteBefore(oldLength)) return null
            if (!target.commit(text)) return null
        } finally {
            target.endBatch()
        }
        return text.length
    }

    /** Takes a provisional span out of the editor before the final, formatted transcript goes in. */
    fun remove(target: KeyboardTextTarget, old: String, oldLength: Int): Boolean {
        if (!matches(target, old, oldLength)) return false
        target.beginBatch()
        try {
            return if (oldLength > 0) target.deleteBefore(oldLength) else true
        } finally {
            target.endBatch()
        }
    }

    private fun matches(target: KeyboardTextTarget, old: String, oldLength: Int): Boolean {
        if (oldLength == 0) return true
        val before = target.before(oldLength + 128) ?: return false
        return before.endsWith(old)
    }
}
