package room.mios

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class ReadingAppearanceTest {
    @Test fun levelFourHeadingCanContainItalicAndBoldMarkdown() {
        val doc = org.jsoup.Jsoup.parse(ReaderDocument.html("#### *文字*\n\n#### **标题**\n\n正文", ReadingProfile()))
        assertEquals("文字", doc.selectFirst("h4 > em")?.text())
        assertEquals("标题", doc.selectFirst("h4 > strong")?.text())
        assertEquals("正文", doc.selectFirst("p")?.text())
    }
    @Test fun refreshedDefaultsApplyOnlyWhenThereIsNoSavedAppearance() {
        val fresh = Settings().activeReadingProfile()
        assertEquals(16f, fresh.fontSize)
        assertEquals(1.5f, fresh.lineHeight)
        assertEquals(14f, fresh.paragraphSpacing)
        val old = fresh.copy(fontSize = 18f, lineHeight = 1.85f, paragraphSpacing = 14f)
        val saved = Settings().withReadingProfile(old, true)
        assertEquals(old, codec.decodeFromString<Settings>(codec.encodeToString(saved)).activeReadingProfile())
    }

    @Test fun legacyPreferencesKeepTypographyWhenCreatingFirstProfile() {
        val old = codec.decodeFromString<Settings>("""{"fontSize":23,"lineHeight":2.1}""")
        assertEquals(23f, old.activeReadingProfile().fontSize)
        assertEquals(2.1f, old.activeReadingProfile().lineHeight)
    }

    @Test fun profilesCanBeCopiedActivatedRenamedAndDeletedWithoutChangingAiSettings() {
        val base = Settings(model = "local-config-model", temperature = .6)
        val custom = base.activeReadingProfile().copy(id = "night", name = "夜读", showPortrait = false, fontSize = 22f, textColor = "#443355", paddingLeft = 38f)
        val added = base.withReadingProfile(custom, false)
        assertEquals("default", added.activeReadingProfile().id)
        val active = added.activateReadingProfile("night")
        assertEquals(22f, active.fontSize)
        assertEquals(base.model, active.model)
        assertEquals(base.temperature, active.temperature, 0.0)
        val renamed = active.withReadingProfile(custom.copy(name = "雨夜"), false)
        assertEquals("雨夜", renamed.activeReadingProfile().name)
        assertEquals("default", renamed.withoutReadingProfile("night").activeReadingProfile().id)
    }

    @Test fun allAppearanceSettingsAndImportedAssetReferencesRoundTrip() {
        val custom = ReadingProfile(id = "custom", name = "自选", backgroundId = "photo", fontId = "font", portraitBySpeaker = false, portraitX = .2f, portraitY = .4f, portraitAlpha = .6f, portraitScale = .8f, firstLineIndent = 1f, letterSpacing = 2f, paragraphSpacing = 28f, fontWeight = 500, dialogueWeight = 600, italicWeight = 300, boldWeight = 800)
        val value = Settings(readingBackgrounds = listOf(ReadingBackground("photo", "窗边", "image-data")), readingFonts = listOf(ReadingFont("font", "自选宋体", "font.font"))).withReadingProfile(custom, true)
        assertEquals(value, codec.decodeFromString<Settings>(codec.encodeToString(value)))
    }

    @Test fun lastProfileAndDuplicateNamesAreProtected() {
        assertThrows(IllegalArgumentException::class.java) { Settings().withoutReadingProfile("default") }
        assertThrows(IllegalArgumentException::class.java) { Settings().withReadingProfile(ReadingProfile(id = "copy", name = "雾光"), true) }
    }

    @Test fun markdownHtmlCssAndScriptsRemainRenderableAndDialogueStylesAreSeparate() {
        val source = "“你好，**Mio**。” *雨停了*\n\n```html\n<div id=scene>书店</div><style>#scene{animation:pulse 1s infinite}</style><script>window.localAnimation=true;</script>\n```"
        val html = ReaderDocument.html(source, ReadingProfile(dialogueColor = "#123456", boldWeight = 800))
        val doc = org.jsoup.Jsoup.parse(html)
        assertEquals("Mio", doc.selectFirst("strong")?.text())
        assertEquals("雨停了", doc.selectFirst("em")?.text())
        assertTrue(doc.select(".room-dialogue").isNotEmpty())
        assertTrue(html.contains("window.localAnimation=true"))
        assertTrue(html.contains("animation:pulse"))
        assertTrue(html.contains("connect-src data: blob:"))
        assertTrue(html.contains("font-weight:800"))
    }

    @Test fun dialogueDetectionNeverRewritesScriptStringsOrCodeExamples() {
        val source = "<script>window.text='“keep script”';</script>\n\n`“keep code”`\n\n“正文对白”"
        val doc = org.jsoup.Jsoup.parse(ReaderDocument.html(source, ReadingProfile()))
        assertTrue(doc.select("script").html().contains("“keep script”"))
        assertEquals("“keep code”", doc.selectFirst("code")?.text())
        assertEquals("“正文对白”", doc.selectFirst(".room-dialogue")?.text())
    }
}
