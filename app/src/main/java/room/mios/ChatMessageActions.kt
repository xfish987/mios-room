package room.mios

/** 允许从最后一条用户消息重试，即使回复为空或尚不存在。 */
object ChatMessageActions {
    fun isLatestUser(story: Story, message: Message): Boolean = story.messages.lastOrNull { it.role == "user" }?.id == message.id
    fun canRegenerate(story: Story, message: Message): Boolean = story.messages.any { it.role == "user" } && (isLatestUser(story, message) || message.id == story.messages.lastOrNull()?.id)
}
