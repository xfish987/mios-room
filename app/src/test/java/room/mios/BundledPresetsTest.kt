package room.mios

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class BundledPresetsTest {
    private fun bundled(): Preset {
        val file = listOf(File("src/main/assets/presets/rong-rhea-v8.json"), File("app/src/main/assets/presets/rong-rhea-v8.json")).first { it.exists() }
        return TavernPresets.read(file.readText()).copy(id = BUNDLED_RONG_ID)
    }

    @Test fun freshInstallContainsOnlyRongAndClassicalImmediatelyAfterTwentiethEntry() {
        val data = sampleData().withCurrentBundledPreset(bundled())
        assertEquals(listOf(BUNDLED_RONG_ID), data.presets.map { it.id })
        val entries = data.presets.single().entries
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

    @Test fun classicalIsExclusiveAndExpandsIntoTheActualPrompt() {
        val preset = bundled()
        val classical = preset.entries.first { it.id == CLASSICAL_STYLE_ID }
        val story = PromptEngine.toggle(Story(characterId = "mio", title = "古风", messages = listOf(Message(role = "user", text = "叩门问候"))), preset, classical, true)
        assertTrue(classical.exclusive)
        assertTrue(PromptEngine.enabled(classical, preset, story))
        assertFalse(PromptEngine.enabled(preset.entries.first { it.id == RONG_STYLE_ID }, preset, story))
        val prompt = PromptEngine.build(Character(name = "Mio"), Persona(name = "旅人"), preset, story, Settings(contextChars = 500000), emptyList()).joinToString("\n") { it.content }
        assertTrue(prompt.contains("中式古典古风文风指南"))
        assertFalse(prompt.contains("# RONG 文學風格指南"))
        assertFalse(prompt.contains("{{setvar::rong_var_wenfeng"))
    }
}
