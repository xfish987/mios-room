package room.mios

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class BundledPresetsTest {
    private fun bundled(): Preset {
        val file = listOf(File("src/main/assets/presets/rong-rhea-v8.json"), File("app/src/main/assets/presets/rong-rhea-v8.json")).first { it.exists() }
        return TavernPresets.read(file.readText()).copy(id = BUNDLED_RONG_ID)
    }
    private fun meow(): Preset {
        val file = listOf(File("src/main/assets/presets/meowssiah-2.1.7.json"), File("app/src/main/assets/presets/meowssiah-2.1.7.json")).first { it.exists() }
        return TavernPresets.read(file.readText()).copy(id = BUNDLED_MEOWSSIAH_ID)
    }

    @Test fun freshInstallContainsRongThenMeowssiahAndClassicalImmediatelyAfterTwentiethEntry() {
        val data = sampleData().withCurrentBundledPreset(bundled(), meow())
        assertEquals(listOf(BUNDLED_RONG_ID, BUNDLED_MEOWSSIAH_ID), data.presets.map { it.id })
        val entries = data.presets.first().entries
        assertEquals(RONG_STYLE_ID, entries[19].id)
        assertEquals(CLASSICAL_STYLE_ID, entries[20].id)
        assertEquals("古风文风", entries[20].optionName)
        assertFalse(entries[20].enabled)
        assertEquals(BUNDLED_RONG_ID, data.stories.single().presetId)
    }

    @Test fun upgradeKeepsEditedRongImportedPresetsAndStoryMessages() {
        val initial = bundled()
        val edited = initial.copy(name = "我的 RONG", entries = initial.entries.filterNot { it.id == CLASSICAL_STYLE_ID }.map { if (it.id == RONG_STYLE_ID) it.copy(content = "用户修改过的文风") else it })
        val imported = Preset(id = "imported", name = "我的其他预设")
        val story = Story(characterId = "mio", title = "保留历史", presetId = "gentle", messages = listOf(Message(role = "user", text = "旧消息")), options = mapOf("gentle" to mapOf("detail" to true), BUNDLED_RONG_ID to mapOf(RONG_STYLE_ID to true)))
        val data = AppData(presets = listOf(defaultPreset(), edited, imported), stories = listOf(story), bundledPresetVersion = 1).withCurrentBundledPreset(initial)
        assertEquals(edited.name, data.presets.first().name)
        assertEquals("用户修改过的文风", data.presets.first().entries.first { it.id == RONG_STYLE_ID }.content)
        assertEquals(imported, data.presets.last())
        assertEquals(story.messages, data.stories.single().messages)
        assertFalse(data.stories.single().options.containsKey("gentle"))
        assertEquals(mapOf(RONG_STYLE_ID to true), data.stories.single().options[BUNDLED_RONG_ID])
        assertEquals(data, data.withCurrentBundledPreset(initial))
    }

    @Test fun bundledPresetExposesNovelModeAndSceneToggles() {
        val preset = bundled()
        val entries = preset.entries
        val novel = entries.first { it.id == NOVEL_MODE_ID }
        assertEquals("小说模式", novel.optionName)
        assertEquals("叙事模式", novel.group)
        assertFalse(novel.enabled)
        assertTrue(PromptEngine.isOption(novel))
        val prefill = entries.indexOfFirst { it.id == "v8-kimi-partial-prefill-20260728" }
        assertTrue(prefill > 0)
        assertEquals(prefill - 1, entries.indexOfFirst { it.id == NOVEL_MODE_ID })
        val scene = entries.first { it.id == SCENE_INFO_ID }
        assertEquals("时间地点", scene.optionName)
        assertTrue(scene.enabled)
        assertTrue(PromptEngine.isOption(scene))
        assertTrue(preset.regexScripts.any { it.str("id") == "mio-novel-plan-hide" })
    }

    @Test fun novelModeToggleInjectsPromptAndSceneToggleRemovesSceneProtocol() {
        val preset = bundled()
        val novel = preset.entries.first { it.id == NOVEL_MODE_ID }
        val scene = preset.entries.first { it.id == SCENE_INFO_ID }
        val base = Story(characterId = "mio", title = "小说", messages = listOf(Message(role = "user", text = "她推开门。")))

        val off = PromptEngine.build(Character(name = "Mio"), Persona(name = "旅人"), preset, base, Settings(contextChars = 500000), emptyList()).joinToString("\n") { it.content }
        assertFalse(off.contains("你是一名小说作者"))
        assertTrue(off.contains("【故事場景信息协议】"))

        val novelStory = PromptEngine.toggle(base, preset, novel, true)
        val on = PromptEngine.build(Character(name = "Mio"), Persona(name = "旅人"), preset, novelStory, Settings(contextChars = 500000), emptyList()).joinToString("\n") { it.content }
        assertTrue(on.contains("你是一名小说作者"))
        assertTrue(on.contains("<plan>"))

        val noScene = PromptEngine.toggle(novelStory, preset, scene, false)
        val without = PromptEngine.build(Character(name = "Mio"), Persona(name = "旅人"), preset, noScene, Settings(contextChars = 500000), emptyList()).joinToString("\n") { it.content }
        assertFalse(without.contains("【故事場景信息协议】"))
        assertFalse(without.contains("STORY_SCENE_INFO"))
    }

    @Test fun planTagIsHiddenOnDisplayOnly() {
        val preset = bundled()
        val rule = preset.regexScripts.first { it.str("id") == "mio-novel-plan-hide" }
        val source = "<plan>边界：进门；纵深：茶香；节奏：慢</plan>\n\n她把伞靠在门边。"
        assertEquals("她把伞靠在门边。", TavernRegex.apply(source, listOf(rule), 2, true).trim())
        assertEquals(source, TavernRegex.apply(source, listOf(rule), 2, false))
    }

    @Test fun upgradeAddsNovelModeAndSceneOptionWithoutTouchingEdits() {
        val bundled = bundled()
        val stored = bundled.copy(
            name = "我的 RONG",
            entries = bundled.entries.filterNot { it.id == NOVEL_MODE_ID }.map {
                if (it.id == SCENE_INFO_ID) it.copy(optionName = "", group = "") else if (it.id == RONG_STYLE_ID) it.copy(content = "用户改过的文风") else it
            },
            regexScripts = bundled.regexScripts.filterNot { it.str("id") == "mio-novel-plan-hide" },
        )
        val story = Story(characterId = "mio", title = "旧故事", messages = listOf(Message(role = "user", text = "旧消息")), options = mapOf(BUNDLED_RONG_ID to mapOf(RONG_STYLE_ID to true)))
        val data = AppData(presets = listOf(stored), stories = listOf(story), bundledPresetVersion = 2).withCurrentBundledPreset(bundled)
        val updated = data.presets.single()
        assertEquals("我的 RONG", updated.name)
        assertEquals("用户改过的文风", updated.entries.first { it.id == RONG_STYLE_ID }.content)
        assertFalse(updated.entries.first { it.id == NOVEL_MODE_ID }.enabled)
        assertEquals("时间地点", updated.entries.first { it.id == SCENE_INFO_ID }.optionName)
        assertTrue(updated.regexScripts.any { it.str("id") == "mio-novel-plan-hide" })
        assertEquals(story.messages, data.stories.single().messages)
        assertEquals(data, data.withCurrentBundledPreset(bundled))
    }

    @Test fun classicalIsExclusiveAndExpandsIntoTheActualPrompt() {
        val preset = bundled()
        val classical = preset.entries.first { it.id == CLASSICAL_STYLE_ID }
        val story = PromptEngine.toggle(Story(characterId = "mio", title = "古风", messages = listOf(Message(role = "user", text = "叩门问候"))), preset, classical, true)
        assertTrue(preset.entries.any { it.id == JINJIANG_STYLE_ID })
        assertTrue(classical.exclusive)
        assertTrue(PromptEngine.enabled(classical, preset, story))
        assertFalse(PromptEngine.enabled(preset.entries.first { it.id == RONG_STYLE_ID }, preset, story))
        val prompt = PromptEngine.build(Character(name = "Mio"), Persona(name = "旅人"), preset, story, Settings(contextChars = 500000), emptyList()).joinToString("\n") { it.content }
        assertTrue(prompt.contains("晋江古风 · 仙侠笔调"))
        assertFalse(prompt.contains("# RONG 文學風格指南"))
        assertFalse(prompt.contains("{{setvar::rong_var_wenfeng"))
    }
}
