package room.mios

import org.junit.Assert.*
import org.junit.Test

class ReviewActionsTest {
    private val user = Message(role = "user", text = "继续")
    private val reply = Message(role = "assistant", text = "乙", variants = listOf("甲", "乙"), variantIndex = 1)
    private val story = Story(characterId = "c", title = "重试", messages = listOf(user, reply), draft = "草稿")
    private val original = LongMemory.favorite(AppData(stories = listOf(story)), story.id, reply, "乙")
    private val next = Message(role = "assistant", text = "丙")

    @Test fun cancelledPreviewLeavesHistoryAndFavoriteUntouched() {
        val preview = original.stories.single().previewReply(next.copy(status = "running"))
        assertEquals("running", preview.messages.last().status)
        assertEquals(listOf(user, reply), original.stories.single().messages)
        assertTrue(original.memories.single().valid)
    }

    @Test fun replaceOnlyInvalidatesOnCommit() {
        val changed = original.replaceReply(story.id, listOf(reply), next.withGeneratedVariant(next.text, reply.variants))
        assertFalse(changed.memories.single().valid)
        assertEquals("草稿", changed.stories.single().draft)
        assertEquals(listOf("甲", "乙", "丙"), changed.stories.single().messages.last().variants)
        assertEquals(2, changed.stories.single().messages.size)
        assertTrue(runCatching { changed.replaceReply(story.id, listOf(reply), next) }.isFailure)
    }

    @Test fun consecutiveMovesKeepOrderAndIncludeNewCards() {
        val data = AppData(characters = listOf("A", "B", "C").map { Character(id = it) }, characterOrder = listOf("A", "B", "missing"))
        assertEquals(listOf("B", "C", "A"), data.moveFirst("C").moveFirst("B").characterOrder)
    }

    @Test fun incompleteChannelsAreNotReady() {
        val ok = AiChannel(id = "x", name = "演示", baseUrl = "https://example.com", model = "example")
        assertNull(channelIssue(ok, true))
        assertNotNull(channelIssue(ok, false))
        assertNotNull(channelIssue(ok.copy(model = " "), true))
        assertNotNull(channelIssue(ok.copy(baseUrl = "https://"), true))
    }

    @Test fun instructionIsNotAPublicBio() {
        assertEquals("简介", Character(description = "系统指令：规则", personality = "简介").rosterSummary())
    }
}
