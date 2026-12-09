package room.mios

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test

class RosterScrollTest {
    @get:Rule val ui = createComposeRule()

    @Test fun exitsOnlyWhenScrollingBackToTop() {
        val data = AppData(characters = (1..60).map { Character(name = "角色 $it") })
        ui.setContent {
            var expanded by remember { mutableStateOf(true) }
            ContactsScreen(data, emptyList(), expanded = expanded, onToggleExpanded = { expanded = !expanded },
                onImport = {}, onEdit = {}, onChat = {}, onOpenChat = {}, onAvatarLibrary = {},
                onChooseCover = {}, onReorder = {}, onUpdate = {})
        }
        val grid = ui.onNodeWithTag("character-grid")
        grid.performScrollToIndex(40)
        grid.performTouchInput { swipeDown(durationMillis = 600) }
        ui.onNodeWithContentDescription("CHARACTOR").assertDoesNotExist()
        grid.performScrollToIndex(2)
        grid.performTouchInput { swipeDown(durationMillis = 600) }
        ui.onNodeWithContentDescription("CHARACTOR").assertIsDisplayed()
    }
}
