package room.mios

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class HomeUiTest {
    @get:Rule val ui = createComposeRule()
    @Test fun eachRosterCreatesItsOwnCardType() {
        val created = mutableListOf<Boolean>()
        val expanded = mutableStateOf(false)
        ui.setContent {
            MioTheme {
                ContactsScreen(AppData(), emptyList(), expanded = expanded.value, onToggleExpanded = { expanded.value = !expanded.value },
                    onImport = {}, onEdit = { created.add(it.chatCharacter) }, onChat = {}, onOpenChat = {},
                    onAvatarLibrary = {}, onChooseCover = {}, onReorder = {}, onUpdate = {})
            }
        }
        ui.onNodeWithContentDescription("角色操作").performClick()
        ui.onNodeWithText("新建角色卡").performClick()
        ui.onNodeWithText("CHAT · 0").performClick()
        ui.onNodeWithContentDescription("角色操作").performClick()
        ui.onNodeWithContentDescription("全屏浏览角色").performClick()
        ui.onNodeWithText("CHAT · 0").assertDoesNotExist()
        ui.onNodeWithContentDescription("角色工具").performClick()
        ui.onNodeWithText("新建聊天角色卡").performClick()
        ui.onNodeWithContentDescription("角色工具").performClick()
        ui.onNodeWithText("筛选标签").performClick()
        ui.onNodeWithText("收藏").performClick()
        ui.onNodeWithContentDescription("角色工具").performClick()
        ui.onNodeWithText("搜索角色").performClick()
        ui.onNodeWithContentDescription("完成搜索").performClick()
        ui.onNodeWithContentDescription("角色工具").performClick()
        ui.onNodeWithText("退出全屏").performClick()
        ui.onNodeWithText("ALL · 0").performClick()
        ui.onNodeWithContentDescription("角色操作").performClick()
        ui.onNodeWithText("新建角色卡").performClick()
        ui.runOnIdle { assertEquals(listOf(false, true, false), created) }
    }

    @Test fun swipingCardsCollapsesHeader() {
        val expanded = mutableStateOf(false)
        val data = AppData(characters = List(12) { Character(name = "角色 $it") })
        ui.setContent {
            MioTheme {
                ContactsScreen(data, emptyList(), expanded = expanded.value, onToggleExpanded = { expanded.value = !expanded.value },
                    onImport = {}, onEdit = {}, onChat = {}, onOpenChat = {}, onAvatarLibrary = {}, onChooseCover = {}, onReorder = {}, onUpdate = {})
            }
        }
        ui.onNodeWithText("Characters").assertIsDisplayed()
        ui.onNodeWithTag("character-grid").performTouchInput { swipeUp() }
        ui.onNodeWithContentDescription("角色工具").assertIsDisplayed()
        ui.onNodeWithText("Characters").assertDoesNotExist()
        ui.onNodeWithText("寻找房间里的伙伴").assertDoesNotExist()
    }

    @Test fun homeGradientCanBeSelectedAndSaved() {
        val saved = mutableStateOf(HomeAppearance())
        ui.setContent { MioTheme { HomeAppearanceScreen(saved.value, { saved.value = it }, {}) } }
        ui.onNodeWithText("渐变").performClick()
        ui.onNodeWithText("渐变起色").assertExists()
        ui.onNodeWithText("渐变终色").assertExists()
        ui.onNodeWithText("保存首页外观").performScrollTo().performClick()
        ui.runOnIdle { assertEquals("gradient", saved.value.mode) }
    }

    @Test fun existingPinnedStoryCanBeUnpinnedFromHome() {
        val story = mutableStateOf(Story(id = "story", characterId = "c", title = "故事", pinned = true))
        ui.setContent {
            val data = AppData(characters = listOf(Character(id = "c", name = "Mio")), stories = listOf(story.value))
            MioTheme {
                HomeScreen(data, HomeHeroPreferences(), {}, {}, {}, onHideRecent = {}, onUnpin = { id ->
                    assertEquals(story.value.id, id)
                    story.value = story.value.copy(pinned = false)
                })
            }
        }
        ui.onNodeWithText("取消置顶").performScrollTo().performClick()
        ui.onNodeWithText("取消置顶").assertDoesNotExist()
        ui.onNodeWithText("置顶").assertDoesNotExist()
    }
    @Test fun recentStoriesSwipeAndHeroLongPressEditorSaves() {
        val hero = mutableStateOf(HomeHeroPreferences())
        val data = AppData(characters = listOf(Character(id = "c", name = "Mio"), Character(id = "d", name = "小安")), stories = listOf(Story(id = "s1", characterId = "c", title = "第一段", updated = 2), Story(id = "s2", characterId = "d", title = "第二段", updated = 1)))
        ui.setContent { MioTheme { RoomBackdrop { HomeScreen(data, hero.value, { hero.value = it }, {}, {}, {}, {}) } } }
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
