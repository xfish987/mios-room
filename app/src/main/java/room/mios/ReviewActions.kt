package room.mios

/** A retry is only a preview until the full reply can be committed under the store lock. */
internal fun Story.previewReply(candidate: Message): Story = copy(
    messages = messages.take(messages.indexOfLast { it.role == "user" } + 1) + candidate
)

internal fun AppData.replaceReply(id: String, previous: List<Message>, candidate: Message): AppData {
    val story = stories.first { it.id == id }
    val lastUser = story.messages.indexOfLast { it.role == "user" }
    check(lastUser >= 0 && story.messages.drop(lastUser + 1) == previous) { "对话已变化，请重试" }
    val next = story.previewReply(candidate).copy(updated = System.currentTimeMillis())
    val changed = copy(stories = stories.map { if (it.id == id) next else it })
    return previous.fold(changed) { data, message -> LongMemory.invalidate(data, id, message.id) }
}

internal fun AppData.moveFirst(id: String): AppData {
    val ids = characters.map { it.id }.toSet()
    if (id !in ids) return this
    val order = (listOf(id) + characterOrder.filter { it in ids } + ids).distinct()
    return copy(characterSort = "manual", characterOrder = order)
}

internal fun Character.rosterSummary(): String = sequenceOf(description, personality)
    .map { it.trim() }.firstOrNull { it.isNotBlank() && !it.startsWith("系统指令") && !it.startsWith("<") }
    ?: tags.filterNot { it == "收藏" }.joinToString(" · ")

internal fun channelIssue(value: AiChannel, hasKey: Boolean): String? = when {
    value.name.isBlank() -> "请填写渠道名称"
    !runCatching { java.net.URI(value.baseUrl).run { scheme == "https" && host != null && userInfo == null && query == null && fragment == null } }.getOrDefault(false) -> "请填写有效的 HTTPS 接口地址"
    !hasKey -> "请填写 API Key"
    value.model.isBlank() -> "请拉取并选择模型，或手动填写模型名称"
    else -> null
}
