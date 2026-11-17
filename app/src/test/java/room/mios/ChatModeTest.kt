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
        assertEquals(listOf(0, 500, 1400), bubbles.map { it.pauseMs })
    }

    @Test fun replyWithoutTagsFallsBackToSingleBubbleAndStripsProtocol() {
        val raw = "```\n<story_body>我把伞靠在门边。</story_body>\n```"
        val bubbles = ChatBubbles.parse(raw)
        assertEquals(1, bubbles.size)
        assertEquals("我把伞靠在门边。", bubbles.single().text)
    }

    @Test fun latestSessionPicksTheMostRecentOfEachKind() {
        val chatOld = Story(characterId = "c", title = "聊天旧", mode = "chat", updated = 100)
        val chatNew = Story(characterId = "c", title = "聊天新", mode = "chat", updated = 300)
        val bookOld = Story(characterId = "c", title = "故事旧", updated = 200)
        val other = Story(characterId = "x", title = "别的人", updated = 900)
        val stories = listOf(chatOld, chatNew, bookOld, other)
        assertEquals("聊天新", latestSession(stories, "c", chat = true)?.title)
        assertEquals("故事旧", latestSession(stories, "c", chat = false)?.title)
        assertNull(latestSession(stories, "c2", chat = false))
        assertNull(latestSession(listOf(bookOld), "c", chat = true))
    }

    @Test fun chatStoriesAreLockedToTheChatPreset() {
        val chat = chatPreset()
        val stories = listOf(
            Story(characterId = "c", title = "聊天", mode = "chat", presetId = BUNDLED_RONG_ID),
            Story(characterId = "c", title = "故事", presetId = BUNDLED_RONG_ID)
        )
        val data = AppData(presets = listOf(defaultPreset().copy(id = BUNDLED_RONG_ID), chat), stories = stories, bundledPresetVersion = 0)
            .withCurrentBundledPreset(TavernPresets.read(asset("assets/presets/rong-rhea-v8.json").readText(), "RONG").copy(id = BUNDLED_RONG_ID), chat)
        assertEquals(CHAT_PRESET_ID, data.stories.first { it.title == "聊天" }.presetId)
        assertEquals(BUNDLED_RONG_ID, data.stories.first { it.title == "故事" }.presetId)
    }

    @Test fun stampedLinesBecomeSeparateBubblesWithStoryTime() {
        val raw = "[18:04] 在。\n[18:05] 刚把水烧上，你到了跟我说一声。"
        val bubbles = ChatBubbles.parse(raw)
        assertEquals(2, bubbles.size)
        assertEquals(listOf("18:04", "18:05"), bubbles.map { it.label })
        assertEquals(listOf("在。", "刚把水烧上，你到了跟我说一声。"), bubbles.map { it.text })
        assertEquals(500, bubbles[1].pauseMs)
        val later = ChatBubbles.parse("[18:04] 在。\n[18:31] 刚忙完。")
        assertEquals(2200, later[1].pauseMs)
        assertEquals(1, ChatBubbles.parse("[18:04] 在。").size)
        val shown = TavernRegex.apply("[18:04] 在。\n[18:05] 刚烧上水。", chatPreset().regexScripts, 2, true)
        assertFalse(shown.contains("18:04")); assertFalse(shown.contains("18:05"))
        assertTrue(shown.contains("在。")); assertTrue(shown.contains("刚烧上水。"))
    }

    @Test fun bubbleCountVariesBetweenOneAndThreePerMessage() {
        val text = "[14:16] 茶还是淡些，我记着。另一条，你想问什么？"
        val counts = (1..8).map { seed -> ChatBubbles.parse(text, splitLongReplies = true, seed = seed).size }
        assertTrue(counts.all { it in 1..3 })
        assertTrue("同一段文本不应固定 2 条：$counts", counts.distinct().size >= 2)
        assertEquals(1, ChatBubbles.parse("[14:16] 嗯，在。", splitLongReplies = true, seed = 7).size)
        assertEquals(1, ChatBubbles.parse(text, splitLongReplies = false, seed = 7).size)
    }

    @Test fun splitIntoDistributesWholeSentencesAndKeepsShortReplies() {
        val text = "我把窗边那张桌子擦了，杯垫也换了新的。你上次说要找的那本诗集，我在二楼靠窗那架找到了。书口有点旧，我用浆糊补了一下。"
        assertEquals(3, ChatBubbles.splitInto(text, 3).size)
        assertEquals(2, ChatBubbles.splitInto(text, 2).size)
        assertEquals(1, ChatBubbles.splitInto(text, 1).size)
        assertTrue(ChatBubbles.splitInto(text, 3).all { it.text.isNotBlank() })
        assertEquals(1, ChatBubbles.splitInto("嗯，在。", 3).size)
    }

    @Test fun numericPauseIsSecondsAndTypingTimeScalesWithLength() {
        val bubbles = ChatBubbles.parse("<msg>等我一下。</msg><pause 2/><msg>好了。</msg>")
        assertEquals(2000, bubbles[1].pauseMs)
        assertTrue(ChatBubbles.typingMs("嗯") in 400..1200)
        assertTrue(ChatBubbles.typingMs("这一句稍微长一些，说起来需要一点时间。") > ChatBubbles.typingMs("嗯"))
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
        assertTrue(main.content.contains("从没见过面"))
        assertTrue(main.content.contains("第一人称"))
        listOf("chat-time", "chat-persona", "chat-mood", "chat-format", "chat-example", "chat-reply").forEach { id -> assertTrue("missing $id", preset.entries.any { it.id == id }) }
        assertTrue(preset.entries.first { it.id == "chat-format" }.content.contains("[10-16 21:06]"))
        assertTrue(preset.entries.first { it.id == "chat-mood" }.content.contains("4–5 条"))
        assertFalse(preset.entries.any { it.id == "dialogueExamples" })
        val regex = preset.regexScripts.first { it.str("id") == "chat-strip-bubble-tags" }
        val timeRegex = preset.regexScripts.first { it.str("id") == "chat-strip-time-prefix" }
        assertEquals("[18:04] 在。\n[18:05] 刚烧上水。".lines().joinToString("\n") { it.substringAfter("] ").trim() }, TavernRegex.apply("[18:04] 在。\n[18:05] 刚烧上水。", listOf(timeRegex), 2, true))
        val source = "<msg>在的。</msg><pause/> 你到了吗？"
        assertEquals("在的。你到了吗？", TavernRegex.apply(source, listOf(regex), 2, true))
        assertEquals(source, TavernRegex.apply(source, listOf(regex), 2, false))
    }

    @Test fun chatPresetPromptCarriesCharacterAndNeverNovelProtocol() {
        val preset = chatPreset()
        val story = Story(characterId = "c", title = "聊天", messages = listOf(Message(role = "user", text = "在吗")))
        val prompt = PromptEngine.build(Character(name = "Mio", description = "书店店主"), Persona(name = "我"), preset, story, Settings(contextChars = 500000), emptyList()).joinToString("\n") { it.content }
        assertTrue(prompt.contains("书店店主"))
        assertTrue(prompt.contains("[10-16 20:12]") || prompt.contains("[10-16 19:40]"))
        assertTrue(prompt.contains("从没见过面"))
        assertTrue(prompt.contains("情绪与条数") || prompt.contains("4–5 条"))
        assertFalse(prompt.contains("{{time}}"))
        assertFalse(prompt.contains("{{lastchat}}"))
    }

    @Test fun characterSystemPromptCannotOverrideChatInstructions() {
        val preset = chatPreset()
        val character = Character(name = "Mio", systemPrompt = "以第三人称叙述，写小说正文。", postHistoryInstructions = "保持小说旁白。")
        val story = Story(characterId = "c", title = "聊天", messages = listOf(Message(role = "user", text = "在吗")))
        val prompt = PromptEngine.build(character, Persona(name = "我"), preset, story, Settings(contextChars = 500000), emptyList()).joinToString("\n") { it.content }
        assertTrue(prompt.contains("从没见过面"))
        assertFalse(prompt.contains("以第三人称叙述"))
        assertFalse(prompt.contains("保持小说旁白"))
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

    @Test fun oldBundledChatPresetIsRefreshedButEditedOneIsKept() {
        val chat = chatPreset().copy(id = CHAT_PRESET_ID)
        val oldMain = "你把 {{char}} 当作正在和你发消息的人，用即时通讯的口吻说话，不是小说旁白。"
        val oldChat = chat.copy(entries = chat.entries.map { if (it.id == "main") it.copy(content = oldMain) else it } + PromptEntry(id = "dialogueExamples", marker = true))
        val refreshed = AppData(presets = listOf(oldChat, defaultPreset()), bundledPresetVersion = 5).withCurrentBundledPreset(TavernPresets.read(asset("assets/presets/rong-rhea-v8.json").readText(), "RONG").copy(id = BUNDLED_RONG_ID), chat)
        val updated = refreshed.presets.first { it.id == CHAT_PRESET_ID }
        assertTrue(updated.entries.first { it.id == "main" }.content.contains("第一人称"))
        assertFalse(updated.entries.any { it.id == "dialogueExamples" })
        val edited = oldChat.copy(entries = oldChat.entries.map { if (it.id == "main") it.copy(content = "我自己改的聊天提示词") else it })
        val kept = AppData(presets = listOf(edited, defaultPreset()), bundledPresetVersion = 5).withCurrentBundledPreset(TavernPresets.read(asset("assets/presets/rong-rhea-v8.json").readText(), "RONG").copy(id = BUNDLED_RONG_ID), chat)
        assertEquals("我自己改的聊天提示词", kept.presets.first { it.id == CHAT_PRESET_ID }.entries.first { it.id == "main" }.content)
    }

    @Test fun bundledUpgradeAddsChatPresetOnceAndKeepsRong() {
        val rong = TavernPresets.read(asset("assets/presets/rong-rhea-v8.json").readText(), "RONG").copy(id = BUNDLED_RONG_ID)
        val chat = chatPreset().copy(id = CHAT_PRESET_ID)
        val data = AppData().withCurrentBundledPreset(rong, chat)
        assertEquals(listOf(BUNDLED_RONG_ID, CHAT_PRESET_ID), data.presets.map { it.id })
        assertEquals(18, data.bundledPresetVersion)
        assertEquals(data, data.withCurrentBundledPreset(rong, chat))
    }
}

























