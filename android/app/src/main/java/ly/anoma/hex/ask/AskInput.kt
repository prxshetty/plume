package ly.anoma.hex.ask

/** What the field held when Ask was asked, split into the text to edit and the instruction to follow.
 * [original] is the exact field text a Replace swaps for the reply; an empty one means Insert at the cursor. */
internal data class AskInput(
    val text: String,
    val instruction: String,
    val original: String,
    val wasSelection: Boolean,
)

/**
 * Splits the field at the cursor. A selection is the text to edit and the rest of the field is the instruction.
 * Otherwise the last blank line separates a paragraph to edit from the instruction under it, and with no blank
 * line the whole field is the instruction (what Ask has always sent).
 */
internal fun splitAskInput(before: String, selected: String?, after: String): AskInput {
    if (!selected.isNullOrBlank()) return AskInput(selected, (before + after).trim(), selected, wasSelection = true)
    val cut = before.lastIndexOf("\n\n")
    return if (cut >= 0) {
        AskInput(before.substring(0, cut).trim(), before.substring(cut).trim(), before, wasSelection = false)
    } else {
        AskInput("", before.trim(), before, wasSelection = false)
    }
}
