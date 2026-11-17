package room.mios

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** In-world chat timeline derived from real dates: which day of knowing each other, and how long the gap was. */
data class ChatTimeline(val dayIndex: Int, val lastChatAt: Long?, val gapDays: Int)

fun chatTimeline(story: Story, now: Long): ChatTimeline {
    val start = if (story.created > 0) story.created else story.messages.minOfOrNull { it.time } ?: now
    val dayIndex = (daysBetween(start, now) + 1).coerceAtLeast(1)
    val lastChat = story.messages.lastOrNull { it.text.isNotBlank() }?.time
    val gapDays = lastChat?.let { daysBetween(it, now) } ?: 0
    return ChatTimeline(dayIndex, lastChat, gapDays.coerceAtLeast(0))
}

private fun daysBetween(from: Long, to: Long): Int {
    val zone = ZoneId.systemDefault()
    val a = Instant.ofEpochMilli(from).atZone(zone).toLocalDate()
    val b = Instant.ofEpochMilli(to).atZone(zone).toLocalDate()
    return java.time.temporal.ChronoUnit.DAYS.between(a, b).toInt()
}
