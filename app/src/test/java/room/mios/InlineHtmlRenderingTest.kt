package room.mios

import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class InlineHtmlRenderingTest {
    @Test fun chineseStoryEmphasis() {
        val source = "测试测试*这孩子，怕是吓坏了。*她想。*可这又算什么呢？*测试测试"
        val doc = Jsoup.parse(ReaderDocument.html(source, ReadingProfile()))
        assertEquals(listOf("这孩子，怕是吓坏了。", "可这又算什么呢？"), doc.select("p > em").eachText())
        val card = "<HiddenSNS>\n<details><summary>**[天眼]**</summary>\n<body>\n姓名:林筱\n<body>\n</details>\n</HiddenSNS>"
        assertEquals("[天眼]", Jsoup.parse(ReaderDocument.html(card, ReadingProfile())).select("details > summary > strong").text())
    }
    private fun render(info: String, literal: String) = ReaderDocument.html("```$info\n$literal\n```", ReadingProfile())
    private val card = "<!DOCTYPE html><html><head><style>.card{color:red}</style></head><body><div class=card>选项</div><script>window.cardReady=true</script></body></html>"

    @Test fun customWrappersPreserveStatusFencesAndFollowingProse() {
        val status = "『 星期二 』\n# 年龄: 28\n装备: <徽章>"
        for (tag in listOf("StatusBlock", "scene-state")) {
            val text = "正文\n\n<$tag>\n```json\n$status\n```\n</$tag>\n**后续**"
            val doc = Jsoup.parse(ReaderDocument.html(text, ReadingProfile()))
            assertEquals(status + "\n", doc.selectFirst("$tag > pre > code")?.wholeText())
            assertEquals("后续", doc.select("body > p > strong").text())
            val disabled = Jsoup.parse(ReaderDocument.html(text, ReadingProfile(), cardUi = false))
            assertNull(disabled.selectFirst("$tag > pre"))
        }
    }

    @Test fun unlabelledDocumentPreservesRealNodes() {
        val html = render("", card)
        val doc = Jsoup.parse(html)
        assertTrue(doc.select("pre > code").isEmpty()); assertFalse(html.contains("&lt;div"))
        assertEquals("选项", doc.select("div.card").text())
        assertTrue(doc.select("style:not(#room-reading-style)").any { it.data().contains(".card") })
        assertTrue(doc.select("script").any { it.data().contains("window.cardReady=true") })
    }

    @Test fun explicitAliasesAndWhitespaceUseSameClassification() {
        listOf("html", "HTML", "html5", "htm", "xhtml", "svg", "HTML\tpreview").forEach {
            assertEquals(FenceKind.HTML, fenceKind(it, card))
            assertEquals("选项", Jsoup.parse(render(it, card)).select("div.card").text())
        }
        listOf("css", "scss", "less").forEach { assertEquals(FenceKind.CSS, fenceKind(it, "")) }
        listOf("js", "javascript", "mjs", "cjs").forEach { assertEquals(FenceKind.JS, fenceKind(it, "")) }
    }

    @Test fun ordinaryCodeAndUnsupportedLanguagesStayEscaped() {
        listOf("python", "kotlin", "xml", "vue").forEach {
            val doc = Jsoup.parse(render(it, card))
            assertEquals(card + "\n", doc.selectFirst("pre > code")!!.wholeText())
            assertTrue(doc.select("div.card").isEmpty())
        }
        listOf("window.x = '<div>text</div>';", ".card{color:red}", "{\"x\":1}", "普通文本", "<div>示例</div>", "<T> value").forEach {
            assertEquals(FenceKind.CODE, fenceKind("", it))
            assertEquals(it + "\n", Jsoup.parse(render("", it)).selectFirst("pre > code")!!.wholeText())
        }
    }

    @Test fun unlabelledFragmentsRequireConservativeHtmlEvidence() {
        listOf("<div><span>内容</span></div>", "<style>.card{color:red}</style>", "<script>window.x=1</script>").forEach {
            assertEquals(FenceKind.HTML, fenceKind("", it))
            assertTrue(Jsoup.parse(render("", it)).select("pre > code").isEmpty())
        }
        assertEquals(FenceKind.CODE, fenceKind("", "介绍 <div><span>内容</span></div>"))
    }

    @Test fun cssAndJavascriptProduceOnlyTheirOwnUserNodes() {
        val baseline = Jsoup.parse(ReaderDocument.html("", ReadingProfile()))
        val css = Jsoup.parse(render("css", ".card{color:red}"))
        assertEquals(baseline.select("style").size + 1, css.select("style").size)
        assertEquals(baseline.select("script").size, css.select("script").size)
        assertTrue(css.select("pre, div").isEmpty())
        val js = Jsoup.parse(render("js", "window.x=1"))
        assertEquals(baseline.select("script").size + 1, js.select("script").size)
        assertEquals(baseline.select("style").size, js.select("style").size)
        assertTrue(js.select("pre, div").isEmpty())
    }

    @Test fun javascriptClosingTagLiteralCannotEscapeScript() {
        val doc = Jsoup.parse(render("js", "const end='</ScRiPt><div id=escaped>bad</div>'; window.after=true;"))
        assertNull(doc.getElementById("escaped"))
        val script = doc.select("script").last()!!.data()
        assertTrue(script.contains("<\\/script>")); assertTrue(script.contains("window.after=true"))
        assertEquals(2, doc.select("script").size)
    }

    @Test fun realPresetKeepsActionCardAndOriginalMessage() {
        val file = listOf(File("src/main/assets/presets/rong-rhea-v8.json"), File("app/src/main/assets/presets/rong-rhea-v8.json")).first { it.exists() }
        val preset = TavernPresets.read(file.readText(), "RONG V8")
        val original = "前文\n<w2g>1. 推开书店的门\n2. 留在窗边</w2g>\n后文"
        val display = TavernRegex.apply(original, preset.regexScripts, 2, true, depth = 0, macros = TavernMacros(mapOf("char" to "Mio", "user" to "我")))
        assertTrue(display.contains("<!DOCTYPE html>")); assertTrue(display.contains("<script")); assertTrue(display.contains("行動選項"))
        val doc = Jsoup.parse(ReaderDocument.html(display, ReadingProfile()))
        assertTrue(doc.select("pre > code").isEmpty())
        assertTrue(doc.getElementById("rawData")!!.text().contains("推开书店的门"))
        assertTrue(doc.select("script").any { it.data().contains("DOMContentLoaded") })
        assertEquals("前文\n<w2g>1. 推开书店的门\n2. 留在窗边</w2g>\n后文", original)
        assertNotEquals(original, display)
    }

    @Test fun reloadOnlyForFirstLoadOrLiveCompletion() {
        listOf(false, true).forEach { previous -> listOf(false, true).forEach { live -> assertTrue(shouldReloadPage(false, previous, live)) } }
        assertFalse(shouldReloadPage(true, false, false))
        assertFalse(shouldReloadPage(true, false, true))
        assertFalse(shouldReloadPage(true, true, true))
        assertTrue(shouldReloadPage(true, true, false))
    }
}
