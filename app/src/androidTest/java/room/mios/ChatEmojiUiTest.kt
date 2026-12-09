package room.mios

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test

class ChatEmojiUiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun smileOpensPickerAndAddsNamedEmojiToDraft() {
        ui.setContent {
            var draft by remember { mutableStateOf("") }
            ChatRoom(Story(id = "emoji-test", characterId = "mio", title = "聊天", mode = "chat"), Character(name = "Mio"), null, Settings(), Preset(),
                live = "", generating = false, draft = draft, onDraft = { draft = it }, chatMode = true,
                onSend = {}, onBack = {}, onMenu = {}, onOptions = {}, onMessage = {}, onVariant = { _, _ -> })
        }
        ui.onNodeWithContentDescription("打开表情").performClick()
        ui.onNodeWithText("笑哭").performClick()
        ui.onNodeWithContentDescription("收起表情").performClick()
        ui.onNode(hasSetTextAction()).assertTextContains("😂")
    }
}
