package room.mios

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import android.webkit.WebView
import android.view.View
import android.view.ViewGroup
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlinx.serialization.encodeToString

class BookReaderTest {
    @get:Rule val ui = createComposeRule()
    private var character = Character(id = "reader-character", name = "Mio")
    private var persona = Persona(id = "reader-persona", name = "你")
    private val story = mutableStateOf(Story(id = "reader", characterId = character.id, title = "雨后的书店", messages = listOf(
        Message(id = "a", role = "assistant", text = "门上的风铃轻轻响了一声。"),
        Message(id = "b", role = "user", text = "我收起伞，在窗边坐下。"),
        Message(id = "c", role = "assistant", text = "我刚好泡了茶。")
    )))
    private val generating = mutableStateOf(false)
    private val live = mutableStateOf("")
    private val draft = mutableStateOf("")
    private var stopped = false

    private fun open() {
        ui.setContent { MioTheme {
            RoomBackdrop { BookReader(story.value, character, persona, defaultPreset(), Settings(), live.value, generating.value, !generating.value, draft.value, { draft.value = it }, {}, {}, {}, {}, { stopped = generating.value }) }
        } }
    }

    @Test fun sceneTimeInReaderWebView() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val card = org.json.JSONObject(context.assets.open("cards/m-Build_.json").bufferedReader().use { it.readText() }).getJSONObject("data")
        story.value = story.value.copy(messages = listOf(Message(role = "assistant", text = "她顿了顿" + card.getJSONArray("alternate_greetings").getString(1).substringAfterLast("她顿了顿"))))
        open()
        awaitText("2020年4月6日")
        assertEquals("true", evaluate("document.querySelector('time.room-scene-time').innerText.includes('赤羽·廉租公寓走廊')"))
        snapshot("mios-0.5.43-scene")
    }

    @Test fun greetingWithEmojiKeepsEmphasisAndParagraphIndent() {
        val source = """
            <content>
            ***测试~测试🥰测试🥵测试💋👅💧，测试~***
            ~~删除线示例~~
            窗外的雨停了，展厅里安静下来。她收起手里的书，转身看向门口。
            我停在一枚巨大的化石面前，抬头看了许久。
            </content>
        """.trimIndent()
        character = character.copy(greeting = source)
        story.value = story.value.copy(messages = listOf(Message(role = "assistant", text = source)))
        open()
        awaitText("测试~测试")
        assertEquals("true", evaluate("""(() => {
            const bold = document.querySelector('em strong, strong em');
            if (!bold || getComputedStyle(bold).fontStyle !== 'italic') return false;
            if (bold.querySelector('del') || !bold.textContent.endsWith('~')) return false;
            const deleted = document.querySelector('del');
            if (deleted?.textContent !== '删除线示例' || !getComputedStyle(deleted).textDecorationLine.includes('line-through')) return false;
            for (let e = bold; e; e = e.parentElement)
                if (getComputedStyle(e).textDecorationLine.includes('line-through')) return false;
            const paragraphs = [...document.querySelectorAll('p')].filter(p => p.textContent.trim());
            return paragraphs.length >= 3 && paragraphs.every(p => parseFloat(getComputedStyle(p).textIndent) > 0);
        })()"""))
        snapshot("opening-literal-tildes")
    }

    @Test fun swipesDirectoryAndLastPageNavigateRealMessages() {
        open()
        ui.onNodeWithText("03 / 03").assertIsDisplayed()
        ui.onNodeWithTag("book-pages").performTouchInput { swipeRight() }
        ui.onNodeWithText("02 / 03").assertIsDisplayed()
        ui.onNodeWithText("你 · 回应").assertIsDisplayed()
        ui.onNodeWithContentDescription("回到最后一页").performClick()
        ui.onNodeWithText("03 / 03").assertIsDisplayed()
        ui.onNodeWithContentDescription("阅读目录").performClick()
        ui.onNodeWithText("01").performClick()
        ui.onNodeWithText("01 / 03").assertIsDisplayed()
        ui.onNodeWithTag("book-pages").performTouchInput { swipeLeft() }
        ui.onNodeWithText("02 / 03").assertIsDisplayed()
    }

    @Test fun appendedPagesAdvanceButStreamingDoesNotStealHistoryReading() {
        open()
        ui.runOnIdle { story.value = story.value.copy(messages = story.value.messages + Message(id = "d", role = "user", text = "你在读什么？")) }
        ui.onNodeWithText("04 / 04").assertIsDisplayed()
        ui.runOnIdle {
            generating.value = true
            story.value = story.value.copy(messages = story.value.messages + Message(id = "e", role = "assistant", text = "", status = "running"))
            live.value = "一本关于雨的书。"
        }
        ui.onNodeWithText("05 / 05").assertIsDisplayed()
        awaitText("一本关于雨的书。")
        ui.onNodeWithTag("book-pages").performTouchInput { swipeRight() }
        ui.runOnIdle { live.value = "一本关于雨的书。他轻轻合上书页。" }
        ui.onNodeWithText("04 / 05").assertIsDisplayed()
        ui.onNodeWithContentDescription("停止生成").performClick()
        ui.runOnIdle { assertTrue(stopped); generating.value = false }
        ui.onNodeWithContentDescription("发送").assertExists()
    }

    @Test fun longPageScrollsVerticallyWithoutChangingMessagePage() {
        story.value = story.value.copy(messages = listOf(Message(id = "long", role = "assistant", text = (1..60).joinToString("\n\n") { "第${it}段，窗外的雨渐渐停了。" })))
        open()
        awaitText("第60段")
        ui.onNodeWithTag("book-body-long").performTouchInput { swipeUp() }
        ui.onNodeWithText("01 / 01").assertIsDisplayed()
        assertTrue(evaluate("window.scrollY").trim().toFloat() > 0f)
    }

    @Test fun centerTapExpandsBodyAndRestoresBarsWithoutLosingScroll() {
        story.value = story.value.copy(messages = listOf(Message(id = "full", role = "assistant", text = (1..70).joinToString("\n\n") { "第${it}段，安静地读下去。" })))
        open()
        awaitText("第70段")
        val normalHeight = ui.onNodeWithTag("book-body-full").fetchSemanticsNode().boundsInRoot.height
        ui.onNodeWithTag("book-body-full").performTouchInput { swipeUp() }
        ui.waitUntil(5_000) { evaluate("window.scrollY>50") == "true" }
        ui.onNodeWithTag("book-body-full").performTouchInput { click(center) }
        ui.onNodeWithContentDescription("故事菜单").assertDoesNotExist()
        ui.onNodeWithContentDescription("发送").assertDoesNotExist()
        val fullHeight = ui.onNodeWithTag("book-body-full").fetchSemanticsNode().boundsInRoot.height
        assertTrue("Body must occupy space freed by bars", fullHeight > normalHeight + 100)
        assertTrue(evaluate("window.scrollY>50") == "true")
        snapshot("book-immersive")
        ui.onNodeWithTag("book-body-full").performTouchInput { click(center) }
        ui.onNodeWithContentDescription("故事菜单").assertIsDisplayed()
        ui.onNodeWithContentDescription("发送").assertIsDisplayed()
        org.junit.Assert.assertEquals(normalHeight, ui.onNodeWithTag("book-body-full").fetchSemanticsNode().boundsInRoot.height, 2f)
        snapshot("book-bars-restored")
    }

    @Test fun streamingPatchesExistingDocumentAndKeepsManualReadingPosition() {
        val initial = (1..65).joinToString("\n\n") { "第${it}段，故事仍在继续。" }
        story.value = story.value.copy(messages = listOf(Message(id = "stream", role = "assistant", text = "", status = "running")))
        generating.value = true
        live.value = initial
        open()
        awaitText("第65段")
        evaluate("window.readerSentinel=42;window.firstParagraph=document.querySelector('p');")
        ui.onNodeWithTag("book-body-stream").performTouchInput { swipeUp() }
        ui.waitUntil(5_000) { evaluate("window.scrollY>80") == "true" }
        // Native WebView flings outlive Compose idling; wait before measuring the anchor.
        var lastY = -1
        var stableSince = android.os.SystemClock.uptimeMillis()
        ui.waitUntil(10_000) {
            val y = evaluate("window.scrollY").toDouble().toInt()
            if (y != lastY) { lastY = y; stableSince = android.os.SystemClock.uptimeMillis() }
            android.os.SystemClock.uptimeMillis() - stableSince > 350
        }
        evaluate("window.scrollTo(0,400)")
        val anchor = evaluate("window.scrollY").toDouble().toInt()
        for (i in 1..8) {
            ui.runOnIdle { live.value = initial + "\n\n#### *新写下的文字*\n\n" + "后续正文".repeat(i * 10) }
            awaitText("后续正文".repeat(i * 10))
        }
        assertTrue(evaluate("window.readerSentinel===42 && window.firstParagraph===document.querySelector('p')") == "true")
        val after = evaluate("window.scrollY").toDouble().toInt()
        assertTrue("Reading position changed from $anchor to $after", kotlin.math.abs(after - anchor) < 8)
        assertTrue(evaluate("document.querySelector('h4 > em').textContent==='新写下的文字'") == "true")
        val before = evaluate("window.scrollY").toDouble().toInt()
        ui.onNodeWithTag("book-body-stream").performTouchInput { swipeUp() }
        ui.waitUntil(5_000) { evaluate("window.scrollY").toDouble().toInt() > before + 50 }
        ui.onNodeWithContentDescription("停止生成").assertIsDisplayed()
        ui.runOnIdle {
            val final = story.value.messages.single().copy(text = live.value + "\n\n本页已完成", status = "complete")
            story.value = story.value.copy(messages = listOf(final))
            generating.value = false
        }
        awaitText("本页已完成")
        ui.waitUntil(5_000) { evaluate("window.scrollY").toDouble().toInt() > before }
        assertEquals("true", evaluate("window.readerSentinel===42 && window.firstParagraph===document.querySelector('p')"))
        snapshot("book-stream-reading")
    }

    @Test fun deletingCurrentLastPageAndEmptyConversationRemainNavigable() {
        open()
        ui.runOnIdle { story.value = story.value.copy(messages = story.value.messages.dropLast(1)) }
        ui.onNodeWithText("02 / 02").assertIsDisplayed()
        ui.runOnIdle { story.value = story.value.copy(messages = emptyList()) }
        ui.onNodeWithText("00 / 00").assertIsDisplayed()
        ui.onNodeWithContentDescription("回到最后一页").assertIsNotEnabled()
        ui.onNodeWithContentDescription("发送").assertIsNotEnabled()
    }

    @Test fun realPortraitsStayWithTheirOwnerAcrossNavigationAndNewReplies() {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        fun avatar(name: String) = assets.open(name).use { java.util.Base64.getEncoder().encodeToString(it.readBytes()) }
        character = character.copy(avatarPng = avatar("reader-character.jpeg"))
        persona = persona.copy(avatarPng = avatar("reader-user.jpeg"))
        open()
        ui.onNodeWithTag("book-avatar-c").assertIsDisplayed()
        snapshot("book-character-portrait")
        val charStamp = ui.onNodeWithTag("book-avatar-c").captureToImage()
        ui.onNodeWithTag("book-pages").performTouchInput { swipeRight() }
        ui.onNodeWithTag("book-avatar-b").assertIsDisplayed()
        snapshot("book-user-portrait")
        val userStamp = ui.onNodeWithTag("book-avatar-b").captureToImage()
        ui.onNodeWithContentDescription("阅读目录").performClick()
        ui.onNodeWithText("01").performClick()
        ui.onNodeWithTag("book-avatar-a").assertIsDisplayed()
        assertSamePortrait(charStamp, ui.onNodeWithTag("book-avatar-a").captureToImage())
        ui.runOnIdle { story.value = story.value.copy(messages = story.value.messages + Message(id = "d", role = "user", text = "你在读什么？")) }
        ui.onNodeWithText("04 / 04").assertIsDisplayed()
        assertSamePortrait(userStamp, ui.onNodeWithTag("book-avatar-d").captureToImage())
        ui.runOnIdle {
            generating.value = true
            live.value = "一本关于雨的书。"
            story.value = story.value.copy(messages = story.value.messages + Message(id = "e", role = "assistant", text = "", status = "running"))
        }
        ui.onNodeWithText("05 / 05").assertIsDisplayed()
        assertSamePortrait(charStamp, ui.onNodeWithTag("book-avatar-e").captureToImage())
        snapshot("book-character-streaming")
    }

    private fun webView(): WebView {
        var result: WebView? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).first()
            fun visit(view: View) {
                if (view is WebView && view.getGlobalVisibleRect(android.graphics.Rect())) result = view
                if (view is ViewGroup) for (i in 0 until view.childCount) visit(view.getChildAt(i))
            }
            visit(activity.window.decorView)
        }
        return result ?: error("Visible reader WebView missing")
    }

    private fun evaluate(script: String): String {
        val result = AtomicReference<String>()
        val done = CountDownLatch(1)
        val view = webView()
        InstrumentationRegistry.getInstrumentation().runOnMainSync { view.evaluateJavascript(script) { result.set(it); done.countDown() } }
        assertTrue(done.await(5, TimeUnit.SECONDS))
        return result.get()
    }

    private fun awaitText(text: String) {
        val literal = codec.encodeToString(text)
        ui.waitUntil(10_000) { evaluate("document.body && document.body.innerText.includes($literal)") == "true" }
    }

    @Test fun localJavascriptAnimationMarkdownAndTypographyRunWithoutNativeOrNetworkAccess() {
        val source = """
            “雨停了。” *轻轻翻页* **故事继续**

            <status_bar>
            「日文」 "英文" ***你好***
            </status_bar>

            ```html
            <button id="button" onclick="this.textContent='已回应'">回应</button>
            <div id="animated">光影</div>
            <style>@keyframes pulse{from{opacity:.4}to{opacity:1}}#animated{animation:pulse .3s infinite alternate}</style>
            <script>window.ticks=0;setInterval(function(){window.ticks++},50);</script>
            ```
        """.trimIndent()
        val profile = ReadingProfile(dialogueColor = "#123456", boldWeight = 800, letterSpacing = 2f)
        ui.setContent { MioTheme { ReaderWebContent(source, profile, emptyList(), androidx.compose.ui.Modifier.fillMaxSize()) } }
        awaitText("光影")
        ui.waitUntil(5_000) { evaluate("window.ticks>1") == "true" }
        assertTrue(evaluate("getComputedStyle(document.getElementById('animated')).animationName").contains("pulse"))
        assertTrue(evaluate("getComputedStyle(document.querySelector('.room-dialogue')).color").contains("18, 52, 86"))
        assertTrue(evaluate("getComputedStyle(document.querySelector('strong')).fontWeight").contains("800"))
        assertTrue(evaluate("document.querySelectorAll('status_bar .room-dialogue').length === 2") == "true")
        assertTrue(evaluate("getComputedStyle(document.querySelector('status_bar em strong')).fontStyle === 'italic'") == "true")
        evaluate("document.getElementById('button').click()")
        awaitText("已回应")
        val view = webView()
        InstrumentationRegistry.getInstrumentation().runOnMainSync { assertTrue(view.settings.blockNetworkLoads); assertTrue(!view.settings.allowFileAccess); assertTrue(!view.settings.allowContentAccess) }
        snapshot("book-local-js")
    }

    @Test fun unlabelledHtmlFenceRendersInteractiveUi() {
        val source = """
            “来看看这张卡片。”

            ```
            <div id="card">窗边的茶已经泡好了</div>
            <style>#card{background-color:rgb(232,224,240);border-radius:12px;padding:16px;}</style>
            <script>document.addEventListener('DOMContentLoaded',function(){window.cardInit=(window.cardInit||0)+1;});</script>
            ```
        """.trimIndent()
        ui.setContent { MioTheme { ReaderWebContent(source, ReadingProfile(), emptyList(), Modifier.fillMaxSize()) } }
        awaitText("窗边的茶已经泡好了")
        ui.waitUntil(10_000) { evaluate("document.readyState==='complete' && window.cardInit>=1") == "true" }
        assertTrue(evaluate("document.querySelector('pre code')===null") == "true")
        assertTrue(evaluate("!!document.getElementById('card')") == "true")
        assertTrue(evaluate("document.body.innerText.includes('窗边的茶已经泡好了')") == "true")
        assertTrue(evaluate("(function(){var color=getComputedStyle(document.getElementById('card')).backgroundColor;return color!=='rgba(0, 0, 0, 0)' && color!=='transparent';})()") == "true")
        assertTrue(evaluate("window.cardInit>=1") == "true")
        snapshot("book-unlabelled-html")
    }

    @Test fun streamedWidgetInitializesAfterGenerationCompletes() {
        var text by mutableStateOf("“稍等，卡片还在生成中。”")
        var live by mutableStateOf(true)
        val finalText = """
            “卡片已经准备好了。”

            ```
            <div id="built"></div>
            <script>document.addEventListener('DOMContentLoaded',function(){var d=document.createElement('div');d.id='ready';d.textContent='已初始化';document.body.appendChild(d);})</script>
            ```
        """.trimIndent()
        ui.setContent { MioTheme { ReaderWebContent(text, ReadingProfile(), emptyList(), Modifier.fillMaxSize(), live = live) } }
        awaitText("卡片还在生成中")
        // Finish the first page load before inserting a DOMContentLoaded listener.
        ui.waitUntil(10_000) { evaluate("document.readyState==='complete'") == "true" }
        ui.runOnIdle { text = finalText; live = false }
        awaitText("已初始化")
        ui.waitUntil(10_000) { evaluate("document.readyState==='complete' && !!document.getElementById('ready')") == "true" }
        assertTrue(evaluate("!!document.getElementById('ready')") == "true")
        assertTrue(evaluate("document.body.innerText.includes('已初始化')") == "true")
        assertTrue(evaluate("document.querySelector('pre code')===null") == "true")
        snapshot("book-stream-widget")
    }

    @Test fun moonCheeseReviewStaysHiddenWhileStreamingAndAfterCompletion() {
        val preset = InstrumentationRegistry.getInstrumentation().targetContext.bundledChocochipPreset()
        val review = "## Approved\n\n### Pre-analysis\n- Thinking Intensity: Low."
        var source by mutableStateOf(review)
        ui.setContent {
            val message = Message(role = "assistant", text = source, displayPresetId = preset.id)
            val display = displayMessageText(message, source, 0, 0, preset, listOf(preset), character, persona)
            ReaderWebContent(display.ifBlank { "等待正文" }, ReadingProfile(), emptyList(), Modifier.fillMaxSize(), live = source == review)
        }
        awaitText("等待正文")
        ui.runOnIdle { source = "$review\n\n### Main Response\n\n正文\n\n## # *啪——啪——啪——*" }
        awaitText("啪——啪——啪——")
        assertEquals("false", evaluate("document.body.innerText.includes('Pre-analysis')"))
        assertEquals("true", evaluate("document.querySelector('h2').textContent==='啪——啪——啪——'"))
    }

    @Test fun realPresetActionCardKeepsReadingTypography() {
        val text = InstrumentationRegistry.getInstrumentation().targetContext.assets.open("presets/rong-rhea-v8.json").bufferedReader().use { it.readText() }
        val preset = TavernPresets.read(text, "RONG V8")
        val original = "前文\n<w2g>A：推开书店的门：结账离开\nB：留在窗边：继续看书</w2g>\n后文"
        val display = TavernRegex.apply(original, preset.regexScripts, placement = 2, display = true, depth = 0, macros = TavernMacros(mapOf("char" to "Mio", "user" to "我")))
        val profile = ReadingProfile(textColor = "#332233")
        ui.setContent { MioTheme { ReaderWebContent(display, profile, emptyList(), Modifier.fillMaxSize()) } }
        awaitText("行動選項")
        ui.waitUntil(10_000) { evaluate("document.readyState==='complete' && document.fonts.status==='loaded'") == "true" }
        assertTrue(evaluate("document.querySelector('pre code')===null") == "true")
        assertTrue(evaluate("!!document.getElementById('rawData') && document.getElementById('rawData').textContent.includes('推开书店的门')") == "true")
        assertTrue(evaluate("(function(){var p=document.querySelector('p');return !!p && !p.closest('#rawData') && p.textContent.includes('前文');})()") == "true")
        assertTrue(evaluate("getComputedStyle(document.querySelector('p')).color === 'rgb(51, 34, 51)'") == "true")
        assertTrue(evaluate("getComputedStyle(document.body).fontFamily.includes('RoomReader')") == "true")
        assertTrue(evaluate("document.body.innerText.includes('行動選項')") == "true")
        snapshot("book-real-preset-card")
    }

    private fun snapshot(name: String) {
        ui.waitUntil(10_000) { evaluate("document.readyState==='complete' && document.fonts.status==='loaded'") == "true" }
        val folder = File(InstrumentationRegistry.getInstrumentation().targetContext.filesDir, "reader-snapshots").apply { mkdirs() }
        File(folder, "$name.png").outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun assertSamePortrait(expected: androidx.compose.ui.graphics.ImageBitmap, actual: androidx.compose.ui.graphics.ImageBitmap) {
        org.junit.Assert.assertEquals(expected.width, actual.width)
        org.junit.Assert.assertEquals(expected.height, actual.height)
        val a = expected.toPixelMap()
        val b = actual.toPixelMap()
        // Compare the lower portrait area, outside the changing page text and page counter.
        for (y in actual.height / 2 until actual.height step 12) for (x in 0 until actual.width step 12) {
            val c = a[x, y]; val d = b[x, y]
            assertTrue("Portrait pixel changed at $x,$y", kotlin.math.abs(c.red - d.red) < .015f && kotlin.math.abs(c.green - d.green) < .015f && kotlin.math.abs(c.blue - d.blue) < .015f)
        }
    }
}
