package room.mios

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import kotlinx.serialization.json.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class WorldKeywordUiTest {
    @get:Rule val ui = createComposeRule()
    @Test fun syntaxGuideOpensAndCloses() {
        ui.setContent { MioTheme { androidx.compose.foundation.layout.Column { WorldSyntaxGuide() } } }
        val article = ui.onNodeWithText("按深度插入一句话")
        article.assertDoesNotExist()
        ui.onNodeWithText("语法指导").performClick()
        article.assertIsDisplayed()
        ui.onNodeWithText("收起语法指导").performClick()
        article.assertDoesNotExist()
    }

    @Test fun longPressReordersAndTapEditsTheMovedEntry() {
        val rows = androidx.compose.runtime.mutableStateOf(listOf("A", "B", "C").map { buildJsonObject { put("name", it) } })
        var edited = ""
        ui.setContent {
            MioTheme { WorldEntryList(rows.value, androidx.compose.foundation.rememberScrollState(),
                { edited = rows.value[it].str("name") }, { rows.value = it }) }
        }
        val from = ui.onNodeWithText("A")
        val distance = ui.onNodeWithText("B").fetchSemanticsNode().boundsInRoot.center.y -
            from.fetchSemanticsNode().boundsInRoot.center.y
        from.performTouchInput {
            down(center)
            advanceEventTime(800)
            moveBy(androidx.compose.ui.geometry.Offset(0f, distance))
            up()
        }
        ui.runOnIdle { assertEquals(listOf("B", "A", "C"), rows.value.map { it.str("name") }) }
        ui.onNodeWithText("A").performClick()
        ui.runOnIdle { assertEquals("A", edited) }
    }

    @Test fun saveDepthAndAssistantIdentity() {
        var saved: JsonObject? = null
        ui.setContent { MioTheme { WorldEntryEditor(buildJsonObject {}, {}, { saved = it }) } }
        ui.onNodeWithText("指定深度").performScrollTo().performClick()
        ui.onNode(hasSetTextAction() and hasText("插入深度")).performScrollTo().performTextReplacement("2")
        ui.onNodeWithText("助手").performScrollTo().performClick()
        ui.onNodeWithText("保存").performClick()
        ui.runOnIdle {
            assertEquals("at_depth", WorldInfo.position(saved!!))
            assertEquals(2, WorldInfo.depth(saved!!))
            assertEquals("assistant", WorldInfo.role(saved!!))
        }
    }

    @Test fun chooseAuthorNotePlacement() {
        var saved: JsonObject? = null
        ui.setContent { MioTheme { WorldEntryEditor(buildJsonObject {}, {}, { saved = it }) } }
        for ((label, position) in listOf("作者注释前" to "before_author_note", "作者注释后" to "after_author_note")) {
            ui.onNodeWithText(label).performScrollTo().performClick()
            ui.onNodeWithText("保存").performClick()
            ui.runOnIdle { assertEquals(position, WorldInfo.position(saved!!)) }
        }
    }

    @Test fun trailingDelimiterSurvivesUntilNextKeyword() {
        var saved: JsonObject? = null
        ui.setContent { MioTheme { WorldEntryEditor(buildJsonObject {}, {}, { saved = it }) } }
        for (label in listOf("主关键词（逗号分隔）", "次关键词（逗号分隔）")) {
            val field = ui.onNode(hasSetTextAction() and hasText(label))
            field.performScrollTo().performTextInput("山，")
            field.assertTextContains("山，")
            field.performTextInput("海,")
            field.assertTextContains("山，海,")
            field.performTextInput("城")
        }
        ui.onNodeWithText("保存").performClick()
        ui.runOnIdle {
            assertEquals(listOf("山", "海", "城"), saved!!.strings("keys"))
            assertEquals(saved!!.strings("keys"), saved!!.strings("secondary_keys"))
        }
    }
}
