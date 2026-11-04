package room.mios

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class HomeUiTest {
    @get:Rule val ui = createComposeRule()
    @Test fun recentStoriesSwipeAndHeroLongPressEditorSaves() {
        val hero = mutableStateOf(HomeHeroPreferences())
        val data = AppData(characters = listOf(Character(id = "c", name = "Mio")), stories = listOf(Story(id = "s1", characterId = "c", title = "第一段", updated = 2), Story(id = "s2", characterId = "c", title = "第二段", updated = 1)))
        ui.setContent { MioTheme { RoomBackdrop { HomeScreen(data, hero.value, { hero.value = it }, {}, {}) } } }
        ui.onNodeWithText("第一段").assertIsDisplayed()
        ui.onNodeWithTag("recent-stories").performTouchInput { swipeLeft() }
        ui.waitForIdle()
        ui.onNodeWithText("第二段").assertIsDisplayed()
        ui.onNodeWithText("把日常放轻，\n让故事慢慢发生。").performTouchInput { longClick() }
        ui.onNodeWithContentDescription("编辑横幅").performClick()
        ui.onNodeWithText("大字标题").performScrollTo().performTextReplacement("我的房间")
        ui.onNodeWithText("紫色小字").performScrollTo().performTextReplacement("MY ROOM")
        ui.onNodeWithText("保存").performClick()
        ui.runOnIdle { assertEquals("我的房间", hero.value.title); assertEquals("MY ROOM", hero.value.subtitle) }
    }
}
