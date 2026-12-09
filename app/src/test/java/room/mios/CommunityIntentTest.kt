package room.mios

import org.junit.Assert.*
import org.junit.Test

class CommunityIntentTest {
    @Test fun otherChatCardsSkipClassifierEvenOnExplicitRequest() = kotlinx.coroutines.runBlocking {
        val other = Story(characterId = "imported-mio", title = "Mio", mode = "chat",
            messages = listOf(Message(role = "user", text = "发个帖子看看")))
        assertEquals(CommunityIntent.Route.CHAT, CommunityIntent.classify(other) { throw AssertionError("不应请求模型") })
        assertFalse(CommunityIntent.share(other))
    }
    private fun routed(text: String, prior: String = "", enabled: Boolean = true): Boolean {
        val history = listOfNotNull(prior.takeIf { it.isNotBlank() }?.let { Message(role = "assistant", text = it) },
            Message(role = "user", text = text))
        val story = Story(characterId = "mio", title = "测试", mode = "chat", communityPosts = enabled, messages = history)
        return PromptEngine.build(Character(), Persona(), Preset(), story, Settings(), emptyList())
            .any { CommunityNote.instruction in it.content }
    }

    @Test fun naturalConversation() {
        assertTrue(routed("是的，我也看过，你看到过什么有趣的帖子吗"))
        assertTrue(routed("发个帖子看看"))
        assertTrue(routed("无聊，有瓜吗？"))
        assertTrue(routed("最近小红书有啥好玩的？"))
        assertTrue(routed("给我看看", "刚刷到一条离谱的娃圈帖子"))
        assertFalse(routed("给我看看", "今天画了张速写"))
        assertFalse(routed("我今天刷小红书刷到两点"))
        assertFalse(routed("不用发帖子，陪我聊会儿"))
        assertFalse(routed("刚才楼主最后怎么说的？", "<share_note>旧帖</share_note>"))
        assertFalse(routed("好饿，再来一碗面", "<share_note>旧帖</share_note>"))
        assertFalse(routed("最近社区有什么趣事？", enabled = false))
    }
}
