package room.mios

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test

class CharacterRegexTest {
    private fun rule(raw: String) = codec.parseToJsonElement(raw).jsonObject
    private fun display(text: String, rules: List<JsonObject>, depth: Int = 0) =
        TavernRegex.apply(text, rules, 2, true, depth)

    @Test fun characterRegexRunsAfterPresetRegex() {
        val preset = listOf(rule("""{"findRegex":"/A/g","replaceString":"B","placement":[2],"markdownOnly":true}"""))
        val card = listOf(rule("""{"findRegex":"/B/g","replaceString":"C","placement":[2],"markdownOnly":true}"""))
        val byPreset = display("A", preset)
        assertEquals("C", display(byPreset, card))
    }

    @Test fun displayRespectsEnabledPlacementDepthAndOriginalText() {
        val source = "A"
        val off = listOf(rule("""{"findRegex":"/A/g","replaceString":"B","placement":[2],"markdownOnly":true,"disabled":true}"""))
        assertEquals(source, display(source, off))
        val userOnly = listOf(rule("""{"findRegex":"/A/g","replaceString":"B","placement":[1],"markdownOnly":true}"""))
        assertEquals(source, display(source, userOnly))
        val depthZero = listOf(rule("""{"findRegex":"/A/g","replaceString":"B","placement":[2],"markdownOnly":true,"maxDepth":0}"""))
        assertEquals("B", display(source, depthZero, 0))
        assertEquals("A", display(source, depthZero, 1))
        assertEquals(source, source)
    }

    @Test fun promptOnlyCardRuleDoesNotChangeDisplay() {
        val promptOnly = listOf(rule("""{"findRegex":"/<status>[\\s\\S]*?<\\/status>/g","replaceString":"","placement":[2],"promptOnly":true}"""))
        val text = "正文\n<status>时间：傍晚</status>"
        assertEquals(text, display(text, promptOnly))
        assertEquals("正文\n", TavernRegex.apply(text, promptOnly, 2, false))
    }

    @Test fun ccardV3RoundTripKeepsRegexScriptsAndOtherExtensions() {
        val card = Character(name = "Mio", regexScripts = listOf(
            rule("""{"id":"r1","scriptName":"一","findRegex":"/a/g","replaceString":"b","placement":[2],"markdownOnly":true}"""),
            rule("""{"id":"r2","scriptName":"二","findRegex":"/c/g","replaceString":"d","placement":[1],"promptOnly":true}"""),
        ), cardData = codec.parseToJsonElement("""{"extensions":{"keep":{"n":1}}}""").jsonObject)
        val json = CharacterCards.json(card)
        val data = codec.parseToJsonElement(json).jsonObject.getValue("data").jsonObject
        val extensions = data.getValue("extensions").jsonObject
        assertEquals(2, extensions.getValue("regex_scripts").jsonArray.size)
        assertEquals(1, extensions.getValue("keep").jsonObject.num("n"))
        val restored = CharacterCards.read(json.toByteArray())
        assertEquals(listOf("一", "二"), restored.regexScripts.map { it.str("scriptName") })
        assertEquals("/a/g", restored.regexScripts.first().str("findRegex"))
    }

    @Test fun backupRoundTripKeepsCharacterRegexScripts() {
        val data = AppData(characters = listOf(Character(name = "Mio", regexScripts = listOf(rule("""{"id":"x","scriptName":"备份","findRegex":"/m/g","replaceString":"n","placement":[2],"markdownOnly":true}""")))))
        val restored = codec.decodeFromString<AppData>(codec.encodeToString(data))
        assertEquals("备份", restored.characters.single().regexScripts.single().str("scriptName"))
    }

    @Test fun legacyCharacterJsonWithoutRegexScriptsStillDecodes() {
        val restored = codec.decodeFromString<AppData>("""{"characters":[{"id":"old","name":"Old"}]}""")
        assertTrue(restored.characters.single().regexScripts.isEmpty())
    }

