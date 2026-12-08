package com.prxshetty.plume.ask

/** A window's text, flattened from an accessibility tree. Kept separate from Android's classes so the
 * filtering and ordering are unit-testable. */
internal data class ScreenNode(
    val text: String? = null,
    val description: String? = null,
    val password: Boolean = false,
    val visible: Boolean = true,
    val children: List<ScreenNode> = emptyList(),
)

internal object ScreenText {
    /** A phone screen's nodes fit well inside this; it only stops a runaway page. */
    const val MAX_NODES = 4_000

    /** The visible text in reading order, one node a line, without passwords, invisible parts or repeated
     * lines. Everything on the screen is included: no character cap is needed on a phone. */
    fun flatten(root: ScreenNode): String {
        val lines = ArrayList<String>()
        val seen = HashSet<String>()
        var visited = 0
        fun walk(node: ScreenNode) {
            if (node.password || !node.visible || visited >= MAX_NODES) return
            visited++
            val line = (node.text ?: node.description)?.replace('\u00a0', ' ')?.trim()
            if (!line.isNullOrEmpty() && seen.add(line)) lines.add(line)
            for (child in node.children) walk(child)
        }
        walk(root)
        return lines.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()
    }
}

/** The app in front and its visible text, read only when a person taps Ask. */
internal data class ScreenSnapshot(val text: String, val packageName: String, val appLabel: String)
