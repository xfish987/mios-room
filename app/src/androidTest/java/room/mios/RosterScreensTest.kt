package room.mios

import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Rule
import org.junit.Test

class RosterScreensTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun capture(name: String) {
        ui.waitForIdle()
        android.os.SystemClock.sleep(400)
        val shell = InstrumentationRegistry.getInstrumentation().uiAutomation
        ParcelFileDescriptor.AutoCloseInputStream(shell.executeShellCommand("screencap -p /sdcard/Download/mio-roster-$name.png")).use { it.readBytes() }
    }

    @Test fun captureContacts() {
        val vm = ViewModelProvider(ui.activity)[MioViewModel::class.java]
        ui.waitUntil(30000) { vm.data.value.characters.isNotEmpty() }
        val names = listOf("林夏", "闻舟", "沈青", "小满", "云岚", "阿澈", "清和", "白露")
        val descriptions = listOf("刚从海边寄回一张明信片。", "在旧书店，等雨停。", "喜欢夜跑和黑胶唱片。", "今天也想试一道新菜。")
        val cards = names.mapIndexed { i, name -> Character(name = name, chatCharacter = true,
            description = descriptions[i % descriptions.size], tags = if (i % 3 == 0) listOf("收藏") else emptyList()) }
        vm.updateData { it.copy(characters = it.characters + cards) }
        try {
            ui.waitUntil(30000) { vm.data.value.characters.any { it.id == cards.last().id } }
            ui.onNodeWithContentDescription("联系人").performClick()
            capture("01-cards")
            ui.onNode(hasText("聊天模式 · ", substring = true) and hasClickAction()).performClick()
            ui.onNodeWithContentDescription("角色操作").performClick()
            ui.waitUntil(5000) { ui.onAllNodesWithText("新建聊天角色卡").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("新建聊天角色卡").assertExists()
            capture("02-directory")
            ui.onNodeWithContentDescription("全屏浏览角色").performClick()
            capture("03-fullscreen")
            ui.onNodeWithContentDescription("角色工具").performClick()
            capture("04-tools")
            ui.onNodeWithText("筛选标签").performClick()
            capture("05-tags")
            ui.onNodeWithText("收藏").performClick()
            capture("06-favorites")
            ui.onNodeWithContentDescription("角色工具").performClick()
            ui.onNodeWithText("退出全屏").performClick()
            ui.onNode(hasSetTextAction()).performTextInput("林夏")
            capture("07-search")
            ui.onNode(hasSetTextAction()).performTextReplacement("无匹配的角色")
            capture("08-empty")
            ui.onNode(hasSetTextAction()).performTextReplacement("林夏")
            ui.onNode(hasText("林夏") and !hasSetTextAction()).performTouchInput { longClick() }
            ui.waitUntil(5000) { ui.onAllNodesWithText("编辑角色").fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("编辑角色").assertExists()
            capture("09-manage")
        } finally {
            val ids = cards.map { it.id }.toSet()
            vm.updateData { data -> data.copy(characters = data.characters.filterNot { it.id in ids }) }
            ui.waitUntil(10000) { vm.data.value.characters.none { it.id in ids } }
        }
    }
}
