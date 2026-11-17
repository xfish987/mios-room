package room.mios

import org.junit.Assert.*
import org.junit.Test

class ChatTimelineTest {
    private fun day(offset: Long, hour: Int = 12): Long {
        val base = java.time.LocalDate.now().minusDays(offset).atTime(hour, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        return base
    }

    @Test fun sameDayChatsHaveNoGap() {
        val now = day(0, 20)
        val story = Story(characterId = "c", title = "今天", created = day(0, 9), messages = listOf(Message(role = "user", text = "在吗", time = day(0, 10))))
        val timeline = chatTimeline(story, now)
        assertEquals(1, timeline.dayIndex)
        assertEquals(0, timeline.gapDays)
    }

    @Test fun nextDayIsGapOneAndSecondDayOfKnowing() {
        val now = day(0, 9)
        val story = Story(characterId = "c", title = "昨天", created = day(1, 21), messages = listOf(Message(role = "assistant", text = "[22:10] 晚安", time = day(1, 22))))
        val timeline = chatTimeline(story, now)
        assertEquals(2, timeline.dayIndex)
        assertEquals(1, timeline.gapDays)
    }

    @Test fun longerGapCountsWholeDaysAndLegacyCreated() {
        val now = day(0, 9)
        val last = Message(role = "user", text = "晚安", time = day(3, 23))
        val story = Story(characterId = "c", title = "很久", created = 0, messages = listOf(Message(role = "user", text = "你好", time = day(6, 10)), last))
        val timeline = chatTimeline(story, now)
        assertEquals(7, timeline.dayIndex)
        assertEquals(3, timeline.gapDays)
    }

    @Test fun emptyChatStartsOnDayOne() {
        val timeline = chatTimeline(Story(characterId = "c", title = "新"), day(0, 9))
        assertEquals(1, timeline.dayIndex)
        assertEquals(0, timeline.gapDays)
        assertNull(timeline.lastChatAt)
    }

    @Test fun promptCarriesDayAndGapWithoutLeavingMacros() {
        val file = listOf(java.io.File("app/src/main/assets/presets/mio-chat.json"), java.io.File("src/main/assets/presets/mio-chat.json")).first { it.exists() }
        val preset = TavernPresets.read(file.readText(), "聊天")
        val story = Story(characterId = "c", title = "隔天", created = day(2, 20), messages = listOf(Message(role = "user", text = "在吗", time = day(1, 21))))
        val prompt = PromptEngine.build(Character(name = "Mio"), Persona(name = "我"), preset, story, Settings(contextChars = 500000), emptyList()).joinToString("\n") { it.content }
        assertTrue(prompt.contains("认识第 3 天"))
        assertTrue(prompt.contains("（1 天前）"))
        assertFalse(prompt.contains("{{chat_day}}"))
        assertFalse(prompt.contains("{{chat_gap}}"))
        assertFalse(prompt.contains("{{time}}"))
    }
}

