package room.mios

private val mioBodyHeading = Regex("""(?im)^\s*###\s*Main Response[ \t]*\r?\n*""")
internal fun String.isMioReviewPreset() = this == BUNDLED_CHOCOCHIP_ID || this == "mio-moon-cheese"
internal fun mioReplyBody(text: String, presetId: String): String =
    if (!presetId.isMioReviewPreset()) text else mioBodyHeading.find(text)?.let { text.substring(it.range.last + 1) }.orEmpty()

/** Display-only preset regexes for one message; chat bubbles and reader pages must both run them. */
fun displayMessageText(message: Message, raw: String, index: Int, lastIndex: Int, preset: Preset, displayPresets: List<Preset>, character: Character, persona: Persona?): String {
    val messageScripts = displayPresets.firstOrNull { it.id == message.displayPresetId }?.regexScripts ?: preset.regexScripts
    val rules = if (messageScripts == preset.regexScripts) listOf(preset.regexScripts) else listOf(preset.regexScripts, messageScripts)
    val macros = TavernMacros(mapOf("char" to character.name, "user" to (persona?.name ?: "我")))
    var out = raw
    rules.forEach { scripts ->
        if (scripts.isNotEmpty()) out = TavernRegex.apply(out, scripts, if (message.role == "user") 1 else 2, true, lastIndex - index, edited = message.edited, macros = macros)
    }
    return out
}

/** One visible IM bubble. [pauseMs] is the beat before it appears; [label] is the story time shown on the bubble. */
data class ChatBubble(val text: String, val pauseMs: Int = 0, val label: String = "")

/**
 * Splits a model reply into IM bubbles. The chat preset asks for one message per line, prefixed with the story
 * date and time, e.g. `[10-16 21:06] 在。`; the date is kept for pacing and continuity but only the time is shown.
 * `<msg>` tags remain supported for older replies, and a long single paragraph is split as a last resort.
 */
object ChatBubbles {
    // `[MM-DD HH:MM]`, `[YYYY-MM-DD HH:MM]` or the legacy `[HH:MM]`.
    private val stampedLine = Regex("^\\s*\\[\\s*(?:(\\d{4})-)?(\\d{1,2})-(\\d{1,2})\\s+(\\d{1,2})[:：](\\d{2})\\s*]\\s*(.+)$")
    private val legacyLine = Regex("^\\s*\\[\\s*(\\d{1,2})[:：](\\d{2})\\s*]\\s*(.+)$")
    private val closed = Regex("<msg>([\\s\\S]*?)</msg>", RegexOption.IGNORE_CASE)
    private val pauseTag = Regex("<pause(?:\\s+(long|\\d+(?:\\.\\d+)?))?\\s*/?>", RegexOption.IGNORE_CASE)
    /** Preset-only blocks that must never become a chat bubble (action options, plot summary, asides, thinking). */
    private val droppedTags = listOf("options", "summary", "comment", "think_nya", "report_nya", "think", "thought", "os", "background", "w2g")
    private val droppedBlocks = droppedTags.map { Regex("<$it\\b[^>]*>[\\s\\S]*?</$it>", RegexOption.IGNORE_CASE) }
    /** When chat format is off, keep the text inside novel-only blocks but drop their tags. */
    private val novelWrappers = listOf(Regex("</?(?:options|option|summary|comment|background|thought|os|think_nya|report_nya|w2g)\\b[^>]*>", RegexOption.IGNORE_CASE))
    private val controlTokens = Regex("<<<\\|catgodml\\|[^\\n]*?>>>|<\\|sep\\|>|<\\|merge\\|>\\s*")
    private val wrappers = listOf(
        Regex("</?msg>", RegexOption.IGNORE_CASE),
        Regex("</?(game|story_plot|story_body|story_after_format|think|plan|story_scene|date|time|location|story_dx_setting|story_setting|story_history|writing_setting)>", RegexOption.IGNORE_CASE),
        Regex("<status\\s[^>]*/>", RegexOption.IGNORE_CASE),
        Regex("<!--([\\s\\S]*?)-->", RegexOption.IGNORE_CASE),
    )
    private val fence = Regex("^```[a-zA-Z]*\\s*|\\s*```$")
    private val sentence = Regex("[^。！？!?…~～\\n]+[。！？!?…~～\\n]+|[^。！？!?…~～\\n]+$")
    // Models sometimes put the stamp on its own line; join it with the message that follows.
    private val lonelyStamped = Regex("(?m)^(\\s*\\[\\s*(?:(?:\\d{4})-)?\\d{1,2}-\\d{1,2}\\s+\\d{1,2}[:：]\\d{2}\\s*])\\s*\\n+\\s*(?=\\S)")
    private val lonelyLegacy = Regex("(?m)^(\\s*\\[\\s*\\d{1,2}[:：]\\d{2}\\s*])\\s*\\n+\\s*(?=\\S)")

