package room.mios

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test

class CommunityNoteUiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun savedReplyOpensItsCommentsAndReturnsToChat() {
        val raw = """给你看这个。<share_note>{"author":"杏仁","title":"给娃搭了个摄影棚","cover":"宿舍的窗台只有半米宽，刚好够杏开一家照相馆。","body":"用纸箱剪了两扇窗。","tags":["娃娃摄影"],"comments":[{"author":"小鱼","text":"原来是纸箱！","responses":[{"author":"杏仁","text":"还留了扇小窗。"},{"author":"橘子","text":"下次我也试试。"}]}]}</share_note>"""
        val story = Story(characterId = "mio", title = "聊天", mode = "chat",
            messages = listOf(Message(role = "assistant", text = raw)))
        ui.setContent {
            ChatRoom(story, Character(name = "Mio"), null, Settings(), Preset(),
                live = "", generating = false, draft = "", onDraft = {}, chatMode = true,
                onSend = {}, onBack = {}, onMenu = {}, onOptions = {}, onMessage = {}, onVariant = { _, _ -> })
        }
        ui.onNodeWithText("给娃搭了个摄影棚").performClick()
        fun shot(name: String) {
            ui.waitForIdle()
            val automation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation
            android.os.ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand("screencap -p /sdcard/Download/note-layout-$name.png")).use { it.readBytes() }
        }
        shot("cover")
        ui.onNodeWithTag("forum-content").performScrollToNode(hasText("原来是纸箱！"))
        ui.onNodeWithText("展开 1 条回复").performScrollTo().performClick()
        ui.onNodeWithText("下次我也试试。").performScrollTo().assertIsDisplayed()
        shot("comments")
        ui.onNodeWithContentDescription("返回聊天").performClick()
        ui.onNodeWithText("小红书").assertIsDisplayed()
    }
}
