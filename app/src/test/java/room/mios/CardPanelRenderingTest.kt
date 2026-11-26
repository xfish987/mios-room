package room.mios

import kotlinx.serialization.json.*
import org.jsoup.Jsoup
import org.junit.Assert.*
import org.junit.Test

class CardPanelRenderingTest {
    private val panel = """
        <!DOCTYPE html><html><head>
        <link rel="stylesheet" href="https://cdnjs.cloudflare.com/ajax/libs/font-awesome/6.5.1/css/all.min.css">
        <style>body{background:#060911;color:#f1f5f9}.hud{border:1px solid #00f2fe}</style>
        </head><body><div class="hud">“面板” <i class="fa-solid fa-heart"></i></div>
        <script>window.panelReady=true</script></body></html>
    """.trimIndent()

    private fun render(bridge: String = "") = ReaderDocument.html("```html\n$panel\n```", ReadingProfile(), bridge)

    @Test fun cardPanelKeepsItsOwnThemeAndScripts() {
        val html = render()
        val doc = Jsoup.parse(html)
        assertTrue(doc.select("style").any { it.data().contains("#060911") })
        assertTrue(doc.select("script").any { it.data().contains("panelReady") })
        assertTrue(doc.select("div.hud").isNotEmpty())
        assertTrue("reader guard must not override a card body", doc.getElementById("room-reading-guard") == null)
        assertTrue("dialogue styling must not rewrite panel text", doc.select("div.hud span.room-dialogue").isEmpty())
        assertTrue(html.contains("https://mio.local/assets/fontawesome/css/all.min.css"))
    }

    @Test fun bridgeRunsBeforePanelScriptsAndEscapesClosingTags() {
        val bridge = "window.__MIO__={\"character\":\"测试\"};window.bridgeReady=true;const end='</script>';"
        val doc = Jsoup.parse(render(bridge))
        val scripts = doc.select("script")
        val bridgeIndex = scripts.indexOfFirst { it.id() == "mio-tavern-bridge" }
        assertTrue(bridgeIndex >= 0)
        assertTrue(scripts[bridgeIndex].data().contains("window.bridgeReady=true"))
        assertTrue(scripts[bridgeIndex].data().contains("<\\/script>"))
        assertNull("a closing tag in the bridge must not create DOM", doc.selectFirst("div#escaped"))
    }

    @Test fun realCardGuideRewritesIconCssToBundledAsset() {
        val file = listOf(java.io.File("src/main/assets/cards/v3.3.5.json"), java.io.File("app/src/main/assets/cards/v3.3.5.json")).first { it.exists() }
        val card = codec.parseToJsonElement(file.readText(Charsets.UTF_8)).jsonObject
        val scripts = card["data"]!!.jsonObject["extensions"]!!.jsonObject["regex_scripts"]!!.jsonArray
        val guide = scripts.first { it.jsonObject["scriptName"]!!.jsonPrimitive.content.contains("游玩指南") }.jsonObject["replaceString"]!!.jsonPrimitive.content
        val html = ReaderDocument.html(guide, ReadingProfile())
        assertTrue(html.contains("https://mio.local/assets/fontawesome/css/all.min.css"))
        assertFalse(html.contains("cdnjs.cloudflare.com/ajax/libs/font-awesome"))
    }

    @Test fun ordinaryMarkdownStillUsesReaderTypography() {
        val doc = Jsoup.parse(ReaderDocument.html("“你好，”她说。\n\n正文", ReadingProfile()))
        assertNotNull(doc.getElementById("room-reading-guard"))
        assertTrue(doc.select("span.room-dialogue").isNotEmpty())
    }
}
