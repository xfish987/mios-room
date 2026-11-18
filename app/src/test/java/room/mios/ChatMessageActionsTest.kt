package room.mios

import org.junit.Assert.*
import org.junit.Test

class ChatMessageActionsTest {
    private fun story(vararg messages: Message) = Story(characterId = "c", title = "聊天", mode = "chat", messages = messages.toList())

    @Test fun latestUserWithoutReplyCanRegenerate() {
        val user = Message(role = "user", text = "在吗？")
        assertTrue(ChatMessageActions.isLatestUser(story(user), user))
        assertTrue(ChatMessageActions.canRegenerate(story(user), user))
    }

    @Test fun latestUserWithEmptyFailedReplyCanRegenerate() {
        val user = Message(role = "user", text = "在吗？")
        val reply = Message(role = "assistant", text = "", status = "error")
        assertTrue(ChatMessageActions.isLatestUser(story(user, reply), user))
        assertTrue(ChatMessageActions.canRegenerate(story(user, reply), user))
    }

    @Test fun latestNormalReplyCanRegenerate() {
        val user = Message(role = "user", text = "在吗？")
        val reply = Message(role = "assistant", text = "在的。")
        assertFalse(ChatMessageActions.isLatestUser(story(user, reply), reply))
        assertTrue(ChatMessageActions.canRegenerate(story(user, reply), reply))
        assertTrue(ChatMessageActions.canRegenerate(story(user, reply), user))
    }

    @Test fun earlierMessagesCannotRegenerate() {
        val user = Message(role = "user", text = "在吗？")
        val reply = Message(role = "assistant", text = "在的。")
        val latestUser = Message(role = "user", text = "今天好吗？")
        val latestReply = Message(role = "assistant", text = "挺好的。")
        val story = story(user, reply, latestUser, latestReply)
        assertFalse(ChatMessageActions.isLatestUser(story, user))
        assertFalse(ChatMessageActions.canRegenerate(story, user))
        assertFalse(ChatMessageActions.canRegenerate(story, reply))
    }

    @Test fun emptyStoryOrNoUserCannotRegenerate() {
        val reply = Message(role = "assistant", text = "你好。")
        assertFalse(ChatMessageActions.isLatestUser(story(), reply))
        assertFalse(ChatMessageActions.canRegenerate(story(), reply))
        assertFalse(ChatMessageActions.isLatestUser(story(reply), reply))
        assertFalse(ChatMessageActions.canRegenerate(story(reply), reply))
    }
}