    private fun joinLonelyStamps(text: String): String = lonelyLegacy.replace(lonelyStamped.replace(text, "$1 "), "$1 ")

    /** While streaming, an excluded block may not be closed yet; hide it instead of flashing its contents. */
    private fun suppressOpenBlocks(text: String): String {
        var result = text
        droppedTags.forEach { tag ->
            val open = result.lastIndexOf("<$tag", ignoreCase = true)
            val close = result.lastIndexOf("</$tag", ignoreCase = true)
            if (open > close) result = result.substring(0, open)
        }
        return result
    }

    private data class Stamp(val label: String, val absoluteMinutes: Int)

    private fun stamp(line: String): Stamp? {
        stampedLine.find(line)?.let { match ->
            val hour = match.groupValues[4].toIntOrNull() ?: return@let
            val minute = match.groupValues[5].toIntOrNull() ?: return@let
            val month = match.groupValues[2].toIntOrNull() ?: 0
            val day = match.groupValues[3].toIntOrNull() ?: 0
            val absolute = (month * 31 + day) * 1440 + hour * 60 + minute
            return Stamp("%02d:%02d".format(hour, minute), absolute)
        }
        legacyLine.find(line)?.let { match ->
            val hour = match.groupValues[1].toIntOrNull() ?: return@let
            val minute = match.groupValues[2].toIntOrNull() ?: return@let
            return Stamp("%02d:%02d".format(hour, minute), hour * 60 + minute)
        }
        return null
    }

    private fun contentOf(line: String): String {
        stampedLine.find(line)?.let { return it.groupValues[6] }
        legacyLine.find(line)?.let { return it.groupValues[3] }
        return line
    }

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

    /** Gap between two stamped lines becomes the beat before the next bubble. */
    private fun gapMs(previous: Stamp?, next: Stamp?): Int {
        if (previous == null || next == null) return 600
        return when (next.absoluteMinutes - previous.absoluteMinutes) {
            in Int.MIN_VALUE..1 -> 500
            in 2..4 -> 1400
            in 5..30 -> 2200
            else -> 3000
        }
    }

