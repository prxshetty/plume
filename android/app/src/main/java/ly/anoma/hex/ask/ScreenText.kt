package ly.anoma.hex.ask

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
    /** Hard ceiling for a text tree: the "Max screen text" setting always sits at or below this. */
    const val MAX_CHARS = 8_000
    /** Enough for a long conversation's visible messages, and small enough not to walk a huge page. */
    const val MAX_NODES = 1_000

    /** The visible text in reading order, one node a line, without passwords, invisible parts or repeated
     * lines. Longer than [maxChars], the oldest text goes: the newest messages are what a reply needs. */
    fun flatten(root: ScreenNode, maxChars: Int = MAX_CHARS): String {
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
        val text = lines.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()
        if (text.length <= maxChars) return text
        val cut = text.length - maxChars
        val start = text.indexOf('\n', cut).let { if (it == -1) cut else it + 1 }
        return text.substring(start.coerceAtMost(text.length)).trim()
    }
}

/** The app in front and its visible text, read only when a person taps Ask. */
internal data class ScreenSnapshot(val text: String, val packageName: String, val appLabel: String)
