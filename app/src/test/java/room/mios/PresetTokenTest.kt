package room.mios

import org.junit.Assert.*
import org.junit.Test

class PresetTokenTest {
    private fun preset() = Preset(id = "p", name = "测试", entries = listOf(
        PromptEntry(id = "fixed", name = "固定", content = "固定的提示词内容"),
        PromptEntry(id = "off", name = "关着的选项", content = "选项内容不应该被计算", enabled = false, optionName = "选项B"),
        PromptEntry(id = "on", name = "开着的选项", content = "开启的选项内容", optionName = "选项C"),
        PromptEntry(id = "chatHistory", name = "历史", content = "动态历史不该计入", marker = true),
        PromptEntry(id = "userLastReply", name = "最后一句", content = "动态内容", marker = true),
    ))

    private fun story(options: Map<String, Boolean>) = Story(characterId = "", title = "", options = mapOf("p" to options))

    @Test fun countsFixedPromptsPlusEnabledOptionsOnly() {
        val base = PromptEngine.presetTokens(preset())
        assertTrue(base > 0)
        val withOff = PromptEngine.presetTokens(preset(), story(mapOf("off" to true)))
        assertTrue(withOff > base)
        val withoutOn = PromptEngine.presetTokens(preset(), story(mapOf("on" to false)))
        assertTrue(withoutOn < base)
        // Markers are dynamic, so their placeholder content never inflates the number.
        assertTrue(PromptEngine.presetTokens(preset()) < PromptEngine.presetTokens(preset().copy(
            entries = preset().entries + PromptEntry(id = "extra", name = "多一条", content = "很长的固定提示词很长的固定提示词"),
        )))
    }

    @Test fun estimateWeighsChineseHeavierThanLatin() {
        assertEquals(0, PromptEngine.estimateTokens(""))
        assertTrue(PromptEngine.estimateTokens("一二三四五六七八九十") > PromptEngine.estimateTokens("abcdefghij"))
        assertTrue(PromptEngine.estimateTokens("中文提示词") >= 4)
    }
}
