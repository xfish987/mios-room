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

    private fun sentencesOf(text: String): List<String> =
        sentence.findAll(text).map { it.value.trim() }.filter { it.isNotBlank() }.toList()

    /**
     * How many bubbles one reply becomes. Sentence count sets the ceiling (1..3), and a per-message seed
     * picks where inside that range this turn lands, so consecutive replies do not all look like two bubbles.
     */
    fun bubblePlan(text: String, seed: Int): Int {
        if (text.length < 16) return 1
        val count = sentencesOf(text).size
        if (count < 2) return 1
        val ceiling = minOf(count, 3)
        val spread = seed.ushr(1) + text.length
        return 1 + (spread % ceiling)
    }

    /** Split [text] into exactly [count] bubbles, distributing whole sentences as evenly as possible. */
    fun splitInto(text: String, count: Int, label: String = ""): List<ChatBubble> {
        val sentences = sentencesOf(text)
        if (count <= 1 || sentences.size < 2) return listOf(ChatBubble(text, 0, label))
        val buckets = minOf(count, sentences.size)
        val groups = (0 until buckets).map { index ->
            val from = index * sentences.size / buckets
            val to = (index + 1) * sentences.size / buckets
            sentences.subList(from, to).joinToString("").trim()
        }.filter { it.isNotBlank() }
        return groups.mapIndexed { index, part ->
            ChatBubble(part, if (index == 0) 0 else 600, if (index == 0) label else "")
        }
    }

    private fun stamped(raw: String, seed: Int, split: Boolean): List<ChatBubble>? {
        val lines = raw.lines().map { it.trimEnd() }.filter { it.isNotBlank() }
        if (lines.isEmpty() || lines.none { stampedLine.matches(it) }) return null
        val bubbles = mutableListOf<ChatBubble>()
        var previous = ""
        lines.forEach { line ->
            val match = stampedLine.find(line)
            val label = match?.groupValues?.get(1)?.replace('：', ':').orEmpty()
            val text = clean(match?.groupValues?.get(2) ?: line)
            if (text.isBlank()) return@forEach
            val plan = if (split && lines.size == 1) bubblePlan(text, seed) else 1
            val parts = splitInto(text, plan, label)
            parts.forEachIndexed { index, part ->
                val gap = if (previous.isBlank() && index == 0) 0 else if (index == 0) gapMs(previous, label) else 600
                bubbles += ChatBubble(part.text, gap + part.pauseMs, if (index == 0) label else "")
            }
            previous = label
        }
        return bubbles.ifEmpty { null }
    }

    /** Bubbles from stamped lines first, then `<msg>` blocks, then a single (optionally split) paragraph. */
    fun parse(raw: String, streaming: Boolean = false, splitLongReplies: Boolean = false, seed: Int = 0): List<ChatBubble> {
        stamped(raw, seed, splitLongReplies)?.let { return it }
        if (!raw.contains("<msg", ignoreCase = true)) {
            val text = clean(raw)
            if (text.isBlank()) return emptyList()
            return if (splitLongReplies) splitInto(text, bubblePlan(text, seed)) else listOf(ChatBubble(text))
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
        if (bubbles.size == 1 && splitLongReplies && !streaming) return splitInto(bubbles.single().text, bubblePlan(bubbles.single().text, seed))
        return bubbles
    }

    /** True when the reply ends inside an unclosed `<msg>` block and more text is still streaming in. */
    fun awaitingText(raw: String): Boolean = raw.isNotBlank() && raw.lastIndexOf("<msg>", ignoreCase = true) > raw.lastIndexOf("</msg>", ignoreCase = true)

    /** Rough human typing time for a bubble, so short replies do not crawl and long ones are not instant. */
    fun typingMs(text: String): Int = (320 + text.length * 42).coerceIn(450, 2600)
}




