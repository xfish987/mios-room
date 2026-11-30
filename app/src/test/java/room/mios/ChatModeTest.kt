package room.mios

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ChatModeTest {
    private fun asset(path: String): File = listOf(File("src/main/$path"), File("app/src/main/$path")).first { it.exists() }
    private fun rong(): Preset = TavernPresets.read(asset("assets/presets/rong-rhea-v8.json").readText(), "RONG").copy(id = BUNDLED_RONG_ID)
    private fun meow(): Preset = TavernPresets.read(asset("assets/presets/meowssiah-2.1.7.json").readText(), "Meowssiah").copy(id = BUNDLED_MEOWSSIAH_ID)
    private fun chatStory(vararg messages: Message) = Story(characterId = "c", title = "聊天", mode = "chat", presetId = BUNDLED_MEOWSSIAH_ID, messages = messages.toList())
    private fun chatOn(): Pair<Preset, Story> {
        val preset = meow()
        val entry = preset.entries.first { it.id == MEOWSSIAH_CHAT_ID }
        return preset to PromptEngine.toggle(chatStory(Message(role = "user", text = "在吗")), preset, entry, true)
    }
    private fun promptOf(preset: Preset, story: Story, character: Character = Character(name = "Mio", description = "书店店主")) =
        PromptEngine.build(character, Persona(name = "我"), preset, story, Settings(contextChars = 500000), emptyList()).joinToString("\n") { it.content }

    @Test fun storyPreviewUsesVisibleHtmlText() {
        val fence = "```"
        val raw = "$fence" + "html\n<!DOCTYPE html><style>p{color:red}</style><p>你好</p><script>run()</script>\n$fence"
        assertEquals("你好", ChatBubbles.preview(raw))
        assertEquals("", ChatBubbles.preview("<script>run()</script>"))
        assertEquals("温度 < 10", ChatBubbles.preview("温度 < 10"))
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

    @Test fun novelOnlyTagsAreDroppedFromBubbles() {
        val raw = "<game>\n[18:04] 在。\n<options>\n<option>走近</option>\n</options>\n<summary>场记：她抬头。</summary>\n<comment>猫猫说晚安</comment>\n[18:06] 你到了说一声。\n</game>"
        val bubbles = ChatBubbles.parse(raw)
        assertEquals(listOf("在。", "你到了说一声。"), bubbles.map { it.text })
        assertFalse(bubbles.any { it.text.contains("走近") || it.text.contains("场记") || it.text.contains("猫猫") })
        assertEquals(listOf("18:04", "18:06"), bubbles.map { it.label })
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

    @Test fun upgradeReplacesLegacyChatPresetAndSwitchesChatSessionsToMeowssiah() {
        val legacy = Preset(id = LEGACY_CHAT_PRESET_ID, name = "细语 · 聊天模式", entries = listOf(PromptEntry("main", content = "旧聊天")))
        val stories = listOf(
            Story(characterId = "c", title = "聊天", mode = "chat", presetId = LEGACY_CHAT_PRESET_ID, bookPresetId = BUNDLED_RONG_ID, options = mapOf(LEGACY_CHAT_PRESET_ID to mapOf("x" to true))),
            Story(characterId = "c", title = "故事", presetId = BUNDLED_RONG_ID, options = mapOf(BUNDLED_MEOWSSIAH_ID to mapOf(MEOWSSIAH_CHAT_ID to true, "keep" to true))),
        )
        val data = AppData(presets = listOf(rong(), legacy), stories = stories, bundledPresetVersion = 18).withCurrentBundledPreset(rong(), meow())
        assertEquals(listOf(BUNDLED_RONG_ID, BUNDLED_MEOWSSIAH_ID), data.presets.map { it.id })
        val chat = data.stories.first { it.title == "聊天" }
        assertEquals(BUNDLED_MEOWSSIAH_ID, chat.presetId)
        assertEquals(true, chat.options[BUNDLED_MEOWSSIAH_ID]?.get(MEOWSSIAH_CHAT_ID))
        assertFalse(chat.options.containsKey(LEGACY_CHAT_PRESET_ID))
        val book = data.stories.first { it.title == "故事" }
        assertEquals(BUNDLED_RONG_ID, book.presetId)
        assertEquals(mapOf(MEOWSSIAH_CHAT_ID to false, "keep" to true), book.options[BUNDLED_MEOWSSIAH_ID])
    }

    @Test fun optionsHelpersKeepChatFormatScopedToChatSessions() {
        val inherited = mapOf(
            BUNDLED_MEOWSSIAH_ID to mapOf(MEOWSSIAH_CHAT_ID to false, "keep" to true),
            LEGACY_CHAT_PRESET_ID to mapOf("x" to true),
        )
        val chat = inherited.withChatMode(BUNDLED_MEOWSSIAH_ID)
        assertEquals(true, chat[BUNDLED_MEOWSSIAH_ID]?.get(MEOWSSIAH_CHAT_ID))
        assertEquals(true, chat[BUNDLED_MEOWSSIAH_ID]?.get("keep"))
        assertFalse(chat.containsKey(LEGACY_CHAT_PRESET_ID))
        val book = inherited.withoutChatMode()
        assertEquals(false, book.getValue(BUNDLED_MEOWSSIAH_ID)[MEOWSSIAH_CHAT_ID])
        assertEquals(true, book[BUNDLED_MEOWSSIAH_ID]?.get("keep"))
        assertFalse(book.containsKey(LEGACY_CHAT_PRESET_ID))
    }

    @Test fun newSessionsPickTheRightPresetOnEachSide() {
        val data = AppData(presets = listOf(rong(), meow()))
        assertEquals(BUNDLED_MEOWSSIAH_ID, data.chatStoryPresetId())
        assertEquals(BUNDLED_RONG_ID, data.bookStoryPresetId(null))
        assertEquals(BUNDLED_RONG_ID, data.bookStoryPresetId(Story(characterId = "c", title = "聊天", mode = "chat", presetId = BUNDLED_MEOWSSIAH_ID, bookPresetId = BUNDLED_RONG_ID)))
        assertEquals(BUNDLED_RONG_ID, data.bookStoryPresetId(Story(characterId = "c", title = "聊天", mode = "chat", presetId = BUNDLED_MEOWSSIAH_ID)))
        assertEquals(BUNDLED_RONG_ID, data.bookStoryPresetId(Story(characterId = "c", title = "故事", presetId = BUNDLED_RONG_ID)))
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
    }

    @Test fun stampOnItsOwnLineJoinsTheFollowingMessage() {
        val raw = "[11-26 02:31]\n还在，二楼理书。你过来吧，门没锁。"
        val bubbles = ChatBubbles.parse(raw)
        assertEquals(1, bubbles.size)
        assertEquals("还在，二楼理书。你过来吧，门没锁。", bubbles.single().text)
        assertEquals("02:31", bubbles.single().label)
        val multi = "[11-26 02:31]\n在。\n[11-26 02:33]\n你到了说一声。"
        val rows = ChatBubbles.parse(multi)
        assertEquals(listOf("在。", "你到了说一声。"), rows.map { it.text })
        assertEquals(listOf("02:31", "02:33"), rows.map { it.label })
        assertEquals("还在，二楼理书。你过来吧，门没锁。", ChatBubbles.preview(raw))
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

    @Test fun bundledPresetCarriesOriginalOptionsAndBothNewEntries() {
        val preset = meow()
        assertEquals("小猫之神 · Meowssiah 2.1.7", preset.name)
        val entries = preset.entries
        listOf("personaDescription", "worldInfoBefore", "charDescription", "charPersonality", "scenario", "worldInfoAfter", "dialogueExamples", "chatHistory").forEach { id ->
            assertEquals("marker $id", 1, entries.count { it.id == id && it.marker })
        }
        assertFalse(entries.first { it.id == "meow-attribution" }.enabled)
        listOf("角色控制", "涩涩控制", "涩涩风格", "主文风选择", "文风细节", "额外设定", "多视角模式", "输出格式模块", "聊天模式").forEach { group ->
            assertTrue("missing group $group", entries.any { PromptEngine.isOption(it) && it.group == group })
        }
        assertTrue(entries.any { it.id == "meow-nsfw-normal" && it.exclusive })
        assertTrue(entries.any { it.id == "meow-style-main" && it.exclusive })
        assertTrue(entries.any { it.id == "meow-retell-on" && it.exclusive })

        val chat = entries.first { it.id == MEOWSSIAH_CHAT_ID }
        assertEquals("聊天模式", chat.optionName)
        assertEquals("聊天模式", chat.group)
        assertFalse(chat.exclusive)
        assertFalse(chat.enabled)
        assertEquals(0, chat.depth)
        assertEquals(entries.lastIndex, entries.indexOfFirst { it.id == MEOWSSIAH_CHAT_ID })
        assertTrue(chat.content.contains("[MM-DD HH:MM]"))
        assertTrue(chat.content.contains("社交网络"))
        assertTrue(chat.content.contains("1 到 5 条"))

        val jinjiang = entries.first { it.id == MEOWSSIAH_JINJIANG_ID }
        assertEquals("古风写作模式", jinjiang.optionName)
        assertEquals("主文风选择", jinjiang.group)
        assertTrue(jinjiang.exclusive)
        assertFalse(jinjiang.enabled)
        assertTrue(jinjiang.content.contains("晋江古风"))
        assertFalse(jinjiang.content.contains("{{setvar"))
        assertTrue(entries.indexOf(jinjiang) < entries.indexOfFirst { it.id == "meow-history-review" })

        entries.forEach {
            assertFalse("${it.id} still has catgodml", it.content.contains("catgodml"))
            assertFalse("${it.id} still has comments", it.content.contains("{{//"))
        }
    }

    @Test fun chatOptionSwitchesPromptBetweenChatAndNovelModules() {
        val (preset, story) = chatOn()
        val chat = promptOf(preset, story)
        assertTrue(chat.contains("社交网络上互相发私信"))
        assertTrue(chat.contains("书店店主"))
        assertTrue(chat.contains("在吗"))
        assertTrue(chat.contains("[MM-DD HH:MM]"))
        assertTrue(chat.contains("认识的第 1 天") || chat.contains("认识的第 2 天"))
        assertFalse(chat.contains("{{date}}"))
        assertFalse(chat.contains("{{chat_day}}"))
        assertFalse(chat.contains("正文要用<game>"))
        assertFalse(chat.contains("要写够1000字"))
        assertFalse(chat.contains("高密度剧本场记状态卡"))
        assertFalse(chat.contains("如同电影运镜"))

        val novel = promptOf(preset, chatStory(Message(role = "user", text = "在吗")))
        assertTrue(novel.contains("正文要用<game>"))
        assertTrue(novel.contains("要写够1000字"))
        assertTrue(novel.contains("高密度剧本场记状态卡"))
        assertFalse(novel.contains("社交网络上互相发私信"))

        val jinjiang = preset.entries.first { it.id == MEOWSSIAH_JINJIANG_ID }
        val chatWithJinjiang = PromptEngine.toggle(story, preset, jinjiang, true)
        assertFalse(promptOf(preset, chatWithJinjiang).contains("晋江古风"))
    }

    @Test fun uncheckingChatOptionReturnsToPresetOriginalState() {
        val preset = meow()
        val entry = preset.entries.first { it.id == MEOWSSIAH_CHAT_ID }
        val story = PromptEngine.toggle(chatStory(Message(role = "user", text = "在吗")), preset, entry, true)
        assertTrue(PromptEngine.chatMode(preset, story))
        val off = PromptEngine.toggle(story, preset, entry, false)
        assertFalse(PromptEngine.chatMode(preset, off))
        assertTrue(promptOf(preset, off).contains("正文要用<game>"))
    }

    @Test fun chatFormatEntryIsTheLastInstruction() {
        val (preset, story) = chatOn()
        val result = PromptEngine.build(Character(name = "Mio", description = "书店店主"), Persona(name = "我"), preset, story, Settings(contextChars = 500000), emptyList())
        assertTrue(result.last().content.contains("社交网络上互相发私信"))
        assertTrue(result.last().content.contains("[MM-DD HH:MM]"))
    }

    @Test fun readingModeIgnoresChatEntryEvenIfItIsEnabledByDefault() {
        val base = meow()
        val preset = base.copy(entries = base.entries.map { if (it.id == MEOWSSIAH_CHAT_ID) it.copy(enabled = true) else it })
        val story = Story(characterId = "c", title = "阅读", mode = "book", messages = listOf(Message(role = "user", text = "在吗")))
        assertFalse(PromptEngine.chatMode(preset, story))
        val prompt = promptOf(preset, story)
        assertFalse(prompt.contains("社交网络上互相发私信"))
        assertTrue(prompt.contains("正文要用<game>"))
    }

    @Test fun chatOffKeepsNovelBlocksInsideTheBubble() {
        val raw = "[18:04] 她抬头。\n<summary>场记：她把书合上。</summary>\n<options><option>走近</option></options>\n<comment>猫猫说晚安</comment>"
        val bubbles = ChatBubbles.parse(raw, dropNovelBlocks = false)
        assertEquals(1, bubbles.size)
        assertTrue(bubbles.single().text.contains("她把书合上"))
        assertTrue(bubbles.single().text.contains("走近"))
        assertTrue(bubbles.single().text.contains("猫猫说晚安"))
        assertFalse(bubbles.single().text.contains("<summary>"))
    }

    @Test fun unfinishedNovelBlockDoesNotFlashWhileStreaming() {
        val partial = "[18:04] 在。\n<summary>场记：她刚"
        val bubbles = ChatBubbles.parse(partial, streaming = true)
        assertEquals(listOf("在。"), bubbles.map { it.text })
        assertFalse(bubbles.any { it.text.contains("场记") })
    }

    @Test fun thinkBlockIsRemovedInChatMode() {
        val raw = "[18:04] 在。\n<think>她其实很高兴。</think>\n[18:05] 你到了说一声。"
        val bubbles = ChatBubbles.parse(raw)
        assertEquals(listOf("在。", "你到了说一声。"), bubbles.map { it.text })
        assertFalse(bubbles.any { it.text.contains("高兴") })
    }

    @Test fun characterSystemPromptAndOutputFormatStayOutOfChatMode() {
        val character = Character(name = "Mio", description = "书店店主", systemPrompt = "以第三人称叙述，写小说正文。", postHistoryInstructions = "保持小说旁白。", outputFormat = "必须输出<status time=\"傍晚\" place=\"书店\" event=\"抬头\" affection=\"10\" />")
        val (preset, story) = chatOn()
        val chat = promptOf(preset, story, character)
        assertFalse(chat.contains("以第三人称叙述"))
        assertFalse(chat.contains("保持小说旁白"))
        assertFalse(chat.contains("必须输出<status"))
        val novel = promptOf(preset, chatStory(Message(role = "user", text = "在吗")), character)
        assertTrue(novel.contains("必须输出<status"))
        assertFalse(novel.contains("以第三人称叙述"))
    }

    @Test fun chatHistoryCarriesDatesToTheModel() {
        val preset = meow()
        val entry = preset.entries.first { it.id == MEOWSSIAH_CHAT_ID }
        val story = PromptEngine.toggle(chatStory(Message(role = "user", text = "[18:04] 在。", time = System.currentTimeMillis())), preset, entry, true)
        val prompt = promptOf(preset, story)
        assertTrue(prompt, Regex("\\[\\d{2}-\\d{2} 18:04] 在。").containsMatchIn(prompt))
    }

    @Test fun bundledUpgradeAddsMeowssiahOnceAndKeepsRong() {
        val first = AppData().withCurrentBundledPreset(rong(), meow())
        assertEquals(listOf(BUNDLED_RONG_ID, BUNDLED_MEOWSSIAH_ID), first.presets.map { it.id })
        assertEquals(30, first.bundledPresetVersion)
        assertEquals(first, first.withCurrentBundledPreset(rong(), meow()))
    }

    @Test fun storyModeDefaultsToBookAndSurvivesCodec() {
        val legacy = codec.decodeFromString<Story>("""{"characterId":"c","title":"旧故事"}""")
        assertEquals("book", legacy.mode)
        val chat = Story(characterId = "c", title = "聊天", mode = "chat")
        assertEquals("chat", codec.decodeFromString<Story>(codec.encodeToString(Story.serializer(), chat)).mode)
    }
}
