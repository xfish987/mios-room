package room.mios

import org.junit.Assert.*
import org.junit.Test

class MessageVariantsTest {
    @Test fun everyRegenerationIsKeptAndTheVisibleOneIsTheText() {
        val first = Message(role = "assistant", text = "第一版")
        val second = first.withGeneratedVariant("第二版")
        assertEquals(listOf("第一版", "第二版"), second.variants)
        assertEquals("第二版", second.text)
        assertEquals(1, second.variantIndex)
        val third = second.withGeneratedVariant("第三版")
        assertEquals(listOf("第一版", "第二版", "第三版"), third.variants)
        assertEquals("第三版", third.text)
        assertEquals(2, third.variantIndex)
    }

    @Test fun steppingWrapsAroundAndOnlyChangesTheVisibleText() {
        val message = Message(role = "assistant", text = "第三版").withGeneratedVariant("第四版").let {
            it.copy(text = "第四版", variants = listOf("一", "二", "三", "四"), variantIndex = 3)
        }
        assertEquals("三", message.steppedVariant(-1).text)
        assertEquals(2, message.steppedVariant(-1).variantIndex)
        assertEquals("一", message.steppedVariant(1).text)
        assertEquals(0, message.steppedVariant(1).variantIndex)
        assertEquals(message.variants, message.steppedVariant(2).variants)
        assertEquals("二", message.steppedVariant(2).text)
        assertEquals(1, message.steppedVariant(2).variantIndex)
        assertEquals("四", message.steppedVariant(4).text)
        val single = Message(role = "assistant", text = "单版")
        assertSame(single, single.steppedVariant(1))
    }

    @Test fun duplicateAndBlankRegenerationsAreIgnored() {
        val message = Message(role = "assistant", text = "一").withGeneratedVariant("二")
        assertEquals(2, message.withGeneratedVariant("二").variants.size)
        val blank = message.withGeneratedVariant("   ")
        assertEquals(listOf("一", "二"), blank.variants)
        assertEquals("二", blank.text)
    }

    @Test fun onlyTheVisibleVariantReachesTheNextRequest() {
        val preset = Preset(id = "p", name = "测试", entries = listOf(
            PromptEntry("sys", "系统", "保持连贯。", role = "system"),
            PromptEntry("chatHistory", "聊天历史", "", marker = true),
        ))
        val story = Story(characterId = "c", title = "测试", messages = listOf(
            Message(id = "u1", role = "user", text = "写一段。", sequence = 1),
            Message(id = "a1", role = "assistant", text = "选中的版本", sequence = 2,
                variants = listOf("旧的版本", "选中的版本", "另一个版本"), variantIndex = 1),
        ))
        val sent = PromptEngine.build(Character(id = "c"), Persona(), preset, story, Settings(contextChars = 500000), emptyList())
            .joinToString("\n") { it.content }
        assertTrue(sent.contains("选中的版本"))
        assertFalse(sent.contains("旧的版本"))
        assertFalse(sent.contains("另一个版本"))
        val switched = story.copy(messages = story.messages.map { if (it.id == "a1") it.steppedVariant(-1) else it })
        val after = PromptEngine.build(Character(id = "c"), Persona(), preset, switched, Settings(contextChars = 500000), emptyList())
            .joinToString("\n") { it.content }
        assertTrue(after.contains("旧的版本"))
        assertFalse(after.contains("选中的版本"))
    }
}