    @Test fun chatCharacterFlagRoundTripsThroughCardAndBackup() {
        val card = Character(name = "聊天卡", chatCharacter = true)
        assertTrue(CharacterCards.read(CharacterCards.json(card).toByteArray()).chatCharacter)
        assertFalse(CharacterCards.read(CharacterCards.json(Character(name = "故事卡")).toByteArray()).chatCharacter)
        val backup = codec.decodeFromString<AppData>(codec.encodeToString(AppData(characters = listOf(card))))
        assertTrue(backup.characters.single().chatCharacter)
        assertFalse(codec.decodeFromString<AppData>("""{"characters":[{"id":"old","name":"Old"}]}""").characters.single().chatCharacter)
    }

    @Test fun bundledMioStatusTagRendersCollapsiblePanel() {
        val mio = sampleData().characters.first { it.id == "mio" }
        assertTrue(mio.regexScripts.size >= 3)
        assertTrue(mio.outputFormat.contains("<status time="))
        val reply = "雨还在下，她把清单推过来。\n<status time=\"秋日傍晚 18:20\" place=\"拾页书店 · 窗边\" event=\"你带着坏伞进门，问起二楼的清单\" affection=\"12\" />"
        val shown = display(reply, mio.regexScripts)
        assertFalse(shown.contains("<status"))
        assertTrue(shown.contains("class=\"mio-status\""))
        assertTrue(shown.contains("好感 12"))
        assertTrue(shown.contains("你带着坏伞进门"))
        assertTrue(shown.contains("\n\n<details"))
        val doc = Jsoup.parse(ReaderDocument.html(shown, ReadingProfile()))
        assertTrue(doc.select("details.mio-status").isNotEmpty())
        assertTrue(doc.select("details.mio-status summary").text().contains("情景"))
        assertTrue(doc.select("style").any { it.data().contains(".mio-status") })
        assertTrue(doc.select("pre > code").isEmpty())
        assertTrue(doc.select("p > details").isEmpty())
    }

    @Test fun characterOutputFormatIsSentToModelEvenWhenPresetOverridesSystemPrompt() {
        val preset = PromptEngine.importPreset("""{"prompts":[{"identifier":"main","content":"预设自己的系统提示","role":"system"},{"identifier":"chatHistory","marker":true}]}""")
        val story = Story(characterId = "c", title = "t", messages = listOf(Message(role = "user", text = "你好")))
        val withFormat = PromptEngine.build(Character(name = "Mio", systemPrompt = "会被预设覆盖", outputFormat = "每轮最后输出 <status time=\"秋日\" place=\"书店\" />"), Persona(name = "你"), preset, story, Settings(contextChars = 500000), emptyList())
        assertTrue(withFormat.any { it.content.contains("<status time=") })
        assertTrue(withFormat.last { it.role == "system" }.content.contains("<status time="))
        val without = PromptEngine.build(Character(name = "Mio", systemPrompt = "会被预设覆盖"), Persona(name = "你"), preset, story, Settings(contextChars = 500000), emptyList())
        assertFalse(without.any { it.content.contains("<status time=") })
    }

    @Test fun statusFenceAndBlockFormsAreAlsoRendered() {
        val mio = sampleData().characters.first { it.id == "mio" }
        val fenced = "正文\n```xml\n<status time=\"深夜\" place=\"柜台旁\" event=\"关灯\" affection=\"20\" />\n```"
        val dashed = display(fenced, mio.regexScripts)
        assertTrue(dashed.contains("class=\"mio-status\"")); assertFalse(dashed.contains("```"))
        val block = "正文\n<status>\n时间：深夜 23:10\n场景：拾页柜台\n事件：她翻过营业牌\n好感：20\n</status>"
        val wrapped = display(block, mio.regexScripts)
        assertTrue(wrapped.contains("ms-pre")); assertTrue(wrapped.contains("她翻过营业牌"))
        assertTrue(Jsoup.parse(ReaderDocument.html(wrapped, ReadingProfile())).select("pre > code").isEmpty())
    }
}
