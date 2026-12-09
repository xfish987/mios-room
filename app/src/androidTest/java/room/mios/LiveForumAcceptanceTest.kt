package room.mios

import android.app.Application
import android.net.LocalServerSocket
import android.os.ParcelFileDescriptor
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class LiveForumAcceptanceTest {
    @get:Rule val ui = createComposeRule()

    @Test fun flashCommunity() {
        val args = InstrumentationRegistry.getArguments()
        val socket = args.getString("forumSocket")
        assumeTrue(socket != null)
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext.applicationContext as Application
        val store = LocalStore(app)
        val vm = MioViewModel(app)
        val channel = "forum-" + newId()
        val storyId = newId()
        val saved = runBlocking { store.settings.first() }
        val config = saved.copy(activeChannelId = channel, baseUrl = "https://api.deepseek.com", model = "deepseek-v4-flash", reasoningEnabled = false)
        fun shot(name: String) {
            ui.waitForIdle()
            ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand("screencap -p /sdcard/Download/forum-$name.png")).use { it.readBytes() }
        }
        try {
            val post = runBlocking {
                vm.ready.first { it }
                val token = withContext(Dispatchers.IO) {
                    val server = LocalServerSocket(socket!!)
                    try { server.accept().use { it.inputStream.bufferedReader().readLine() } } finally { server.close() }
                }
                store.setSecret("channel_$channel", token)
                store.saveSettings(config)
                val card = Character(name = "Mio")
                val story = Story(id = storyId, characterId = card.id, title = "社区验收", mode = "chat",
                    messages = listOf(Message(role = "user", text = "最近社区有什么趣事？转一篇关于给娃娃拍照的短帖，带两条简短评论和楼中楼。")))
                var raw = ""
                val turns = PromptEngine.build(card, Persona(), Preset(entries = listOf(PromptEntry(id = "chatHistory", marker = true), PromptEntry(id = "userLastReply", marker = true))), story, config, emptyList())
                AiClient().chat(config, token, turns) { raw = it }
                val note = requireNotNull(CommunityNote.fromReply(raw)) { "Flash 未返回可解析的帖子" }
                vm.updateData { it.copy(stories = it.stories + story.copy(messages = story.messages + Message(role = "assistant", text = raw))) }
                withTimeout(20000) { vm.data.first { data -> data.stories.any { it.id == storyId } } }
                note
            }
            ui.setContent {
                val data by vm.data.collectAsState()
                data.stories.firstOrNull { it.id == storyId }?.let { story ->
                    ChatRoom(story, Character(name = "Mio"), null, config, Preset(), live = "", generating = false, draft = "", onDraft = {},
                        chatMode = true, onSend = {}, onBack = {}, onMenu = {}, onOptions = {}, onMessage = {}, onVariant = { _, _ -> },
                        onNoteReply = { id, p, floor, target, text -> vm.replyToNote(storyId, id, p, floor, target, text) })
                }
            }
            val preview = ui.onNode(hasText(post.title) and hasClickAction())
            ui.onNodeWithTag("chat-bubbles").performScrollToNode(hasText(post.title))
            preview.assertExists()
            shot("01-card")
            preview.performClick()
            ui.onNodeWithContentDescription("返回聊天").assertExists()
            shot("02-detail")
            val commenter = post.comments.first().author
            ui.onNodeWithTag("forum-content").performScrollToNode(hasText("回复 $commenter"))
            if (post.comments.first().responses.isNotEmpty()) ui.onNodeWithTag("forum-expand-comment-0").performScrollTo().performClick()
            ui.onNodeWithText("回复 $commenter").performScrollTo().performClick()
            fun submit(text: String, expected: Int) {
                ui.onNodeWithTag("forum-input").performTextReplacement(text)
                ui.onNodeWithText("发送").performClick()
                ui.waitUntil(150000) {
                    vm.data.value.stories.find { it.id == storyId }?.messages?.last()?.text?.let { CommunityNote.fromReply(it)?.replies?.size } == expected
                }
            }
            submit("你说的这个办法，第一次试有什么诀窍？", 2)
            ui.onNodeWithText("$commenter 回复", substring = true).performScrollTo().assertIsDisplayed()
            shot("03-comment")
            ui.onNodeWithText("改为回复楼主").performClick()
            submit("楼主，下次拍摄最想试什么？", 4)
            val savedPost = CommunityNote.fromReply(vm.data.value.stories.first { it.id == storyId }.messages.last().text)!!
            val root = savedPost.replies.first { it.id == it.floor }
            val expand = hasTestTag("forum-expand-${root.id}")
            ui.onNodeWithTag("forum-content").performScrollToNode(expand)
            ui.onNode(expand).performClick()
            ui.onNodeWithText("${post.author} 回复", substring = true).performScrollTo().assertIsDisplayed()
            shot("04-author")
            ui.onNodeWithContentDescription("返回聊天").performClick()
            preview.assertExists()
        } finally {
            runBlocking {
                store.saveSettings(saved)
                store.setSecret("channel_$channel", "")
                vm.updateData { d -> d.copy(stories = d.stories.filterNot { it.id == storyId }) }
                withTimeout(20000) { vm.data.first { d -> d.stories.none { it.id == storyId } } }
            }
        }
    }
}
