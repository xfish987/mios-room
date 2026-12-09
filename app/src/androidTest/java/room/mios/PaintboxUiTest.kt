package room.mios

import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class PaintboxUiTest {
    @get:Rule val ui = createComposeRule()

    @Test fun chooseTwoOriginalLinesFromPluginAndVisitHistory() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vm = MioViewModel(context.applicationContext as Application)
        val settings = Settings(pluginStates = mapOf("witch-paintbox" to true))
        val story = Story(characterId = "cat", title = "雨天", messages = listOf(Message(role = "assistant", text = "雨停了。\n\n猫走到窗前。")))
        val base = context.paintFile(story.id, story.messages.single())
        val bitmap = android.graphics.Bitmap.createBitmap(16, 16, android.graphics.Bitmap.Config.ARGB_8888)
        val bytes = java.io.ByteArrayOutputStream().apply { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, this) }.toByteArray()
        PaintAlbum.save(base, 1, bytes)
        ui.setContent { MioTheme { PluginManagerScreen(settings, vm, story) {} } }
        ui.onNodeWithText("打开画匣").performClick()
        ui.onNodeWithText("选行配图").performScrollTo().performClick()
        ui.onNodeWithText("第 1 行", substring = true).performClick()
        ui.onNodeWithText("第 3 行", substring = true).performClick()
        ui.onNodeWithText("确定（2）").performClick()
        ui.onNodeWithText("生成 2 张插图").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("队列").performScrollTo().performClick()
        ui.onNodeWithText("还没有绘图任务").assertIsDisplayed()
        ui.onNodeWithText("图库").performClick()
        ui.onNodeWithText("这条回复").assertIsDisplayed()
        ui.waitUntil(10000) { ui.onAllNodesWithContentDescription("历史插图").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithContentDescription("历史插图").performClick()
        ui.onNodeWithText("关闭大图").assertIsDisplayed().performClick()
        java.io.File(base.parentFile, base.nameWithoutExtension).deleteRecursively()
    }

    @Test fun openStudioAndSwitchProvidersWithoutRequestingImages() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val vm = MioViewModel(context.applicationContext as Application)
        val settings = Settings(pluginStates = mapOf("witch-paintbox" to true))
        ui.setContent { MioTheme { PluginManagerScreen(settings, vm) {} } }
        ui.onNodeWithText("打开画匣").performClick()
        ui.onNodeWithText("绘图服务设置").performScrollTo().performClick()
        ui.onNodeWithText("NovelAI").performClick()
        ui.onNodeWithText("nai-diffusion-5-full").assertExists()
        ui.onNodeWithText("GPT 图像").performClick()
        ui.onNodeWithText("gpt-image-1").assertExists()

        val data = AppData().withMoonCheese(context).withBundledChocochip(context.bundledChocochipPreset())
        val cheese = data.presets.single { it.name == "MIO的月亮奶酪" }
        assertEquals(65, cheese.entries.size)
        assertNotEquals(cheese.id, data.presets.single { it.name.contains("生巧克力") }.id)
        assertSame(data, data.withMoonCheese(context))
    }
}
