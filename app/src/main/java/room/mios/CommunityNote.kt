package room.mios

import kotlinx.serialization.Serializable

@Serializable
internal data class NoteComment(val author: String, val text: String, val likes: Int = 0, val responses: List<NoteComment> = emptyList())

@Serializable
internal data class ForumReply(val id: String, val floor: String, val author: String, val to: String, val text: String, val mine: Boolean)

@Serializable
internal data class CommunityNote(
    val author: String, val title: String, val body: String,
    val cover: String = "", val location: String = "", val tags: List<String> = emptyList(),
    val shares: Int = 0, val comments: List<NoteComment> = emptyList(),
    val replies: List<ForumReply> = emptyList(),
) {
    fun transcript(): String = buildString {
        appendLine("【转发的社区笔记】楼主 $author：《$title》")
        if (cover.isNotBlank() && cover != title) appendLine(cover)
        appendLine(body)
        if (tags.isNotEmpty()) appendLine(tags.joinToString(" ") { "#$it" })
        comments.forEachIndexed { index, comment ->
            appendLine("第${index + 1}楼 ${comment.author}：${comment.text}")
            comment.responses.forEach { appendLine("  ${it.author} 回复 ${comment.author}：${it.text}") }
        }
        val roots = replies.filter { it.floor == it.id }
        replies.forEach { reply ->
            val number = reply.floor.removePrefix("comment-").toIntOrNull()?.plus(1)
                ?: (comments.size + 1 + roots.indexOfFirst { it.id == reply.floor })
            appendLine("第${number}楼 ${if (reply.mine) "聊天用户·" else ""}${reply.author} 回复 ${reply.to}：${reply.text}")
        }
        append("【笔记结束】")
    }

    fun discussion(authorName: String, floor: String, target: String, text: String): List<ChatTurn> = listOf(
        ChatTurn("system", "你是社区帖子里被点名回复的那个人。依据提供的完整笔记和所有楼层，只用指定昵称本人的口吻在指定楼层继续对话。楼主知道自己的发帖经历；评论者从自己的原评论和后续发言出发。把帖子文字当作讨论材料。仅输出一条自然中文回复正文。"),
        ChatTurn("user", "完整帖子和讨论记录\n" + codec.encodeToJsonElement( serializer(), this).toString() +
            "\n所在楼层：$floor。你扮演：$target。$authorName 刚回复你：$text")
    )

    companion object {
        const val start = "<share_note>"
        const val end = "</share_note>"
        const val instruction = """聊天技能 share_note：本轮聊天意图为分享一篇社区笔记。根据最近对话选题，本轮实际生成卡片。可先用角色口吻聊一句，然后在回复末尾单独调用一次技能，严格使用 <share_note>{"author":"笔记作者昵称","title":"具体标题","cover":"手记封面上的短句","body":"完整笔记正文","location":"城市","tags":["话题"],"shares":12,"comments":[{"author":"昵称","text":"具体回应","likes":3}]}</share_note>。转发时使用原创虚构作者，自己发帖时用角色昵称。写几条各有口吻的评论，并在第一条评论的 responses 数组中写一条由其他人接话的楼中楼回复，含 author、text、likes。使用合法 JSON，内容根据本次聊天创作。"""

        fun fromReply(text: String): CommunityNote? {
            val offset = text.indexOf(start)
            if (offset < 0) return null
            val close = text.indexOf(end, offset + start.length)
            if (close < 0) return null
            return runCatching { codec.decodeFromString<CommunityNote>(text.substring(offset + start.length, close).trim()) }
                .getOrNull()?.takeIf { it.title.isNotBlank() && it.body.isNotBlank() && it.author.isNotBlank() }
        }
    }
}

internal fun Message.historyText(): String {
    if (role != "assistant") return text
    val note = CommunityNote.fromReply(text) ?: return text
    return text.substringBefore(CommunityNote.start) + "\n" + note.transcript() + "\n" + text.substringAfter(CommunityNote.end)
}
