package room.mios

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test

class PresetOptionsScrollTest {
    @get:Rule val ui = createComposeRule()

    @Test fun optionsScrollBothWays() {
        val preset = Preset(entries = (1..30).map { PromptEntry(content = "test", optionName = "Choice $it", group = "Choices") })
        val story = Story(characterId = "c", title = "Test")
        ui.setContent { MioTheme { PresetOptionsDialog(story, preset, {}, {}) { _, _ -> } } }
        val list = ui.onNodeWithTag("preset-options")
        repeat(5) { list.performTouchInput { swipeUp() }; ui.waitForIdle() }
        ui.onNodeWithText("Choice 30").assertIsDisplayed()
        repeat(5) { list.performTouchInput { swipeDown() }; ui.waitForIdle() }
        ui.onNodeWithText("Choice 1").assertIsDisplayed()
    }
}