    fun clean(raw: String, dropNovelBlocks: Boolean = true, streaming: Boolean = false): String {
        var text = pauseTag.replace(raw, "")
        if (dropNovelBlocks) {
            if (streaming) text = suppressOpenBlocks(text)
            droppedBlocks.forEach { text = it.replace(text, "") }
        } else {
            novelWrappers.forEach { text = it.replace(text, "") }
        }
        text = controlTokens.replace(text, "")
        wrappers.forEach { text = it.replace(text, "") }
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

    private fun stamped(raw: String, seed: Int, split: Boolean, streaming: Boolean): List<ChatBubble>? {
        val lines = clean(raw, streaming = streaming).lines().map { it.trimEnd() }.filter { it.isNotBlank() }
        if (lines.isEmpty() || lines.none { stamp(it) != null }) return null
        val bubbles = mutableListOf<ChatBubble>()
        var previous: Stamp? = null
        lines.forEach { line ->
            val current = stamp(line)
            val text = clean(contentOf(line), streaming = streaming)
            if (text.isBlank()) return@forEach
            val plan = if (split && lines.size == 1) bubblePlan(text, seed) else 1
            val parts = splitInto(text, plan, current?.label.orEmpty())
            parts.forEachIndexed { index, part ->
                val gap = when {
                    previous == null && index == 0 -> 0
                    index == 0 -> gapMs(previous, current)
                    else -> 600
                }
                bubbles += ChatBubble(part.text, gap + part.pauseMs, if (index == 0) current?.label.orEmpty() else "")
            }
            previous = current ?: previous
        }
        return bubbles.ifEmpty { null }
    }

    /** Bubbles from stamped lines first, then `<msg>` blocks, then a single (optionally split) paragraph. */
    fun parse(raw: String, streaming: Boolean = false, splitLongReplies: Boolean = false, seed: Int = 0, dropNovelBlocks: Boolean = true): List<ChatBubble> {
        val text = joinLonelyStamps(raw)
        if (dropNovelBlocks) stamped(text, seed, splitLongReplies, streaming)?.let { return it }
        if (!text.contains("<msg", ignoreCase = true)) {
            val body = clean(text, dropNovelBlocks, streaming)
            if (body.isBlank()) return emptyList()
            return if (splitLongReplies) splitInto(body, bubblePlan(body, seed)) else listOf(ChatBubble(body))
        }
        val bubbles = mutableListOf<ChatBubble>()
        var cursor = 0
        closed.findAll(text).forEach { match ->
            val between = text.substring(cursor, match.range.first)
            val body = clean(match.groupValues[1], dropNovelBlocks, streaming)
            if (body.isNotBlank()) bubbles += ChatBubble(body, beat(between))
            cursor = match.range.last + 1
        }
        val tail = text.substring(cursor)
        val open = clean(tail, dropNovelBlocks, streaming)
        if (open.isNotBlank()) bubbles += ChatBubble(open, beat(tail))
        if (bubbles.size == 1 && splitLongReplies && !streaming) return splitInto(bubbles.single().text, bubblePlan(bubbles.single().text, seed))
        return bubbles
    }

    /** One-line preview without protocol shells or stamp prefixes, for cards and lists. */
    private val previewHtml = Regex("""(?i)<!doctype\s+html|<(?:html|body|head|div|span|p|section|article|script|style|h[1-6]|br)\b""")
    private val previewFence = Regex("""(?m)^\s*```[\w+-]*[ \t]*$""")

    fun preview(raw: String): String = clean(joinLonelyStamps(raw))
        .let { text ->
            val content = previewFence.replace(text, "")
            if (previewHtml.containsMatchIn(content)) org.jsoup.Jsoup.parse(content).body().text() else content
        }
        .lines()
        .joinToString(" ") { line -> stampedLine.replace(legacyLine.replace(line, "$3"), "$6").trim() }
        .replace(Regex("\\s+"), " ")
        .trim()

    /** Rewrites legacy `[HH:MM]` stamps to `[MM-DD HH:MM]` so chat history carries dates to the model. */
    fun withDates(text: String, at: Long): String {
        if (!text.contains("[")) return text
        val zone = java.time.ZoneId.systemDefault()
        val local = java.time.Instant.ofEpochMilli(at).atZone(zone)
        val monthDay = "%02d-%02d".format(local.monthValue, local.dayOfMonth)
        return text.lines().joinToString("\n") { line ->
            val legacy = legacyLine.find(line) ?: return@joinToString line
            "[$monthDay ${legacy.groupValues[1].padStart(2, '0')}:${legacy.groupValues[2]}] ${legacy.groupValues[3]}"
        }
    }

    /** True when the reply ends inside an unclosed `<msg>` block and more text is still streaming in. */
    fun awaitingText(raw: String): Boolean = raw.isNotBlank() && raw.lastIndexOf("<msg>", ignoreCase = true) > raw.lastIndexOf("</msg>", ignoreCase = true)

    /** Rough human typing time for a bubble, so short replies do not crawl and long ones are not instant. */
    fun typingMs(text: String): Int = (320 + text.length * 42).coerceIn(450, 2600)
}


