package room.mios

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ChatModeTest {
    private fun asset(path: String): File = listOf(File("src/main/$path"), File("app/src/main/$path")).first { it.exists() }
    private fun chatPreset(): Preset {
        val preset = TavernPresets.read(asset("assets/presets/mio-chat.json").readText(), "细语 · 聊天模式")
        return preset
    }

    @Test fun multiMessageReplySplitsIntoBubblesWithPauses() {
        val raw = "<msg>在的。</msg><pause/><msg>你到了吗？</msg><pause long/><msg>我把灯留着。</msg>"
        val bubbles = ChatBubbles.parse(raw)
        assertEquals(listOf("在的。", "你到了吗？", "我把灯留着。"), bubbles.map { it.text })
        assertEquals(listOf(0, 1, 2), bubbles.map { it.pause })
    }

    @Test fun replyWithoutTagsFallsBackToSingleBubbleAndStripsProtocol() {
        val raw = "```\n<story_body>我把伞靠在门边。</story_body>\n```"
        val bubbles = ChatBubbles.parse(raw)
        assertEquals(1, bubbles.size)
        assertEquals("我把伞靠在门边。", bubbles.single().text)
    }

    @Test fun streamingKeepsOpenMessageAndDetectsPendingText() {
        assertTrue(ChatBubbles.awaitingText("<msg>在的。</msg><msg>我刚"))
        assertFalse(ChatBubbles.awaitingText("<msg>在的。</msg>"))
        val bubbles = ChatBubbles.parse("<msg>在的。</msg><msg>我刚", streaming = true)
        assertEquals(listOf("在的。", "我刚"), bubbles.map { it.text })
    }

    @Test fun chatPresetAsksForShortBubbleOutputAndHidesTagsInBookMode() {
        val preset = chatPreset()
        assertEquals("细语 · 聊天模式", preset.name)
        assertTrue(preset.entries.any { it.marker && it.id == "chatHistory" })
        val main = preset.entries.first { it.id == "main" }
        assertTrue(main.content.contains("<msg>"))
        assertTrue(main.content.contains("默认只发 1 条"))
        val regex = preset.regexScripts.single()
        val source = "<msg>在的。</msg><pause/> 你到了吗？"
        assertEquals("在的。你到了吗？", TavernRegex.apply(source, listOf(regex), 2, true))
        assertEquals(source, TavernRegex.apply(source, listOf(regex), 2, false))
    }

    @Test fun chatPresetPromptCarriesCharacterAndNeverNovelProtocol() {
        val preset = chatPreset()
        val story = Story(characterId = "c", title = "聊天", messages = listOf(Message(role = "user", text = "在吗")))
        val prompt = PromptEngine.build(Character(name = "Mio", description = "书店店主"), Persona(name = "我"), preset, story, Settings(contextChars = 500000), emptyList()).joinToString("\n") { it.content }
        assertTrue(prompt.contains("书店店主"))
        assertTrue(prompt.contains("<msg>"))
        assertTrue(prompt.contains("在吗"))
        assertFalse(prompt.contains("<story_plot>"))
        assertFalse(prompt.contains("STORY_PLOT_OUTPUT"))
    }

    @Test fun storyModeDefaultsToBookAndSurvivesCodec() {
        val legacy = codec.decodeFromString<Story>("""{"characterId":"c","title":"旧故事"}""")
        assertEquals("book", legacy.mode)
        val chat = Story(characterId = "c", title = "聊天", mode = "chat")
        assertEquals("chat", codec.decodeFromString<Story>(codec.encodeToString(Story.serializer(), chat)).mode)
    }

    @Test fun bundledUpgradeAddsChatPresetOnceAndKeepsRong() {
        val rong = TavernPresets.read(asset("assets/presets/rong-rhea-v8.json").readText(), "RONG").copy(id = BUNDLED_RONG_ID)
        val chat = chatPreset().copy(id = CHAT_PRESET_ID)
        val data = AppData().withCurrentBundledPreset(rong, chat)
        assertEquals(listOf(BUNDLED_RONG_ID, CHAT_PRESET_ID), data.presets.map { it.id })
        assertEquals(5, data.bundledPresetVersion)
        assertEquals(data, data.withCurrentBundledPreset(rong, chat))
    }
}
