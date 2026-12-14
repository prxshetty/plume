package com.prxshetty.plume.keyboard

/** Labs › Keyboard › Offer what I just copied (#3188): the copy (text or image) made in the last 2 minutes, as a chip
 * in the strip's empty line where Keyboard tools would show. It reads only what Clipboard history already kept, never
 * the clipboard, so every copy Clipboard history skips (sensitive, Hex's own, a password or no-learning field) is
 * never offered. */
internal object JustCopied {
    /** How long after its copy a copy is offered, as Gboard's suggestion row does. */
    const val FRESH_MS = 2 * 60 * 1000L

    /** The newest kept copy when it was copied in the last [FRESH_MS] before [now], and after [offered], the newest copy
     * already tapped, dismissed or typed past: each copy is offered once. A clock set back offers nothing. */
    fun fresh(items: List<CopiedItem>, now: Long, offered: Long): CopiedItem? =
        items.maxByOrNull { it.copiedAt }?.takeIf { it.copiedAt > offered && now - it.copiedAt in 0 until FRESH_MS }

    /** Whether the strip offers a copy now: the lab, Clipboard history and Keyboard tools on, the strip free for the
     * tools ([busy] false) and not a password field. The field and the kept copies are read only once all of that holds,
     * so with the lab off nothing but the settings is read. */
    fun offer(enabled: Boolean, history: Boolean, tools: Boolean, busy: Boolean, secure: () -> Boolean,
              fresh: () -> CopiedItem?): CopiedItem? =
        if (!enabled || !history || !tools || busy || secure()) null else fresh()

    /** The chip's words: the text's first line that isn't blank, trimmed. */
    fun label(text: String) = ClipboardRules.preview(text).lineSequence().first()

    /** How many words of a kept text the strip chip shows: enough to recognise the copy, kept compact so the
     * pill wraps its label like an image pill wraps thumbnail and name, instead of stretching the line. */
    const val SHORT_WORDS = 3
    /** Most characters a short label shows before it ellipsizes (a long single token, like a link). */
    const val SHORT_CHARS = 28

    /** The chip's short words: [label]'s first [SHORT_WORDS] words, ellipsized, or its first [SHORT_CHARS]
     * characters when one token runs longer. The full first line stays for TalkBack ([label]). */
    fun shortLabel(text: String): String {
        val line = label(text)
        val words = line.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size > SHORT_WORDS) return words.take(SHORT_WORDS).joinToString(" ") + "\u2026"
        return if (line.length > SHORT_CHARS) line.take(SHORT_CHARS).trimEnd() + "\u2026" else line
    }
}

/** The clipboard edge chip at the strip's leading edge: persistent while Clipboard history has entries,
 * so the clipboard is reachable mid-word without deleting back to an empty line, and present on the hint
 * line too, in the same place, so it never jumps sides as suggestions come and go. Distinct from
 * [JustCopied]'s chip: showing it never consumes that one-time offer. Gated only on a secure field:
 * displaying entries the person kept elsewhere, on their own tap, is no more personalized learning than
 * native paste — copies made in a no-learning field are still never kept ([ClipboardRules.keeps]). With
 * history off there is no chip and [hasEntries] is never even asked. */
internal object ClipboardEdge {
    fun show(history: Boolean, secure: Boolean, idleLine: Boolean, hasEntries: () -> Boolean) =
        history && !secure && idleLine && hasEntries()
}
