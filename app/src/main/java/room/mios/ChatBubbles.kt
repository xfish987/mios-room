package room.mios

/** One visible IM bubble. [pause] 0 = none, 1 = short beat, 2 = longer beat before this bubble appears. */
data class ChatBubble(val text: String, val pause: Int = 0)

/**
 * Splits a model reply into IM bubbles. The bundled chat preset asks for `<msg>…</msg>` blocks with optional
 * `<pause/>` / `<pause long/>` beats; unknown wrapper tags are removed so switching a novel-mode story into the
 * chat room never dumps raw protocol text into bubbles.
 */
object ChatBubbles {
    private val closed = Regex("<msg>([\\s\\S]*?)</msg>", RegexOption.IGNORE_CASE)
    private val pauseLong = Regex("<pause\\s+long\\s*/?>", RegexOption.IGNORE_CASE)
    private val pauseShort = Regex("<pause\\s*/?>", RegexOption.IGNORE_CASE)
    private val wrappers = listOf(
        Regex("</?msg>", RegexOption.IGNORE_CASE),
        Regex("</?(story_plot|story_body|story_after_format|think|plan|story_scene|date|time|location|story_dx_setting|story_setting|story_history|writing_setting)>", RegexOption.IGNORE_CASE),
        Regex("<status\\s[^>]*/>", RegexOption.IGNORE_CASE),
        Regex("<w2g>([\\s\\S]*?)</w2g>", RegexOption.IGNORE_CASE),
        Regex("<!--([\\s\\S]*?)-->", RegexOption.IGNORE_CASE),
    )
    private val fence = Regex("^```[a-zA-Z]*\\s*|\\s*```$")

    fun clean(raw: String): String {
        var text = raw.replace(pauseLong, "").replace(pauseShort, "")
        wrappers.forEach { text = it.replace(text, if (it.pattern.startsWith("<w2g>")) "$1" else "") }
        return text.trim().replace(fence, "").trim()
    }

    /** Closed bubbles plus, while [streaming], the text after the last `</msg>` as an open bubble. */
    fun parse(raw: String, streaming: Boolean = false): List<ChatBubble> {
        if (!raw.contains("<msg", ignoreCase = true)) {
            val text = clean(raw)
            return if (text.isBlank()) emptyList() else listOf(ChatBubble(text))
        }
        val bubbles = mutableListOf<ChatBubble>()
        var cursor = 0
        closed.findAll(raw).forEach { match ->
            val between = raw.substring(cursor, match.range.first)
            val pause = when {
                pauseLong.containsMatchIn(between) -> 2
                pauseShort.containsMatchIn(between) -> 1
                else -> 0
            }
            val text = clean(match.groupValues[1])
            if (text.isNotBlank()) bubbles += ChatBubble(text, pause)
            cursor = match.range.last + 1
        }
        val tail = raw.substring(cursor)
        val open = clean(tail)
        if (open.isNotBlank()) bubbles += ChatBubble(open, if (pauseLong.containsMatchIn(tail)) 2 else if (pauseShort.containsMatchIn(tail)) 1 else 0)
        return if (!streaming && tail.isNotBlank()) bubbles else bubbles
    }

    /** True when the reply ends inside an unclosed `<msg>` block and more text is still streaming in. */
    fun awaitingText(raw: String): Boolean = raw.isNotBlank() && raw.lastIndexOf("<msg>", ignoreCase = true) > raw.lastIndexOf("</msg>", ignoreCase = true)
}
