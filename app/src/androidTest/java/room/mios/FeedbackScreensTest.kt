package room.mios

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Rule
import org.junit.Test
import kotlinx.serialization.json.jsonObject

class FeedbackScreensTest {
    @get:Rule val ui = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun snapshot(name: String, surface: SemanticsNodeInteraction = ui.onRoot()) {
        ui.waitForIdle()
        val file = File(context.filesDir, "feedback/$name.png")
        file.parentFile!!.mkdirs()
        file.outputStream().use { surface.captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test fun home() {
        ui.setContent { MioTheme { HomeScreen(AppData(), HomeHeroPreferences(), {}, {}, {}, {}, {}) } }
        ui.onNodeWithContentDescription("最近聊天").performScrollTo()
        snapshot("01-home")
    }
    private fun parameters(config: Settings) {
        val vm = MioViewModel(context.applicationContext as Application)
        ui.setContent { MioTheme { SettingsEditor("parameters", config, vm) {} } }
        ui.onNodeWithText("输入上下文预算（字符）").performScrollTo()
    }
    private fun familyScreenshot(model: String, url: String, file: String) {
        parameters(Settings(model = model, baseUrl = url, maxTokens = 4096, contextChars = 50000))
        ui.onNodeWithText("生成参数").assertExists()
        snapshot(file)
    }
    @Test fun geminiParameters() = familyScreenshot("gemini-2.5-pro", "https://proxy.invalid/v1", "07-gemini")
    @Test fun deepseekParameters() {
        parameters(Settings(model = "deepseek-flash"))
        ui.onNodeWithText("最高").performScrollTo().assertIsEnabled().performClick().assertIsSelected()
        ui.onNodeWithText("思考模式").performScrollTo()
        ui.onNodeWithText("温度（temperature）", substring = true).assertIsDisplayed()
        snapshot("08-deepseek")
        ui.onNodeWithText("思考模式").performClick()
        ui.onNodeWithText("温度（temperature）", substring = true).assertIsDisplayed()
        ui.onNodeWithText("Top P  ", substring = true).assertIsDisplayed()
        snapshot("13-deepseek-temperature")

        ui.onNodeWithText("最高").assertIsNotEnabled()
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("输出 JSON 对象"))
        ui.onNodeWithText("输出 JSON 对象").assertIsDisplayed()
        snapshot("12-deepseek-output")
    }
    @Test fun deepseekProBothSamplers() {
        parameters(Settings(model = "deepseek-v4-pro", reasoningEnabled = false))
        ui.onNodeWithText("温度（temperature）", substring = true).performScrollTo()
        val sliders = ui.onAllNodes(SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.ProgressBarRangeInfo))
        sliders.assertCountEquals(2)
        sliders[0].assertIsEnabled()
        sliders[1].assertIsEnabled()
        snapshot("14-deepseek-pro-sampling")
    }
    @Test fun openaiParameters() = familyScreenshot("o3", "https://api.openai.com/v1", "09-openai")
    @Test fun claudeParameters() = familyScreenshot("claude-sonnet-4-5", "https://proxy.invalid/v1", "10-claude")
    @Test fun customParameters() = familyScreenshot("local-model", "https://proxy.invalid/v1", "11-custom")
    @Test fun explanation() { parameters(Settings()); snapshot("03-explanation") }
    @Test fun modelSwitch() {
        val channel = AiChannel(name = "常用渠道", model = "model-a")
        val original = Settings().withChannel(channel)
        val saved = original.withSavedGeneration(original.copy(maxTokens = 8192, contextChars = 50000))
        val config = saved.withChannel(AiChannel(id = "other")).withChannel(channel.copy(model = "model-b"))
        parameters(config)
        ui.onNodeWithText("8192").assertExists()
        ui.onNodeWithText("50000").assertExists()
        snapshot("04-model-switch")
    }
    private val card = Character(name = "小澪", regexScripts = listOf(codec.parseToJsonElement("""{"findRegex":"/天气描述/g","replaceString":"雨刚停，窗边透进了阳光。","placement":[2]}""").jsonObject))
    private fun chat(initial: Message) {
        ui.setContent { var reply by remember { mutableStateOf(initial) }
            MioTheme { ChatRoom(Story(characterId = card.id, title = "午后", mode = "chat", messages = listOf(reply)), card, null, Settings(), defaultPreset(),
                live = "", generating = false, draft = "", onDraft = {}, chatMode = true, onSend = {}, onBack = {}, onMenu = {}, onOptions = {}, onMessage = {}, onVariant = { m,d -> reply = m.steppedVariant(d) }) }
        }
    }
    @Test fun opening() {
        chat(Message(role = "assistant", text = "下午好！\n今天想聊点什么？", openingBubble = true))
        snapshot("02-chat-opening")
    }
    @Test fun seventh() {
        val replies = (1..7).map { "第 $it 个回复" }
        chat(Message(role = "assistant", text = "我把伞放在门口，等你慢慢说。", variants = replies, variantIndex = 6, edited = true))
        ui.onNodeWithContentDescription("上一个版本").performClick()
        ui.onNodeWithContentDescription("下一个版本").performClick()
        ui.onNodeWithText("我把伞放在门口，等你慢慢说。").assertExists()
        snapshot("05-edited-reply")
    }
    @Test fun worldRulePreviewUsesActualPlacement() {
        val rule = codec.parseToJsonElement("""{"scriptName":"世界书称呼","placement":[5],"findRegex":"/旧称/g","replaceString":"雨港","promptOnly":true,"maxDepth":-1}""").jsonObject
        ui.setContent { MioTheme { RegexEditor(rule, {}, {}) } }
        ui.onNodeWithText("世界书").performScrollTo().assertIsDisplayed()
        snapshot("17-regex-options", ui.onNode(isRoot() and hasAnyDescendant(hasText("世界书"))))
        ui.onNodeWithText("测试输入").performScrollTo().performTextInput("旧称")
        ui.onNodeWithText("发送预览\n雨港").performScrollTo().assertIsDisplayed()
        snapshot("15-regex-preview", ui.onNode(isRoot() and hasAnyDescendant(hasText("发送预览\n雨港"))))
    }
    @Test fun readerDetailsAreOptInAndSeparate() {
        val flags = mutableStateOf(ReadingProfile())
        val message = Message(role = "assistant", text = "我把茶放在窗边。", replyStats = mapOf(0 to ReplyStats(128, 2400)))
        ui.setContent { MioTheme { BookMessagePage(message, message.text, card, null, Settings(readingProfiles = listOf(flags.value)), message.text, {}, {}, {}) } }
        ui.onNodeWithContentDescription("回复统计").assertDoesNotExist()
        ui.runOnIdle { flags.value = flags.value.copy(showReplyTokens = true) }
        ui.onNodeWithContentDescription("回复统计").performClick()
        ui.onNodeWithText("输出 Token · 128").assertIsDisplayed()
        ui.onNodeWithText("回复耗时", substring = true).assertDoesNotExist()
        ui.runOnIdle { flags.value = flags.value.copy(showReplyDuration = true) }
        ui.onNodeWithText("回复耗时 · 2.4 秒").assertIsDisplayed()
        val screenshot = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        java.io.File(context.filesDir, "feedback/16-reading-stats.png").outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
    @Test fun regex() {
        chat(Message(role = "assistant", text = "天气描述"))
        ui.onNodeWithText("雨刚停，窗边透进了阳光。").assertExists()
        snapshot("06-regex-result")
    }
}
