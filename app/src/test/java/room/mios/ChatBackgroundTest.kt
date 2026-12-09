package room.mios

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatBackgroundTest {
    @Test fun firstReplyUsesBackgroundThenConversationKeepsChronologicalOrder() {
        val card = Character(name = "Mio", chatBackground = "{{user}}和{{char}}是网友")
        val preset = Preset(entries = listOf(PromptEntry(id = "chatHistory", marker = true), PromptEntry(id = "userLastReply", marker = true)))
        val first = Message(role = "user", text = "还记得吗")
        val reply = Message(role = "assistant", text = "当然")
        val second = Message(role = "user", text = "那扇门")
        fun request(vararg messages: Message) = PromptEngine.build(card, Persona(name = "小李"), preset, Story(characterId = card.id, mode = "chat", title = "t", messages = messages.toList()), Settings(), emptyList()).map { it.content }
        assertEquals(listOf(ChatEmoji.instruction, "小李和Mio是网友", first.text), request(first))
        assertEquals(listOf(ChatEmoji.instruction, first.text, reply.text, second.text), request(first, reply, second))
        val disabled = Story(characterId = card.id, mode = "chat", title = "t", communityPosts = false, messages = listOf(first))
        assertEquals(listOf(ChatEmoji.instruction, "小李和Mio是网友", first.text), PromptEngine.build(card, Persona(name = "小李"), preset, disabled, Settings(), emptyList()).map { it.content })
    }
}
