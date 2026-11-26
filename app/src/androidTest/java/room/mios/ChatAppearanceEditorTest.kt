package room.mios

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ChatAppearanceEditorTest {
    @get:Rule val ui = createComposeRule()
    private val settings = mutableStateOf(Settings())

    @Test fun copyAndRenamePreserveAvatarBackgroundAndLeaveReadingAlone() {
        val reading = settings.value.activeReadingProfile()
        ui.setContent { MioTheme {
            ChatAppearanceEditor(settings.value,
                { profile, active -> settings.value = settings.value.withChatProfile(profile, active) },
                { settings.value = settings.value.activateChatProfile(it) },
                { settings.value = settings.value.withoutChatProfile(it) }, {}, {})
        } }
        ui.onNodeWithText("当前角色头像").performScrollTo().performClick()
        ui.onNodeWithText("另存为").performClick()
        ui.onNode(hasSetTextAction()).performTextInput("夜聊")
        ui.onNodeWithText("保存").performClick()
        ui.onNodeWithText("重命名").performClick()
        ui.onNode(hasSetTextAction()).performTextReplacement("新月")
        ui.onNodeWithText("保存").performClick()
        ui.runOnIdle {
            assertEquals(2, settings.value.availableChatProfiles().size)
            assertEquals("新月", settings.value.activeChatProfile().name)
            assertEquals("avatar", settings.value.activeChatProfile().backgroundId)
            assertEquals(reading, settings.value.activeReadingProfile())
        }
        ui.onNodeWithText("删除").performClick()
        ui.onNode(hasText("删除") and hasAnyAncestor(isDialog())).performClick()
        ui.runOnIdle { assertEquals(1, settings.value.availableChatProfiles().size) }
    }
}
