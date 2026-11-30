package room.mios

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class JinjiangOptionTest {
    @get:Rule val ui = createComposeRule()

    @Test fun adaptiveLengthIsSelectableAndNarratorIsNotAnOption() {
        val preset = InstrumentationRegistry.getInstrumentation().targetContext.bundledRongPreset()
        val story = mutableStateOf(Story(characterId = "c", title = "篇幅验证"))
        val adaptive = preset.entries.single { it.id == "mio-adaptive-length-v1" }
        val fixed = preset.entries.single { it.id == "daaeaf68-6b95-46f5-99fb-4a94895015bd" }
        assertFalse(preset.entries.filter(PromptEngine::isOption).any { it.id == "0aa50f6d-8a2d-4200-8653-b925f2583396" || it.id == "92696c59-b0a3-47c3-9615-19d07f68ad0e" })
        ui.setContent {
            MioTheme { PresetOptionsDialog(story.value, preset, {}, {}) { entry, on ->
                story.value = PromptEngine.toggle(story.value, preset, entry, on)
            } }
        }
        for (entry in listOf(adaptive, fixed)) {
            ui.onNodeWithTag("preset-options").performScrollToNode(hasText(entry.optionName))
            ui.onNodeWithText(entry.optionName).performClick()
            ui.waitForIdle()
            ui.runOnIdle {
                val sent = PromptEngine.build(Character(), Persona(), preset, story.value,
                    Settings(contextChars = 500000), emptyList()).joinToString("\n") { it.content }
                assertEquals(entry == adaptive, sent.contains("### 自适应篇幅"))
                assertTrue(sent.contains("叙事者：体验驱动与自适应叙事"))
            }
        }
    }

    @Test fun deepThinkingSwitchesWithShortThinking() {
        val preset = InstrumentationRegistry.getInstrumentation().targetContext.bundledRongPreset()
        val story = mutableStateOf(Story(characterId = "c", title = "思考验证"))
        val deep = preset.entries.single { it.id == DEEP_THINKING_ID }
        val short = preset.entries.single { it.id == SHORT_THINKING_ID }
        val fixedBias = preset.entries.single { it.id == WRITING_BIAS_ID }
        assertTrue(short.content.contains("- 思考强度：low。"))
        assertTrue(short.content.contains("七、择路径"))
        assertTrue(deep.content.contains("九、辨偏误"))
        assertTrue(short.content.contains("辨偏误：参照 <writing_bias>"))
        assertTrue(fixedBias.enabled)
        assertFalse(PromptEngine.isOption(fixedBias))
        assertTrue(preset.entries.none { it.id in RETIRED_WRITING_BIAS_IDS })
        ui.setContent {
            MioTheme { PresetOptionsDialog(story.value, preset, {}, {}) { entry, on ->
                story.value = PromptEngine.toggle(story.value, preset, entry, on)
            } }
        }
        for (entry in listOf(short, deep)) {
            ui.onNodeWithTag("preset-options").performScrollToNode(hasText(entry.optionName))
            ui.onNodeWithText(entry.optionName).performClick()
            ui.waitForIdle()
            ui.runOnIdle {
                val sent = PromptEngine.build(Character(), Persona(), preset, story.value,
                    Settings(contextChars = 500000), emptyList()).joinToString("\n") { it.content }
                assertEquals(entry == deep, sent.contains("八、遵写规"))
                assertEquals(entry == short, sent.contains("七、择路径"))
                assertEquals(entry == deep, sent.contains("九、辨偏误"))
                assertEquals(entry == short, sent.contains("辨偏误：参照 <writing_bias>"))
                assertTrue(sent.contains("<writing_bias>"))
                assertEquals(entry == deep, PromptEngine.enabled(deep, preset, story.value))
                assertEquals(entry == short, PromptEngine.enabled(short, preset, story.value))
            }
        }
    }

    @Test fun novelModeCanBeActivatedAndDeactivated() {
        val preset = InstrumentationRegistry.getInstrumentation().targetContext.bundledRongPreset()
        val story = mutableStateOf(Story(characterId = "c", title = "小说验证"))
        ui.setContent {
            MioTheme { PresetOptionsDialog(story.value, preset, {}, {}) { entry, on ->
                story.value = PromptEngine.toggle(story.value, preset, entry, on)
            } }
        }
        for (expected in listOf(true, false)) {
            ui.onNodeWithTag("preset-options").performScrollToNode(hasText("小说模式"))
            ui.onNodeWithText("小说模式").performClick()
            ui.waitForIdle()
            ui.runOnIdle {
                val sent = PromptEngine.build(Character(), Persona(), preset, story.value,
                    Settings(contextChars = 500000), emptyList()).joinToString("\n") { it.content }
                assertEquals(expected, sent.contains("## 小说演绎模式"))
            }
        }
    }

    @Test fun selectingJinjiangThenClassicalChangesTheActualPrompt() {
        val preset = InstrumentationRegistry.getInstrumentation().targetContext.bundledRongPreset()
        val story = mutableStateOf(Story(characterId = "c", title = "文风验证"))
        val style = preset.entries.single { it.id == JINJIANG_STYLE_ID }
        val classical = preset.entries.single { it.id == CLASSICAL_STYLE_ID }
        ui.setContent {
            MioTheme { PresetOptionsDialog(story.value, preset, {}, {}) { entry, on ->
                story.value = PromptEngine.toggle(story.value, preset, entry, on)
            } }
        }
        fun select(label: String) {
            ui.onNodeWithTag("preset-options").performScrollToNode(hasText(label))
            ui.onNodeWithText(label).performClick()
            ui.waitForIdle()
        }
        fun prompt() = PromptEngine.build(Character(id = "c"), Persona(), preset, story.value,
            Settings(contextChars = 500000), emptyList()).joinToString("\n") { it.content }
        select("晋江文风")
        ui.runOnIdle {
            assertTrue(PromptEngine.enabled(style, preset, story.value))
            assertFalse(PromptEngine.enabled(classical, preset, story.value))
            assertTrue(prompt().contains("# 晋江文风 · 成熟女性向小说"))
        }
        select("古风文风")
        ui.runOnIdle {
            assertFalse(PromptEngine.enabled(style, preset, story.value))
            assertTrue(PromptEngine.enabled(classical, preset, story.value))
            assertFalse(prompt().contains("# 晋江文风 · 成熟女性向小说"))
        }
    }
}
