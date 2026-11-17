package room.mios

/** One visible IM bubble. [pauseMs] is the beat before it appears; [label] is the story time stamp when provided. */
data class ChatBubble(val text: String, val pauseMs: Int = 0, val label: String = "")

/**
 * Splits a model reply into IM bubbles. The chat preset asks for one message per line, prefixed with the story
 * time, e.g. `[18:04] 在。` / `[18:05] 刚把灯留着`. Line starts drive the split; `<msg>` tags remain supported for
 * older replies, and a long single paragraph is split at a sentence boundary as a last resort.
 */
object ChatBubbles {
    private val stampedLine = Regex("^\\s*\\[\\s*(\\d{1,2}[:：]\\d{2})\\s*]\\s*(.+)$")
    private val closed = Regex("<msg>([\\s\\S]*?)</msg>", RegexOption.IGNORE_CASE)
    private val pauseTag = Regex("<pause(?:\\s+(long|\\d+(?:\\.\\d+)?))?\\s*/?>", RegexOption.IGNORE_CASE)
    private val wrappers = listOf(
        Regex("</?msg>", RegexOption.IGNORE_CASE),
        Regex("</?(story_plot|story_body|story_after_format|think|plan|story_scene|date|time|location|story_dx_setting|story_setting|story_history|writing_setting)>", RegexOption.IGNORE_CASE),
        Regex("<status\\s[^>]*/>", RegexOption.IGNORE_CASE),
        Regex("<w2g>([\\s\\S]*?)</w2g>", RegexOption.IGNORE_CASE),
        Regex("<!--([\\s\\S]*?)-->", RegexOption.IGNORE_CASE),
    )
    private val fence = Regex("^```[a-zA-Z]*\\s*|\\s*```$")
    private val sentence = Regex("[^。！？!?…~～\\n]+[。！？!?…~～\\n]+|[^。！？!?…~～\\n]+$")
    private val minuteLabel = Regex("^(\\d{1,2})[:：](\\d{2})$")

    /** `null` beat = no pause tag; `long` ≈ 1.4s; a number is seconds. */
    private fun beat(segment: String): Int {
        val match = pauseTag.find(segment) ?: return 0
        val value = match.groupValues.getOrNull(1).orEmpty()
        return when {
            value.isBlank() -> 500
            value == "long" -> 1400
            else -> ((value.toFloatOrNull() ?: 0f) * 1000f).toInt().coerceIn(200, 5000)
        }
    }

    private fun minutes(label: String): Int? {
        val match = minuteLabel.find(label) ?: return null
        return match.groupValues[1].toIntOrNull()?.times(60)?.plus(match.groupValues[2].toIntOrNull() ?: 0)
    }

    /** Gap between two stamped lines becomes the beat before the next bubble. */
    private fun gapMs(previous: String, next: String): Int {
        val a = minutes(previous) ?: return 600
        val b = minutes(next) ?: return 600
        return when (b - a) {
            0, 1 -> 500
            in 2..4 -> 1400
            else -> 2200
        }.coerceAtLeast(300)
    }

    fun clean(raw: String): String {
        var text = pauseTag.replace(raw, "")
        wrappers.forEach { text = it.replace(text, if (it.pattern.startsWith("<w2g>")) "$1" else "") }
        return text.trim().replace(fence, "").trim()
    }

    /**
     * Sentences of one bubble become consecutive messages when there is more than one thought: a short
     * acknowledgement stays as one message, while two or three distinct sentences read like separate sends.
     */
    private fun splitSentences(text: String, label: String = ""): List<ChatBubble> {
        if (text.length < 16) return listOf(ChatBubble(text, 0, label))
        val sentences = sentence.findAll(text).map { it.value.trim() }.filter { it.isNotBlank() }.toList()
        if (sentences.size < 2) return listOf(ChatBubble(text, 0, label))
        val groups = if (sentences.size <= 3) sentences.map { listOf(it) }
        else sentences.take(2).map { listOf(it) } + listOf(sentences.drop(2))
        return groups.mapIndexed { index, group ->
            ChatBubble(group.joinToString("").trim(), if (index == 0) 0 else 600, if (index == 0) label else "")
        }
    }

    private fun stamped(raw: String): List<ChatBubble>? {
        val lines = raw.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
        if (lines.isEmpty() || lines.none { stampedLine.matches(it) }) return null
        val bubbles = mutableListOf<ChatBubble>()
        var previous = ""
        lines.forEach { line ->
            val match = stampedLine.find(line)
            val label = match?.groupValues?.get(1)?.replace('：', ':').orEmpty()
            val text = clean(match?.groupValues?.get(2) ?: line)
            if (text.isBlank()) return@forEach
            val parts = splitSentences(text, label)
            parts.forEachIndexed { index, part ->
                val gap = if (previous.isBlank() && index == 0) 0 else if (index == 0) gapMs(previous, label) else 600
                bubbles += ChatBubble(part.text, gap + part.pauseMs, if (index == 0) label else "")
            }
            previous = label
        }
        return bubbles.ifEmpty { null }
    }

    /** Bubbles from stamped lines first, then `<msg>` blocks, then a single (optionally split) paragraph. */
    fun parse(raw: String, streaming: Boolean = false, splitLongReplies: Boolean = false): List<ChatBubble> {
        stamped(raw)?.let { return it }
        if (!raw.contains("<msg", ignoreCase = true)) {
            val text = clean(raw)
            if (text.isBlank()) return emptyList()
            return if (splitLongReplies) splitSentences(text) else listOf(ChatBubble(text))
        }
        val bubbles = mutableListOf<ChatBubble>()
        var cursor = 0
        closed.findAll(raw).forEach { match ->
            val between = raw.substring(cursor, match.range.first)
            val text = clean(match.groupValues[1])
            if (text.isNotBlank()) bubbles += ChatBubble(text, beat(between))
            cursor = match.range.last + 1
        }
        val tail = raw.substring(cursor)
        val open = clean(tail)
        if (open.isNotBlank()) bubbles += ChatBubble(open, beat(tail))
        if (bubbles.size == 1 && splitLongReplies && !streaming) return splitSentences(bubbles.single().text)
        return bubbles
    }

    /** True when the reply ends inside an unclosed `<msg>` block and more text is still streaming in. */
    fun awaitingText(raw: String): Boolean = raw.isNotBlank() && raw.lastIndexOf("<msg>", ignoreCase = true) > raw.lastIndexOf("</msg>", ignoreCase = true)

    /** Rough human typing time for a bubble, so short replies do not crawl and long ones are not instant. */
    fun typingMs(text: String): Int = (320 + text.length * 42).coerceIn(450, 2600)
}


