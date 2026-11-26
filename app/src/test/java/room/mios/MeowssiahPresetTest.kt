package room.mios

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class MeowssiahPresetTest {
    private fun asset(): File = listOf(File("src/main/assets/presets/meowssiah-2.1.7.json"), File("app/src/main/assets/presets/meowssiah-2.1.7.json")).first { it.exists() }
    private fun preset(): Preset = TavernPresets.read(asset().readText(), "Meowssiah").copy(id = BUNDLED_MEOWSSIAH_ID)

    @Test fun everyBundledRegexCompilesForTheJavaEngine() {
        preset().regexScripts.forEach { rule ->
            assertNull("${rule.str("scriptName")}: ${TavernRegex.error(rule)}", TavernRegex.error(rule))
        }
    }

    @Test fun thinkingIsStrippedOutboundAndHiddenOnDisplay() {
        val scripts = preset().regexScripts
        val raw = "[18:04] 在。<think_nya>先想想</think_nya>\n[18:05] 你到了说一声。"
        val outbound = TavernRegex.apply(raw, scripts, 2, display = false)
        assertFalse(outbound.contains("先想想"))
        assertTrue(outbound.contains("[18:04] 在。"))
        val display = TavernRegex.apply(raw, scripts, 2, display = true)
        assertFalse(display.contains("先想想"))
    }

    @Test fun summaryCommentBackgroundAndInnerVoiceBecomeLocalDetails() {
        val scripts = preset().regexScripts
        val summary = "<summary>她抬头看了你一眼。</summary>"
        val shown = TavernRegex.apply(summary, scripts, 2, display = true)
        assertTrue(shown.contains("<details"))
        assertTrue(shown.contains("剧情场记"))
        assertTrue(shown.contains("她抬头看了你一眼。"))

        val comment = "<comment>猫猫说晚安喵</comment>"
        assertTrue(TavernRegex.apply(comment, scripts, 2, display = true).contains("🐾 猫猫说晚安喵"))

        val background = "<background>巷口的灯灭了。</background>"
        assertTrue(TavernRegex.apply(background, scripts, 2, display = true).contains("背景剧情"))

        val inner = "<thought>她其实有点高兴。</thought>"
        val innerShown = TavernRegex.apply(inner, scripts, 2, display = true)
        assertTrue(innerShown.contains("内心"))
        assertTrue(innerShown.contains("她其实有点高兴。"))
    }

    @Test fun optionsFallBackToAPlainListAndW2gIsHiddenOnDisplay() {
        val scripts = preset().regexScripts
        val options = "<options><option>走近</option><option>退后</option></options>"
        val shown = TavernRegex.apply(options, scripts, 2, display = true)
        assertTrue(shown.contains("<ul"))
        assertTrue(shown.contains("<li>走近</li>"))
        val w2g = "正文\n<w2g>\n😏 走近\n🥺 退后\n</w2g>"
        assertEquals("正文", TavernRegex.apply(w2g, scripts, 2, display = true).trim())
    }

    @Test fun displayRulesDoNotTouchTheStoredMessageOrOutboundPrompt() {
        val scripts = preset().regexScripts
        val raw = "正文\n<summary>场记</summary>"
        assertEquals(raw, TavernRegex.apply(raw, scripts, 2, display = false))
    }

    @Test fun exportImportRoundTripKeepsOptionsMarkersAndDepth() {
        val original = preset()
        val exported = TavernPresets.json(original)
        val imported = PromptEngine.importPreset(exported)
        assertEquals(original.entries.map { it.id }, imported.entries.map { it.id })
        assertEquals(original.regexScripts.map { it.str("id") }, imported.regexScripts.map { it.str("id") })
        val chat = imported.entries.first { it.id == MEOWSSIAH_CHAT_ID }
        assertEquals("聊天模式", chat.optionName)
        assertEquals("聊天模式", chat.group)
        assertEquals(0, chat.depth)
        assertFalse(chat.enabled)
        val jinjiang = imported.entries.first { it.id == MEOWSSIAH_JINJIANG_ID }
        assertTrue(jinjiang.exclusive)
        assertEquals("主文风选择", jinjiang.group)
        assertTrue(imported.entries.any { it.id == "chatHistory" && it.marker })
        assertFalse(imported.entries.first { it.id == "meow-attribution" }.enabled)
    }
}
