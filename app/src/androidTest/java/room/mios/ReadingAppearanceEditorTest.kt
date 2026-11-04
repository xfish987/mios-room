package room.mios

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ReadingAppearanceEditorTest {
    @get:Rule val ui = createComposeRule()
    private val settings = mutableStateOf(Settings())

    private fun open() {
        ui.setContent { MioTheme { RoomBackdrop {
            ReadingAppearanceEditor(settings.value, Character(name = "Mio"), Persona(name = "你"), null,
                { profile, active -> settings.value = settings.value.withReadingProfile(profile, active) },
                { id -> settings.value = settings.value.activateReadingProfile(id) },
                { id -> settings.value = settings.value.withoutReadingProfile(id) },
                { background -> settings.value = settings.value.copy(readingBackgrounds = settings.value.readingBackgrounds + background) },
                { font -> settings.value = settings.value.copy(readingFonts = settings.value.readingFonts + font) }, {})
        } } }
    }

    @Test fun schemeManagementSupportsCopyRenameNewDeleteAndActivation() {
        open()
        ui.onNodeWithContentDescription("方案管理").performClick()
        ui.onNodeWithText("另存为").performClick()
        ui.onNode(hasSetTextAction()).performTextClearance()
        ui.onNode(hasSetTextAction()).performTextInput("夜读")
        ui.onNodeWithText("保存").performClick()
        ui.runOnIdle { assertEquals(2, settings.value.availableReadingProfiles().size); assertEquals("夜读", settings.value.activeReadingProfile().name) }
        ui.onNodeWithContentDescription("方案管理").performClick()
        ui.onNodeWithText("重命名").performClick()
        ui.onNode(hasSetTextAction()).performTextClearance()
        ui.onNode(hasSetTextAction()).performTextInput("雨夜")
        ui.onNodeWithText("保存").performClick()
        ui.runOnIdle { assertEquals("雨夜", settings.value.activeReadingProfile().name) }
        ui.onNodeWithContentDescription("方案管理").performClick()
        ui.onNodeWithText("新增方案").performClick()
        ui.runOnIdle { assertEquals(3, settings.value.availableReadingProfiles().size) }
        ui.onNodeWithContentDescription("方案管理").performClick()
        ui.onNodeWithText("删除方案").performClick()
        ui.onNodeWithText("删除").performClick()
        ui.runOnIdle { assertEquals(2, settings.value.availableReadingProfiles().size) }
        ui.onNodeWithContentDescription("切换阅读方案").performClick()
        ui.onNode(hasText("雾光") and hasAnyAncestor(isPopup())).performClick()
        ui.runOnIdle { assertEquals("default", settings.value.activeReadingProfile().id) }
    }

    @Test fun portraitToggleAndPreviewUseTheEditedProfile() {
        open()
        ui.onNodeWithText("显示当前发送者的头像").performScrollTo().performClick()
        ui.onNodeWithText("保存并启用").performClick()
        ui.runOnIdle { assertFalse(settings.value.activeReadingProfile().showPortrait) }
        ui.onNodeWithText("预览").performClick()
        ui.onNodeWithContentDescription("关闭预览").assertIsDisplayed()
        ui.onNodeWithTag("book-avatar-preview-assistant").assertDoesNotExist()
        ui.onNodeWithText("你 · 回应").performClick()
        ui.onNodeWithTag("book-avatar-preview-user").assertDoesNotExist()
    }
}
