package room.mios

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class RoleToolsUiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun tryExampleThenRemoveReminder() {
        val card = mutableStateOf(Character(name = "测试角色"))
        val story = Story(characterId = card.value.id, title = "测试")
        ui.setContent {
            MioTheme {
                BookReader(story, card.value, Persona(), defaultPreset(), Settings(),
                    "", false, true, "", {}, {}, {}, {}, {}, {},
                    onWorkshopSave = { original, patch -> card.value = patch.applyTo(original) })
            }
        }
        fun openReminder() {
            ui.onNodeWithTag("card-commands").performClick()
            ui.onNodeWithText("给角色一句提醒").performScrollTo().performClick()
        }
        ui.onNodeWithTag("card-commands").performClick()
        ui.onNodeWithContentDescription("使用说明").performClick()
        ui.onNodeWithText("第一次设置").assertIsDisplayed()
        ui.onNodeWithText("斜杠命令怎么用").performScrollTo().performClick()
        ui.onNodeWithText("第一次可以试试打开工坊").assertIsDisplayed()
        ui.onNodeWithText("返回").performClick()
        ui.onNodeWithText("去设置").performClick()
        ui.onNodeWithText("显示好感度状态").performScrollTo().performClick()
        ui.onNodeWithText("不抢话").performScrollTo().performClick()
        ui.onNodeWithText("加强主动性").performScrollTo().performClick()
        ui.onNodeWithText("回归人设扮演").performScrollTo().performClick()
        ui.onNodeWithText("保存偏好").performClick()
        ui.runOnIdle {
            val turns = PromptEngine.build(card.value, Persona(), defaultPreset(), story, Settings(), emptyList())
            assertTrue(turns.any { turn -> listOf(ReplyPreference.Affection, ReplyPreference.MyTurn, ReplyPreference.Progress, ReplyPreference.InCharacter).all { it.instruction in turn.content } })
        }
        openReminder()
        ui.onNodeWithText("试用示例：等我接话").performClick()
        ui.onNodeWithText("保存提醒").performClick()
        ui.runOnIdle {
            assertTrue(PromptEngine.build(card.value, Persona(), defaultPreset(), story, Settings(), emptyList())
                .any { "等我决定下一步" in it.content })
        }
        openReminder()
        ui.onNodeWithText("希望角色记住什么？").performTextClearance()
        ui.onNodeWithText("保存提醒").performClick()
        ui.runOnIdle { assertTrue(card.value.authorDepthNote.str("prompt").isEmpty()) }
        ui.onNodeWithTag("card-commands").performClick()
        ui.onNodeWithText("管理功能").performClick()
        ui.onNodeWithText("编辑「不抢话」").performScrollTo().performClick()
        ui.onNodeWithText("功能名称").performTextReplacement("等我回应")
        ui.onNodeWithText("希望角色怎么做").performTextReplacement("说完等我作答。")
        ui.onNodeWithText("完成编辑").performClick()
        ui.onNodeWithText("保存偏好").performClick()
        ui.runOnIdle {
            assertTrue(PromptEngine.build(card.value, Persona(), defaultPreset(), story, Settings(), emptyList()).any { "说完等我作答。" in it.content })
        }
        ui.onNodeWithTag("card-commands").performClick()
        ui.onNodeWithText("管理功能").performClick()
        ui.onNodeWithText("编辑「等我回应」").performScrollTo().performClick()
        ui.onNodeWithText("删除此功能").performClick()
        ui.onNodeWithText("保存偏好").performClick()
        ui.runOnIdle { assertTrue(card.value.workshopOptions().none { it.id == "MyTurn" }) }
    }
}
