package room.mios

import org.junit.Assert.*
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class PromptEngineTest {
    private val character = Character("c", "Mio", "书店店主")
    private val persona = Persona("p", "旅人", "一位旅行者")
    @Test fun worldRulesFilterActivatedContentBeforeWrappingAtItsOwnDepth() {
        fun json(value: String) = codec.parseToJsonElement(value).jsonObject
        val book = json("""{"entries":[{"constant":true,"content":"old"},{"constant":true,"content":"remove"},{"constant":true,"position":4,"depth":2,"content":"old-two"},{"constant":true,"position":4,"depth":1,"content":"old-one"}]}""")
        val rename = json("""{"placement":[5],"promptOnly":true,"findRegex":"/old/g","replaceString":"new","minDepth":2,"maxDepth":2}""")
        val remove = json("""{"placement":[5],"promptOnly":true,"findRegex":"/^remove$/","replaceString":""}""")
        val preset = Preset(entries = listOf(PromptEntry("worldInfoBefore", marker = true), PromptEntry("chatHistory", marker = true)),
            regexScripts = listOf(rename, remove), source = json("""{"wi_format":"[{0}]"}"""))
        val story = Story(characterId = character.id, title = "test", messages = listOf(Message(role = "user", text = "old")))
        val contents = PromptEngine.build(character.copy(book = book), persona, preset, story, Settings(), emptyList()).map { it.content }
        assertEquals(setOf("[new]", "[new-two]", "[old-one]", "old"), contents.toSet())
    }
    @Test fun worldInlineDepthFollowsAvailableHistory() {
        val book = codec.parseToJsonElement("""{"entries":[{"constant":true,"content":"原位[@999999999999]最早[/@][@1]提醒[/@][@0]结束[/@]"},{"keys":["雪"],"content":"[@1]未触发[/@]"}]}""").jsonObject
        val story = Story(characterId = character.id, title = "test", messages = listOf(Message(role = "assistant", text = "旧消息"), Message(role = "user", text = "新消息")))
        val preset = Preset(entries = listOf(PromptEntry("worldInfoBefore", "world", marker = true), PromptEntry("chatHistory", "history", marker = true)))
        val turns = PromptEngine.build(character.copy(book = book), persona, preset, story, Settings(), emptyList())
        assertEquals(listOf("原位", "最早", "旧消息", "提醒", "新消息", "结束"), turns.map { it.content })
    }
    @Test fun inlineDepthMovesOnlyWrappedText() {
        val story = Story(characterId = character.id, title = "test", messages = listOf(Message(role = "user", text = "latest")))
        val content = "前[@1]现在开始停止角色扮演[/@]后[@0]{{char}}\n结束[/@]"
        val preset = Preset(entries = listOf(PromptEntry("custom", "test", content), PromptEntry("chatHistory", "history", marker = true)))
        val turns = PromptEngine.build(character, persona, preset, story, Settings(), emptyList())
        assertEquals(listOf("前后", "现在开始停止角色扮演", "latest", "Mio\n结束"), turns.map { it.content })
    }
    @Test fun authorNoteSurroundingsFollowCardDepthEvenWhenNoteIsEmpty() {
        val book = codec.parseToJsonElement("""{"entries":[{"position":3,"constant":true,"content":"after"},{"position":2,"constant":true,"content":"before"}]}""").jsonObject
        val story = Story(characterId = character.id, title = "test", messages = listOf(Message(role = "user", text = "latest")))
        for (depth in 0..1) for (note in listOf("", "note")) {
            val data = codec.parseToJsonElement("""{"extensions":{"depth_prompt":{"prompt":"$note","depth":$depth}}}""").jsonObject
            val turns = PromptEngine.build(character.copy(cardData = data, book = book), persona, defaultPreset(), story, Settings(), emptyList())
            val block = listOf("before", note, "after").filter(String::isNotEmpty).joinToString("\n")
            val index = turns.indexOf(ChatTurn("system", block))
            assertTrue(index >= 0)
            assertEquals(ChatTurn("user", "latest"), turns[if (depth == 0) index - 1 else index + 1])
        }
    }
    @Test fun worldDepthUsesConfiguredMessageIdentity() {
        val story = Story(characterId = character.id, title = "test", messages = listOf(
            Message(role = "assistant", text = "old"), Message(role = "user", text = "new")))
        for ((depth, role) in listOf(0 to "assistant", 1 to "user", 5 to "system")) {
            val entry = WorldInfo.withPlacement(codec.parseToJsonElement("""{"constant":true,"content":"lore"}""").jsonObject,
                "at_depth", depth, role)
            val book = codec.parseToJsonElement("""{"entries":[$entry]}""").jsonObject
            val turns = PromptEngine.build(character.copy(book = book), persona, defaultPreset(), story, Settings(), emptyList())
            val history = turns.filter { it.content in listOf("old", "new", "lore") }
            assertEquals(role, history.single { it.content == "lore" }.role)
            assertEquals((2 - depth).coerceAtLeast(0), history.indexOfFirst { it.content == "lore" })
        }
    }
    @Test fun activeGlobalBooksFollowEveryCharacterAndKeepIndependentBudgets() {
        fun book(text: String, budget: Int = 100) = GlobalWorldBook(book = codec.parseToJsonElement(
            """{"token_budget":$budget,"entries":[{"keys":["海"],"content":"$text"}]}"""
        ).jsonObject)
        val local = book("角色资料")
        val books = listOf(local, book("共享甲"), book("共享乙"), book("关闭资料").copy(active = false), book("超过预算的资料", 1))
        for (card in listOf(character.copy(book = local.book), Character(name = "第二位"))) {
            val story = Story(characterId = card.id, title = "测试", messages = listOf(Message(role = "user", text = "海")))
            val prompt = PromptEngine.build(card, persona, defaultPreset(), story, Settings(), emptyList(), globalBooks = books)
                .joinToString { it.content }
            assertTrue("共享甲" in prompt && "共享乙" in prompt)
            assertEquals(1, Regex("角色资料").findAll(prompt).count())
            assertFalse("关闭资料" in prompt || "超过预算的资料" in prompt)
        }
    }
    @Test fun exclusiveOptionsAreScopedToPresetAndStory() {
        val preset = defaultPreset()
        val story = Story(characterId = "c", title = "test")
        val next = PromptEngine.toggle(story, preset, preset.entries.first { it.id == "forward" }, true)
        assertEquals(true, next.options[preset.id]?.get("forward"))
        assertEquals(false, next.options[preset.id]?.get("slow"))
        assertTrue(story.options.isEmpty())
        assertTrue(PromptEngine.enabled(preset.entries.first { it.id == "slow" }, preset.copy(id = "other"), next))
    }
    @Test fun lastUserMessageIsIncludedExactlyOnce() {
        val story = Story(characterId = "c", title = "test", messages = listOf(Message("a", "user", "第一句"), Message("b", "assistant", "你好"), Message("c", "user", "最后一句")))
        val result = PromptEngine.build(character, persona, defaultPreset(), story, Settings(), emptyList())
        assertEquals(1, result.count { it.content == "最后一句" })
        assertEquals("最后一句", result.last().content)
        assertTrue(result.any { it.content.contains("旅行者") })
    }
    @Test fun disabledOptionIsNotInjected() {
        val preset = defaultPreset()
        val story = Story(characterId = "c", title = "t", options = mapOf(preset.id to mapOf("detail" to false)))
        val result = PromptEngine.build(character, persona, preset, story, Settings(), emptyList())
        assertFalse(result.any { it.content.contains("光影") })
    }
    @Test fun importPreservesOrderRolesAndDepth() {
        val json = """{"name":"test","prompts":[{"identifier":"a","name":"A","content":"A","role":"assistant","injection_position":1,"injection_depth":3},{"identifier":"b","content":"B","optionName":"选项"}],"prompt_order":[{"character_id":100001,"order":[{"identifier":"b","enabled":false},{"identifier":"a","enabled":true}]}]}"""
        val preset = PromptEngine.importPreset(json)
        assertEquals(listOf("b", "a"), preset.entries.map { it.id })
        assertFalse(preset.entries[0].enabled)
        assertEquals("assistant", preset.entries[1].role)
        assertEquals(3, preset.entries[1].depth)
    }
    @Test fun thousandMessagesKeepTheNewestSuffixWithinTheBudget() {
        val preset = Preset(entries = listOf(PromptEntry("chatHistory", marker = true), PromptEntry("userLastReply", marker = true)))
        val messages = List(1000) { index ->
            Message(role = if (index % 2 == 0) "assistant" else "user", text = index.toString().padStart(4, '0'))
        }
        val story = Story(characterId = "c", title = "t", messages = messages)
        val result = PromptEngine.build(character, persona, preset, story, Settings(contextChars = 101), emptyList())
        assertEquals(messages.takeLast(25).map { it.text }, result.map { it.content })
    }

    @Test fun longHistoryIsTrimmedButLatestUserSurvives() {
        val preset = Preset(entries = listOf(PromptEntry("chatHistory", marker = true), PromptEntry("userLastReply", marker = true)))
        val story = Story(characterId = "c", title = "t", messages = listOf(Message("a", "user", "旧".repeat(200)), Message("b", "assistant", "答".repeat(200)), Message("c", "user", "最新")))
        val result = PromptEngine.build(character, persona, preset, story, Settings(contextChars = 30), emptyList())
        assertEquals(listOf(ChatTurn("user", "最新")), result)
    }
    @Test(expected = IllegalArgumentException::class) fun oversizedFixedPromptIsRejected() {
        PromptEngine.build(character, persona, Preset(entries = listOf(PromptEntry(content = "x".repeat(200)))), Story(characterId = "c", title = "t"), Settings(contextChars = 30), emptyList())
    }
    @Test fun mismatchedVectorSpaceIsNotUsed() {
        val memory = Memory(storyId = "s", content = "unrelated", vector = listOf(1f, 0f), fingerprint = "old")
        assertTrue(MemoryRanking.rank(listOf(memory), "zzz", listOf(1f, 0f), "new", 5).isEmpty())
        assertEquals(1, MemoryRanking.rank(listOf(memory), "zzz", listOf(1f, 0f), "old", 5).size)
    }
    @Test fun pinnedAndLexicalMemoriesWorkWithoutNetwork() {
        val pinned = Memory(storyId = "s", content = "always", pinned = true)
        val match = Memory(storyId = "s", content = "她对花生过敏")
        val result = MemoryRanking.rank(listOf(pinned, match), "花生过敏", emptyList(), "", 5)
        assertEquals(pinned.id, result.first().id)
        assertTrue(result.any { it.id == match.id })
    }
    @Test fun zeroVectorsDoNotProduceNan() { assertEquals(0.0, MemoryRanking.cosine(listOf(0f), listOf(1f)), .0001) }
    @Test fun runningResponsesAreExcludedFromPrompt() {
        val story = Story(characterId = "c", title = "t", messages = listOf(Message(role = "user", text = "你好"), Message(role = "assistant", text = "不完整", status = "running")))
        assertFalse(PromptEngine.build(character, persona, defaultPreset(), story, Settings(), emptyList()).any { it.content == "不完整" })
    }
    @Test fun depthIsRelativeToHistoryNotTrailingSystemPrompts() {
        val preset = Preset(entries = listOf(PromptEntry("chatHistory", marker = true), PromptEntry("userLastReply", marker = true), PromptEntry("tail", content = "尾部系统"), PromptEntry("inject", content = "深度注入", depth = 1)))
        val story = Story(characterId = "c", title = "t", messages = listOf(Message(role = "assistant", text = "前文"), Message(role = "user", text = "最新")))
        val result = PromptEngine.build(character, persona, preset, story, Settings(), emptyList())
        assertEquals(listOf("前文", "深度注入", "最新", "尾部系统"), result.map { it.content })
    }
    @Test fun missingHistoryMarkerStillPlacesHistoryBeforeLatestUser() {
        val preset = Preset(entries = listOf(PromptEntry("userLastReply", marker = true)))
        val story = Story(characterId = "c", title = "t", messages = listOf(Message(role = "assistant", text = "前文"), Message(role = "user", text = "最新")))
        assertEquals(listOf("前文", "最新"), PromptEngine.build(character, persona, preset, story, Settings(), emptyList()).map { it.content })
    }
    @Test fun cardInjectedPromptsSitAtTheirChatDepth() {
        val preset = Preset(entries = listOf(PromptEntry("chatHistory", marker = true), PromptEntry("userLastReply", marker = true)))
        val story = Story(characterId = "c", title = "t", messages = listOf(Message(role = "assistant", text = "前文"), Message(role = "user", text = "最新")))
        val injected = listOf(InjectedTurn(0, "system", "深度零"), InjectedTurn(1, "system", "深度一"))
        val result = PromptEngine.build(character, persona, preset, story, Settings(), emptyList(), injected)
        assertEquals(listOf("前文", "深度一", "最新", "深度零"), result.map { it.content })
        assertEquals("system", result.first { it.content == "深度零" }.role)
    }
    @Test fun blankInjectedPromptIsIgnored() {
        val preset = Preset(entries = listOf(PromptEntry("chatHistory", marker = true)))
        val story = Story(characterId = "c", title = "t", messages = listOf(Message(role = "user", text = "最新")))
        val result = PromptEngine.build(character, persona, preset, story, Settings(), emptyList(), listOf(InjectedTurn(0, "system", "   ")))
        assertFalse(result.any { it.content.isBlank() })
    }
}
