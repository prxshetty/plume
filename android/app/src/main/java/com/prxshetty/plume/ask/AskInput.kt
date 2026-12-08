package com.prxshetty.plume.ask

/** How much of the field Ask reads around the cursor. */
internal const val ASK_FIELD_CAP = 4_000

/** What the field held when Ask was asked, split into the text to edit and the instruction to follow.
 * [original] is the exact field text a Replace swaps for the reply; an empty one means Insert at the cursor.
 * [before] and [after] are the field around a selection, kept so its instruction can be removed too. */
internal data class AskInput(
    val text: String,
    val instruction: String,
    val original: String,
    val wasSelection: Boolean,
    val before: String = "",
    val after: String = "",
)

/**
 * Splits the field at the cursor. A selection is the text to edit and the rest of the field is the instruction.
 * Otherwise the last blank line separates a paragraph to edit from the instruction under it, and with no blank
 * line the whole field is the instruction (what Ask has always sent).
 */
internal fun splitAskInput(before: String, selected: String?, after: String): AskInput {
    if (!selected.isNullOrBlank()) {
        return AskInput(selected, (before + after).trim(), selected, wasSelection = true, before = before, after = after)
    }
    val cut = before.lastIndexOf("\n\n")
    return if (cut >= 0) {
        AskInput(before.substring(0, cut).trim(), before.substring(cut).trim(), before, wasSelection = false)
    } else {
        AskInput("", before.trim(), before, wasSelection = false)
    }
}

/** The instruction to delete along with a selection's replacement: [before] or [after] characters around the
 * cursor, and the field text an Undo must put back. Only when the instruction is exactly one whole side of the
 * selection, so nothing else is touched; otherwise null and the instruction stays. */
internal data class InstructionSpan(val before: Int, val after: Int, val undo: String)

internal fun instructionRemoval(input: AskInput): InstructionSpan? {
    if (!input.wasSelection || input.instruction.isEmpty()) return null
    val pre = input.before
    val post = input.after
    val preTrim = pre.trim()
    val postTrim = post.trim()
    return when {
        postTrim.isEmpty() && preTrim == input.instruction && pre.length < ASK_FIELD_CAP ->
            InstructionSpan(pre.length, 0, pre + input.original)
        preTrim.isEmpty() && postTrim == input.instruction && post.length < ASK_FIELD_CAP ->
            InstructionSpan(0, post.length, input.original + post)
        else -> null
    }
}
