package com.prxshetty.plume.ask

import java.io.File

/** The pictures Plume itself put into the field being edited, in the order it put them there, for the current
 * input session only. An editor gives Ask no way to list a field's pictures back (they arrive as image spans over
 * replacement characters), so Ask matches the field's picture marks against this list in order; a picture the
 * editor pasted itself is not registered and travels as a placeholder instead. Cleared when the field changes. */
internal class FieldImageRegistry {
    private val files = mutableListOf<File>()

    @Synchronized fun register(file: File) {
        if (files.size < MAX) files += file
    }

    @Synchronized fun clear() {
        files.clear()
    }

    /** The first [count] registered pictures, in insertion order; the same file inserted twice appears twice. */
    @Synchronized fun first(count: Int): List<File> = if (count <= 0) emptyList() else files.take(count)

    private companion object {
        /** Enough for a field of pictures; more than this keeps registry and payload bounded. */
        const val MAX = 8
    }
}
