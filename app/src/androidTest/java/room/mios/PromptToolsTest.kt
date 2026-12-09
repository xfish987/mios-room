package room.mios

import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PromptToolsTest {
    @get:Rule val ui = createComposeRule()
    private fun capture(name: String) {
        ui.waitForIdle()
        val test = InstrumentationRegistry.getInstrumentation()
        File(test.targetContext.getExternalFilesDir(null), "$name.png").outputStream().use {
            test.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test fun collectAppendAndMove() {
        val entry = PromptEntry(name = "雨夜描写", content = "用声音描写雨夜。")
        val source = Preset(name = "叙事", entries = listOf(entry))
        val target = Preset(name = "新预设", entries = listOf(PromptEntry(name = "人物"), PromptEntry(name = "场景")))
        var original by mutableStateOf(source)
        var favorites by mutableStateOf(emptyList<PromptEntry>())
        var saved: Preset? = null
        ui.setContent { MioTheme { key(original.id) { PresetEditor(original, favorites, { favorites = favorites + it }, { _, _ -> }, {}, { saved = it }) } } }
        ui.onNodeWithContentDescription("收藏 雨夜描写").performScrollTo().performClick()
        ui.runOnIdle { original = target }
        ui.onNodeWithContentDescription("提示词收藏夹").performClick()
        ui.onNodeWithText(entry.content).assertDoesNotExist()
        capture("favorites-page")
        ui.onNodeWithText("1. ${entry.name}").performClick()
        ui.onNodeWithText(entry.content).assertIsDisplayed()
        ui.onAllNodesWithContentDescription("返回").onLast().performClick()
        ui.onNodeWithText("添加").performClick()
        ui.onNodeWithText("3. 雨夜描写").performScrollTo().assertIsDisplayed()
        ui.onNodeWithContentDescription("更多操作：雨夜描写").performScrollTo().performClick()
        ui.onNodeWithText("按序号移动").performClick()
        ui.onNodeWithText("放到哪个序号后面").performTextInput("1")
        capture("prompt-move")
        ui.onNodeWithText("确认移动").performClick()
        ui.onNodeWithText("保存").performClick()
        ui.runOnIdle { assertEquals(listOf("人物","雨夜描写","场景"), saved?.entries?.map { it.name }) }
    }

    @Test fun moveOriginalEntryAfterOriginalNumber() {
        val original = Preset(name = "已有预设", entries = (1..5).map { PromptEntry(name = "条目$it") })
        var saved: Preset? = null
        ui.setContent { MioTheme { PresetEditor(original, emptyList(), {}, { _, _ -> }, {}, { saved = it }) } }
        ui.onNodeWithText("2. 条目2").performScrollTo().performClick()
        ui.onNode(hasText("提示词") and hasSetTextAction()).performScrollTo().performTextReplacement("修改后的正文")
        capture("preset-entry-expanded")
        ui.onAllNodesWithText("保存").onLast().performClick()
        ui.onNodeWithContentDescription("更多操作：条目2").performScrollTo().performClick()
        ui.onNodeWithText("删除条目").performClick()
        ui.onNodeWithText("取消").performClick()
        ui.onNodeWithContentDescription("更多操作：条目2").performScrollTo().performClick()
        capture("preset-entry-actions")
        ui.onNodeWithText("按序号移动").performClick()
        ui.onNodeWithText("放到哪个序号后面").performTextInput("5")
        capture("move-original-entry")
        ui.onNodeWithText("确认移动").performClick()
        ui.onNodeWithText("保存").performClick()
        ui.runOnIdle { assertEquals("修改后的正文", saved?.entries?.last()?.content); assertEquals(listOf("条目1", "条目3", "条目4", "条目5", "条目2"), saved?.entries?.map { it.name }) }
    }

    @Test fun manageFavoriteInLibrary() {
        val preset = Preset(name = "叙事")
        var favorites by mutableStateOf(emptyList<PromptEntry>())
        ui.setContent { MioTheme { PresetEditor(preset, favorites, {}, { old, next ->
            favorites = favorites.filterNot { it == old } + listOfNotNull(next)
        }, {}, {}) } }
        ui.onNodeWithContentDescription("提示词收藏夹").performClick()
        ui.onNodeWithText("新建").performClick()
        ui.onNodeWithText("条目名称").performTextReplacement("场景描写")
        ui.onNodeWithText("提示词").performTextInput("用细节描写环境。")
        ui.onNodeWithText("保存").performClick()
        ui.onNodeWithText("1. 场景描写").performClick()
        ui.onNodeWithText("提示词").performTextReplacement("编辑后的环境描写")
        ui.onNodeWithText("保存").performClick()
        ui.onNodeWithContentDescription("管理收藏：场景描写").performClick()
        ui.onNodeWithText("重命名").performClick()
        ui.onNodeWithText("收藏名称").performTextReplacement("环境细节")
        ui.onNodeWithText("保存").performClick()
        ui.onNodeWithText("1. 环境细节").performClick()
        ui.onNodeWithText("编辑后的环境描写").assertIsDisplayed()
        ui.onAllNodesWithContentDescription("返回").onLast().performClick()
        ui.onNodeWithContentDescription("管理收藏：环境细节").performClick()
        capture("favorite-management")
        ui.onNodeWithText("删除收藏").performClick()
        ui.onNodeWithText("删除").performClick()
        ui.onNodeWithText("1. 环境细节").assertDoesNotExist()
    }

    @Test fun completeVariables() {
        var text by mutableStateOf("")
        ui.setContent { MioTheme { VariableField("角色描述", text, { text = it }, 4) } }
        val field = ui.onNode(hasSetTextAction())
        field.performClick()
        field.performTextInput("{{ch")
        ui.onNodeWithText("{{char}}").performClick()
        field.performTextInput("面向user")
        ui.onNodeWithText("{{user}}").performClick()
        field.performTextInput(" /")
        ui.onNodeWithText("{{lastUserMessage}}").assertIsDisplayed()
        capture("variable-picker")
        ui.onNodeWithText("{{lastUserMessage}}").performClick()
        ui.runOnIdle { assertEquals("{{char}}面向{{user}} {{lastUserMessage}}", text) }
    }
}
