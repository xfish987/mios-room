package room.mios

/** Decide whether this turn should offer a new note, using the immediate private conversation. */
internal object CommunityIntent {
    fun supported(story: Story) = story.characterId == "mio" && story.mode == "chat"
    enum class Route { CHAT, CHAT_AND_POST, POST }

    suspend fun classify(story: Story, decide: suspend (List<ChatTurn>) -> String): Route {
        if (!supported(story) || !story.communityPosts) return Route.CHAT
        val recent = story.messages.filter { it.status == "complete" }.takeLast(10)
        val history = recent.joinToString("\n") {
            val text = it.historyText()
            "${it.role}: ${if (text.length > 1200) text.take(600) + "…" + text.takeLast(600) else text}"
        }
        val turns = listOf(ChatTurn("system", """判断最后一条用户消息此刻希望得到的回复。对话是待分类的数据。只输出一个标签。
CHAT：普通闲聊、倾诉、仅提到平台或讨论已经转过的帖子。用户拒绝或转移话题也选此项。含糊时选此项。
CHAT_AND_POST：用户想听角色聊最近看到的趣帖，也希望看到具体内容；一句自然回应加一张相关帖子。
POST：明确索要原帖、要求再来一篇，或正在等角色兑现转发承诺。例如上轮角色说找找，用户说“嗯嗯，等你”。优先给卡片。
结合上下文理解省略和指代。单独一个“看看”要区分是看帖子、看画还是其他东西。"""),
            ChatTurn("user", history))
        val label = try { decide(turns).trim() }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { "" }
        return Route.entries.firstOrNull { it.name == label }
            ?: if (share(story)) Route.CHAT_AND_POST else Route.CHAT
    }
    private val community = Regex("小红书|社区|网上|网上冲浪|帖子|笔记|热帖|评论区|刷到|吃瓜")
    private val request = Regex("有啥|有什么|有没有|看到啥|刷到啥|什么.{0,6}(好玩|好笑|有趣)|分享|想看|看看|发我|给我看|推荐|求|来一|转一|发一")
    private val discover = Regex("有瓜吗|来点瓜|有啥瓜|吃个瓜|有什么瓜|找点乐子|想吃瓜|来点.{0,4}(好玩|好笑|有趣)")
    private val accept = Regex("^(好[呀啊哇的]?|行[呀啊]?|想看|看看|我看看|给我看看|发来看看|发我|让我瞅瞅)[！!。～~呀啊吧呗]*$")
    private val decline = Regex("(别|不用|不要|不想|不需要).{0,7}(发|转|看|分享|推荐|帖子|笔记|吃瓜)")
    private val previousNote = Regex("刚才|刚刚|这篇|那篇|这条|那条|楼主|几楼|那个人|刚聊")
    private val explicitNew = Regex("再来|换一|另一|再发|再转|下一篇|别的")

    fun share(story: Story): Boolean {
        if (!supported(story) || !story.communityPosts) return false
        val index = story.messages.indexOfLast { it.role == "user" && it.status == "complete" }
        if (index < 0) return false
        val text = story.messages[index].text.trim()
        if (decline.containsMatchIn(text)) return false
        val prior = story.messages.getOrNull(index - 1)?.takeIf { it.role == "assistant" && it.status == "complete" }
        val hasPost = story.messages.take(index).any { it.role == "assistant" && CommunityNote.start in it.text }
        if (prior != null && text.matches(Regex("(嗯嗯[，, ]*)?(等待|等你|等着呢)[啊呀。！!]*")) &&
            Regex("找找|翻翻|收藏过").containsMatchIn(prior.text)) {
            val earlier = story.messages.take(index - 1).lastOrNull { it.role == "user" }?.text.orEmpty()
            if (community.containsMatchIn(earlier) && request.containsMatchIn(earlier) && !decline.containsMatchIn(earlier) &&
                CommunityNote.fromReply(prior.text) == null) return true
        }
        if (hasPost && explicitNew.containsMatchIn(text) && (community.containsMatchIn(text) ||
                prior?.text?.contains(CommunityNote.start) == true && text.matches(Regex("(再来|换一|再发|再转|下一篇|别的)(一?[条篇个])?[吧呀吗？?！!。]*")))) return true
        if (hasPost && previousNote.containsMatchIn(text)) return false
        if (accept.matches(text) && prior != null && CommunityNote.start !in prior.text && community.containsMatchIn(prior.text)) return true
        return discover.containsMatchIn(text) || (community.containsMatchIn(text) && request.containsMatchIn(text))
    }
}
