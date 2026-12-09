package room.mios

import org.junit.Assert.*
import org.junit.Test

class CommunityHistoryTest {
    @Test fun nextCharacterTurnAndArchiveContainAttributedDiscussion() {
        val post = CommunityNote("楼主杏", "纸箱影棚", "用锡纸反光", comments = listOf(NoteComment("小鱼", "我试过")),
            replies = listOf(ForumReply("q", "comment-0", "小李", "小鱼", "锡纸需要揉皱吗？", true),
                ForumReply("a", "comment-0", "小鱼", "小李", "我会揉一下再摊开", false)))
        val raw = "<share_note>" + codec.encodeToString(CommunityNote.serializer(), post) + "</share_note>"
        val story = Story(characterId = "c", title = "测试", mode = "chat", messages = listOf(
            Message(role = "assistant", text = raw), Message(role = "user", text = "刚才小鱼怎么说？")))
        val preset = Preset(entries = listOf(PromptEntry(id = "chatHistory", marker = true)))
        val history = PromptEngine.build(Character(), Persona(), preset, story, Settings(), emptyList())
            .first { it.role == "assistant" }.content
        val archive = LongMemory.archive(AppData(stories = listOf(story)), story.id, Settings(), force = true)
            .memorySegments.joinToString { it.rawText }
        for (record in listOf(history, archive)) {
            assertTrue(record.contains("楼主杏：《纸箱影棚》"))
            assertTrue(record.contains("聊天用户·小李 回复 小鱼：锡纸需要揉皱吗？"))
            assertTrue(record.contains("小鱼 回复 小李：我会揉一下再摊开"))
            assertFalse(record.contains("<share_note>"))
        }
    }
}
