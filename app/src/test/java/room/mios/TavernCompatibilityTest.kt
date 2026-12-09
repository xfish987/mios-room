package room.mios

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class TavernCompatibilityTest {
    @Test fun automaticBudgetTracksAllEnabledContent() {
        val entry = buildJsonObject { put("content", "字".repeat(1600)); put("constant", true) }
        fun book(rows: List<JsonObject>) = buildJsonObject { put("entries", JsonArray(rows)) }
        val five = List(5) { entry }
        assertEquals(8000, WorldInfo.tokenBudget(book(five)))
        val four = five.drop(1) + entry.changed("enabled" to JsonPrimitive(false))
        assertEquals(6400, WorldInfo.tokenBudget(book(four)))
        assertEquals(5, WorldInfo.activated(book(five), Story(characterId = "c", title = "")).size)
    }
    @Test fun missingBookSettingsScaleIndependentlyOnImport() {
        fun imported(count: Int): JsonObject {
            val entry = """{"keys":["关键词"],"content":"${"字".repeat(512)}"}"""
            return CharacterCards.read("""{"name":"测试","character_book":{"entries":[${List(count) { entry }.joinToString(",")}]}}""".toByteArray()).book
        }
        val small = imported(1)
        val large = imported(100)
        assertTrue(WorldInfo.scanDepth(large) > WorldInfo.scanDepth(small))
        assertTrue(WorldInfo.tokenBudget(large) > WorldInfo.tokenBudget(small))
        val custom = large.changed("token_budget" to JsonPrimitive(2048))
        assertEquals(2048, WorldInfo.tokenBudget(custom))
        assertEquals(WorldInfo.scanDepth(large), WorldInfo.scanDepth(custom))
    }
    @Test fun importedBookUsesEmbeddedSettingsAndEntryOverrides() {
        val card = CharacterCards.read("""{"name":"测试","character_book":{"extensions":{"scanDepth":1,"tokenBudget":2},"entries":[
            {"keys":["旧"],"content":"lost","order":5},
            {"keys":["旧"],"content":"ok","order":2,"extensions":{"scanDepth":2,"position":4,"depth":7}},
            {"constant":true,"content":"oversized content","order":1},
            {"constant":true,"content":"yes","order":3}]}}""".toByteArray())
        val story = Story(characterId = card.id, title = "测试", messages = listOf(
            Message(role = "user", text = "旧"), Message(role = "assistant", text = "新")))
        val active = WorldInfo.activated(card, story)
        assertEquals(listOf("ok", "yes"), active.map { it.str("content") })
        assertEquals("at_depth", WorldInfo.position(active.first()))
        assertEquals(7, WorldInfo.depth(active.first()))
        assertEquals(card.book, CharacterCards.cardData(card)["character_book"])
    }
    @Test fun portablePresetRestoresEffectiveOptionsRegexAndSource() {
        val entry = PromptEntry(content = "正文", optionName = "语气", group = "风格", exclusive = true)
        val preset = Preset(entries = listOf(entry), regexScripts = listOf(buildJsonObject { put("disabled", true) }),
            source = buildJsonObject { put("temperature", 0.8) })
        val restored = PromptEngine.importPreset(TavernPresets.portable(preset, mapOf(entry.id to false)))
        assertEquals(preset.copy(entries = listOf(entry.copy(enabled = false))), restored)
    }

    @Test fun continueConversationSelectsLastOpenedSessionWithinCharacter() {
        val a = Story(id = "a", characterId = "c", title = "one", updated = 10, lastOpened = 100)
        val b = Story(id = "b", characterId = "c", title = "two", updated = 50)
        val other = Story(characterId = "other", title = "other", updated = 999)
        val d = AppData(stories = listOf(a, b, other))
        assertEquals("a", d.latestStory("c")?.id)
        assertNull(d.latestStory("new-character"))
    }
    @Test fun channelsKeepIndependentModelsParametersAndChoices() {
        val a = AiChannel(id = "a", model = "model-a", temperature = .3, models = listOf("model-a"))
        val b = AiChannel(id = "b", baseUrl = "https://custom.invalid/v1", model = "model-b", temperature = 1.2, maxTokens = 8000)
        val settings = codec.decodeFromString<Settings>(codec.encodeToString(Settings.serializer(), Settings(channels = listOf(a, b))))
        val switched = settings.withChannel(b).withChannel(a)
        assertEquals("a", switched.activeChannelId); assertEquals(.3, switched.temperature, .0001); assertEquals(4096, switched.maxTokens)
        assertEquals("model-a", switched.model); assertEquals(listOf("model-a"), switched.channels.first().models)
        assertEquals("model-b", settings.withChannel(b).model); assertEquals(8000, settings.withChannel(b).maxTokens)
    }
    private fun asset(path: String): File = listOf(File("src/main/$path"), File("app/src/main/$path")).first { it.exists() }
    private fun rong() = TavernPresets.read(asset("assets/presets/rong-rhea-v8.json").readText(), "RONG V8")
    @Test fun suppliedPresetRetainsAllPromptsRegexAndExtensionsOnExport() {
        val preset = rong()
        assertEquals(77, preset.entries.size); assertEquals(9, preset.regexScripts.size)
        val novel = preset.entries.first { it.id == NOVEL_MODE_ID }
        assertEquals("小说模式", novel.optionName)
        assertFalse(novel.enabled)
        assertTrue(novel.content.contains("## 小说演绎模式"))
        val scene = preset.entries.first { it.id == SCENE_INFO_ID }
        assertEquals("时间地点", scene.optionName)
        assertTrue(scene.content.contains("<story_scene>"))
        val again = TavernPresets.read(TavernPresets.json(preset))
        assertEquals(preset.entries.map { it.id }, again.entries.map { it.id })
        assertEquals(preset.regexScripts, again.regexScripts)
        assertEquals(preset.source["extensions"]!!.jsonObject["tavern_helper"], again.source["extensions"]!!.jsonObject["tavern_helper"])
        assertTrue(preset.entries.count(PromptEngine::isOption) > 30)
    }
    @Test fun nestedVariablesCommentsAndAppendResolveInOrder() {
        val macros = TavernMacros(mapOf("user" to "旅人"))
        assertEquals("你好旅人！", macros.expand("{{setvar::greet::你好{{user}}}}{{addvar::greet::！}}{{// comment {{user}} }}{{getvar::greet}}"))
        assertEquals("", macros.expand("{{getvar::missing}}"))
    }
    @Test fun suppliedPresetBuildsWithoutLeakingVariableMacros() {
        val p = rong()
        val turns = PromptEngine.build(Character(name = "Mio", description = "店主", personality = "温柔"), Persona(name = "旅人"), p, Story(characterId = "c", title = "t", messages = listOf(Message(role = "user", text = "你好"))), Settings(contextChars = 500000), emptyList())
        val text = turns.joinToString("\n") { it.content }
        assertFalse(text.contains("{{setvar::")); assertFalse(text.contains("{{addvar::")); assertFalse(text.contains("{{getvar::")); assertFalse(text.contains("{{压缩相邻消息"))
        // This preset intentionally references lastUserMessage again in its writing-mode prompt.
        assertTrue(text.contains("店主")); assertEquals(2, turns.filter { it.role == "user" }.sumOf { Regex("你好").findAll(it.content).count() })
        assertFalse(text.contains("{{"))
    }
    @Test fun primaryStyleIsExclusiveButAdditiveStyleRemainsIndependent() {
        val p = rong(); val main = p.entries.first { it.id == CLASSICAL_STYLE_ID }
        val add = p.entries.first { it.name.contains("自訂文風") }
        assertTrue(main.exclusive); assertFalse(add.exclusive)
        val story = PromptEngine.toggle(Story(characterId = "c", title = "t"), p, main, true)
        assertTrue(PromptEngine.enabled(main, p, story))
        assertFalse(PromptEngine.enabled(p.entries.first { it.id == JINJIANG_STYLE_ID }, p, story))
    }
    @Test fun characterJsonAndPngRoundTripPreserveWorldBookUnknownFieldsAndAvatar() {
        val raw = """{"spec":"chara_card_v3","spec_version":"3.0","data":{"name":"测试角色","description":"描述","personality":"性格","scenario":"背景","first_mes":"开场","mes_example":"<START>\n{{char}}: 你好","system_prompt":"系统","post_history_instructions":"后置","creator_notes":"备注","alternate_greetings":["另一个开场"],"group_only_greetings":["群组"],"extensions":{"custom":{"x":42}},"character_book":{"name":"世界","entries":[{"id":1,"keys":["书店"],"content":"书店 lore","enabled":true}]}}}"""
        val c = CharacterCards.read(raw.toByteArray())
        val png = CharacterCards.png(c, asset("res/drawable-nodpi/app_icon.png").readBytes())
        val restored = CharacterCards.read(png)
        assertEquals(c.name, restored.name); assertEquals(c.book, restored.book)
        assertEquals(c.cardData["extensions"]!!.jsonObject["custom"], restored.cardData["extensions"]!!.jsonObject["custom"])
        assertTrue(restored.cardData["extensions"]!!.jsonObject["regex_scripts"] is kotlinx.serialization.json.JsonArray)
        assertEquals(c.cardData["group_only_greetings"], restored.cardData["group_only_greetings"])
        assertTrue(restored.avatarPng.isNotBlank())
        assertEquals("chara_card_v3", codec.parseToJsonElement(CharacterCards.json(restored)).jsonObject.str("spec"))
    }
    @Test fun corruptPngIsRejected() {
        val png = asset("res/drawable-nodpi/app_icon.png").readBytes(); png[40] = (png[40].toInt() xor 1).toByte()
        assertTrue(runCatching { CharacterCards.read(png) }.isFailure)
    }
    private fun rule(raw: String) = codec.parseToJsonElement(raw).jsonObject
    @Test fun regexRespectsDisplayPromptPlacementDepthAndCaptures() {
        val r = rule("""{"findRegex":"/(cat)/gi","replaceString":"[$1]{{match}}","placement":[2],"markdownOnly":true,"minDepth":0,"maxDepth":1}""")
        assertEquals("[Cat]Cat [cat]cat", TavernRegex.apply("Cat cat", listOf(r), 2, true))
        assertEquals("Cat", TavernRegex.apply("Cat", listOf(r), 2, false))
        assertEquals("Cat", TavernRegex.apply("Cat", listOf(r), 1, true))
        assertEquals("Cat", TavernRegex.apply("Cat", listOf(r), 2, true, 2))
    }
    @Test fun suppliedRegexHidesThinkAndUsesNativeStatusInsteadOfScripts() {
        val p = rong()
        assertTrue(p.regexScripts.all { TavernRegex.error(it) == null })
        val source = "<think>secret</think><story_body>正文</story_body><story_scene><date>秋日</date><time>午后</time><location>书店</location></story_scene>"
        val display = TavernRegex.apply(source, p.regexScripts, 2, true)
        val prompt = TavernRegex.apply(source, p.regexScripts, 2, false)
        assertFalse(display.contains("secret")); assertTrue(display.contains("正文")); assertTrue(display.contains("秋日")); assertFalse(display.contains("<script")); assertFalse(prompt.contains("secret"))
    }
    @Test fun worldInfoActivatesKeywordsConstantAndRecursionWithoutCrossStoryState() {
        val book = rule("""{"recursive_scanning":true,"entries":[{"keys":["书店"],"content":"钥匙","enabled":true},{"keys":["钥匙"],"content":"地下室","enabled":true},{"keys":[],"constant":true,"content":"常驻","enabled":true},{"constant":true,"content":"禁用","enabled":false}]}""")
        val c = Character(book = book)
        val story = Story(characterId = c.id, title = "t", messages = listOf(Message(role = "user", text = "走进书店")))
        assertEquals(setOf("钥匙", "地下室", "常驻"), WorldInfo.activated(c, story).map { it.str("content") }.toSet())
        assertEquals(listOf("常驻"), WorldInfo.activated(c, story.copy(messages = emptyList())).map { it.str("content") })
    }
    @Test fun stHistoryMarkerKeepsLatestUserAtItsSpecifiedPosition() {
        val p = TavernPresets.read("""{"prompts":[{"identifier":"chatHistory","marker":true},{"identifier":"tail","content":"固定后置"}]}""")
        val turns = PromptEngine.build(Character(), Persona(), p, Story(characterId = "c", title = "t", messages = listOf(Message(role = "user", text = "最新"))), Settings(), emptyList())
        assertEquals(listOf("最新", "固定后置"), turns.map { it.content })
    }
    @Test fun disabledStHistoryDoesNotReappearAsFallback() {
        val p = TavernPresets.read("""{"prompts":[{"identifier":"chatHistory","marker":true,"enabled":false},{"identifier":"tail","content":"固定"}]}""")
        val turns = PromptEngine.build(Character(), Persona(), p, Story(characterId = "c", title = "t", messages = listOf(Message(role = "user", text = "最新"))), Settings(), emptyList())
        assertEquals(listOf("固定"), turns.map { it.content })
    }
    @Test fun characterPromptOverridesAndFormatTemplatesMatchTheirSlots() {
        val p = TavernPresets.read("""{"personality_format":"性格：{{personality}}","scenario_format":"场景：{{scenario}}","prompts":[{"identifier":"main","content":"原始"},{"identifier":"charPersonality","marker":true},{"identifier":"scenario","marker":true},{"identifier":"jailbreak","content":"后置原始"}]}""")
        val c = Character(personality = "沉静", scenario = "书店", systemPrompt = "角色系统 {{original}}", postHistoryInstructions = "角色后置 {{original}}")
        val result = PromptEngine.build(c, Persona(), p, Story(characterId = c.id, title = "t"), Settings(), emptyList())
        assertEquals(listOf("角色系统 原始", "性格：沉静", "场景：书店", "角色后置 后置原始"), result.map { it.content })
    }
    @Test fun exampleDialogueUsesUserAndAssistantRoles() {
        val c = Character(name = "Mio", examples = "<START>\n{{user}}: 你好\n{{char}}: 欢迎")
        val p = Preset(entries = listOf(PromptEntry("dialogueExamples", marker = true)))
        assertEquals(listOf(ChatTurn("user", "你好"), ChatTurn("assistant", "欢迎")), PromptEngine.build(c, Persona(name = "旅人"), p, Story(characterId = c.id, title = "t"), Settings(), emptyList()))
    }
    @Test fun squashSystemMessagesDoesNotMergeSeparateUserPrompts() {
        val p = TavernPresets.read("""{"squash_system_messages":true,"prompts":[{"identifier":"a","content":"one","role":"user"},{"identifier":"b","content":"two","role":"user"}]}""")
        val result = PromptEngine.build(Character(), Persona(), p, Story(characterId = "c", title = "t"), Settings(), emptyList())
        assertEquals(listOf(ChatTurn("user", "one"), ChatTurn("user", "two")), result)
    }
}

