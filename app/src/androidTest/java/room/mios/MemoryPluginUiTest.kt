package room.mios

import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test

class MemoryPluginUiTest {
    @get:Rule val ui = createComposeRule()

    @OptIn(ExperimentalTestApi::class)
    @Test fun selectedTextCanBeCopiedAndFavorited() {
        var saved = ""
        val text = "周三去旧书店，记得带书。"
        ui.setContent { MioTheme { MessageExcerptDialog(text, {}, { saved = it }, {}, {}, null) } }
        ui.onNode(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.SetSelection)).performTextInputSelection(androidx.compose.ui.text.TextRange(3, 6))
        ui.onNodeWithText("复制").performClick()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        ui.runOnIdle {
            val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
            org.junit.Assert.assertEquals("旧书店", clipboard.primaryClip?.getItemAt(0)?.text.toString())
        }
        ui.onNodeWithText("收藏选区").performClick()
        ui.runOnIdle { org.junit.Assert.assertEquals("旧书店", saved) }
    }

    @Test fun chatMenuOpensExistingArchiveRows() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vm = MioViewModel(context.applicationContext as Application)
        val character = Character(id = "qa-character", name = "Mio")
        val preset = defaultPreset()
        val story = Story(id = "qa-sheet", characterId = character.id, title = "记忆测试",
            presetId = preset.id, mode = "chat", memoryEnabled = true, memoryArchiveId = "qa-archive")
        val fact = Memory(storyId = story.id, title = "旧书店的约定", content = "周三见面", archiveId = "qa-archive")
        val data = AppData(characters = listOf(character), stories = listOf(story), presets = listOf(preset), memories = listOf(fact))
        ui.setContent { MioTheme { ChatScreen(story, data, Settings(), vm, {}, {}, {}) } }
        ui.onNodeWithContentDescription("故事菜单").performClick()
        ui.onNodeWithText("插件").performClick()
        ui.onNodeWithContentDescription(MEMORY_PLUGIN_NAME).assertIsOn()
        ui.onNodeWithText("查看记忆表与存档").performScrollTo().performClick()
        ui.onNodeWithText("手动 · 旧书店的约定").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("周三见面").performScrollTo().assertIsDisplayed()
    }
}

