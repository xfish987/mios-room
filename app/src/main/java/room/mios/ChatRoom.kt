package room.mios

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** Instant-messaging presentation of the same story data: bubbles, typing beats and a compact composer. */
private sealed interface ChatEntry {
    val key: String
    data class Stamp(override val key: String, val at: Long) : ChatEntry
    data class Note(override val key: String, val post: CommunityNote) : ChatEntry
    data class Bubble(override val key: String, val mine: Boolean, val text: String, val showName: Boolean, val label: String, val message: Message) : ChatEntry
    data class Variants(override val key: String, val message: Message) : ChatEntry
    data class Typing(override val key: String, val beat: Int) : ChatEntry
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ChatRoom(
    story: Story, character: Character, persona: Persona?, settings: Settings,
    preset: Preset, displayPresets: List<Preset> = emptyList(),
    live: String, generating: Boolean, draft: String, onDraft: (String) -> Unit,
    chatMode: Boolean,
    onSend: () -> Unit, onBack: () -> Unit, onMenu: () -> Unit, onOptions: () -> Unit,
    onMessage: (Message) -> Unit,
    onVariant: (Message, Int) -> Unit,
    onNoteReply: suspend (String, CommunityNote, String, String, String) -> Unit = { _, _, _, _, _ -> },
) {
    val profile = settings.activeChatProfile()
    var openedNote by androidx.compose.runtime.saveable.rememberSaveable(story.id) { mutableStateOf<String?>(null) }
    val messages = story.messages
    val list = rememberLazyListState()
    /** Display-only preset regexes (hide NOVA review, footnotes) must run in chat mode too, not only on reader pages. */
    fun displayText(message: Message, raw: String, index: Int): String =
        TavernRegex.apply(displayMessageText(message, raw, index, messages.lastIndex, preset, displayPresets, character, persona),
            PluginManifests.regexScripts(character, settings), if (message.role == "user") 1 else 2, true,
            messages.lastIndex - index, edited = message.edited, macros = TavernMacros(mapOf("char" to character.name, "user" to (persona?.name ?: "我"))))
    val keyboard = LocalSoftwareKeyboardController.current
    var showEmoji by remember(story.id) { mutableStateOf(false) }
    androidx.activity.compose.BackHandler(enabled = showEmoji) { showEmoji = false }
    val recentEmoji = remember(messages) {
        messages.asReversed().asSequence().filter { it.role == "user" }.flatMap { message ->
            ChatEmoji.names.keys.filter { it in message.text }.sortedByDescending { message.text.lastIndexOf(it) }.asSequence()
        }.distinct().take(8).toList()
    }
    val model = settings.channels.firstOrNull { it.id == settings.activeChannelId }?.model.orEmpty().ifBlank { settings.model }.ifBlank { "未选择模型" }

    // Only a reply produced in this visit is revealed bubble by bubble; history is shown at once.
    val tail = messages.lastOrNull()
    val initialIds = remember(story.id) { messages.map { it.id }.toSet() }
    val streamedIds = remember(story.id) { mutableStateMapOf<String, Boolean>() }
    var revealed by remember(tail?.id, tail?.text) { mutableIntStateOf(Int.MAX_VALUE) }
    LaunchedEffect(tail?.id, generating, tail?.status) {
        val last = tail ?: return@LaunchedEffect
        if (generating && last.status == "running") streamedIds[last.id] = true
    }
    LaunchedEffect(tail?.id, tail?.text, chatMode) {
        val last = tail ?: return@LaunchedEffect
        if (last.role != "assistant" || last.id in initialIds || streamedIds[last.id] == true) { revealed = Int.MAX_VALUE; return@LaunchedEffect }
        val bubbles = ChatBubbles.parse(displayText(last, last.text.substringBefore(CommunityNote.start), messages.lastIndex), splitLongReplies = (last.displayChatMode ?: chatMode) && last.role != "user", seed = last.id.hashCode(), dropNovelBlocks = last.displayChatMode ?: chatMode)
        if (bubbles.size <= 1) { revealed = Int.MAX_VALUE; return@LaunchedEffect }
        revealed = 1
        while (revealed < bubbles.size) {
            val next = bubbles[revealed]
            delay((next.pauseMs + ChatBubbles.typingMs(next.text)).toLong())
            revealed++
        }
        streamedIds[last.id] = true
    }

    val entries = remember(messages, live, generating, revealed, chatMode, settings.pluginStates, character.regexScripts, character.name, persona?.name, preset.regexScripts, displayPresets) {
        buildList {
            messages.forEachIndexed { index, message ->
                val previous = messages.getOrNull(index - 1)
                if (previous == null || message.time - previous.time > 10 * 60_000L) add(ChatEntry.Stamp("stamp-${message.id}", message.time))
                val streamed = message.status == "running" && generating && index == messages.lastIndex
                val raw = if (streamed) live.ifBlank { message.text } else message.text
                val hasNote = message.role == "assistant" && CommunityNote.start in raw
                val note = if (hasNote) CommunityNote.fromReply(raw) else null
                val text = if (hasNote) raw.substringBefore(CommunityNote.start) else raw
                val bubbles = if (message.openingBubble) listOf(ChatBubble(displayText(message, text, index))) else ChatBubbles.parse(displayText(message, text, index), streamed, splitLongReplies = (message.displayChatMode ?: chatMode) && message.role != "user", seed = message.id.hashCode(), dropNovelBlocks = message.displayChatMode ?: chatMode)
                val animating = !streamed && index == messages.lastIndex && message.role == "assistant" && message.id !in initialIds
                val shown = if (animating) bubbles.take(revealed.coerceAtLeast(1)) else bubbles
                shown.forEachIndexed { position, bubble ->
                    add(ChatEntry.Bubble("bubble-${message.id}-$position", message.role == "user", displayNames(bubble.text, character, persona), message.role != "user" && position == 0, bubble.label, message))
                    val next = bubbles.getOrNull(position + 1)
                    if (animating && next != null && position == shown.lastIndex) add(ChatEntry.Typing("beat-${message.id}-$position", next.pauseMs))
                }
                if (note != null) add(ChatEntry.Note("post-${message.id}", note))
                else if (hasNote && !streamed) add(ChatEntry.Bubble("post-error-${message.id}", false, "笔记格式不完整，无法打开", false, "", message))
                if (!streamed && message.variants.size > 1) add(ChatEntry.Variants("variants-${message.id}", message))
                if (streamed && (text.isBlank() || bubbles.isNotEmpty() && ChatBubbles.awaitingText(text))) add(ChatEntry.Typing("typing-${message.id}", 0))
            }
        }
    }
    LaunchedEffect(entries.size) { if (entries.isNotEmpty()) list.animateScrollToItem(if (messages.none { it.role == "user" }) 0 else entries.lastIndex + (if (character.chatBackground.isBlank()) 0 else 1)) }

    openedNote?.let { id ->
        val raw = messages.firstOrNull { it.id == id }?.text
        remember(raw) { raw?.let(CommunityNote::fromReply) }?.let { post ->
            CommunityNoteDetail(post, { floor, target, text -> onNoteReply(id, post, floor, target, text) }) { openedNote = null }
        }
    }
    val icon = chatTint(profile.iconColor, Ink)
    val input = chatTint(profile.inputColor, Color.White)
    Box(Modifier.fillMaxSize().background(chatTint(profile.backgroundColor, Paper))) {
        val id = profile.backgroundId
        if (id == "stardust") Box(Modifier.matchParentSize().background(stardustGradient))
        ChatBackdropImage(
            image = if (id == "avatar") character.avatarPng else settings.chatBackgrounds.firstOrNull { it.id == id }?.image,
            builtin = if (id in listOf("mist", "window", "shelf", "night")) readingBackgroundResource(id) else null,
            opacity = profile.backgroundAlpha.coerceIn(0f, 1f), modifier = Modifier.matchParentSize(),
        )
        Column(Modifier.fillMaxSize().imePadding()) {
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Glyph("back", "返回最近聊天", tint = icon) }
                Avatar(character, 36)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(character.name, fontFamily = RoomSerif, fontSize = 17.sp, color = icon, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (generating) "正在输入…" else if (chatMode) "聊天模式 · $model" else "小说格式 · $model", fontSize = 11.sp, color = icon, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = onOptions) { Glyph("sliders", "会话选项", tint = icon) }
                IconButton(onClick = onMenu) { Glyph("more", "故事菜单", tint = icon) }
            }
            HorizontalDivider(color = Mauve.copy(alpha = .15f), thickness = .7.dp)
            val background = TavernMacros(mapOf("user" to (persona?.name ?: "我"), "char" to character.name)).expand(character.chatBackground)
            if (entries.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(background.ifBlank { "还没有消息。\n先发一句，${character.name} 会用自己的口吻回你。" }, fontFamily = RoomSerif, fontSize = 13.sp, lineHeight = 24.sp, color = icon.copy(alpha = .8f))
                }
            } else {
                LazyColumn(state = list, modifier = Modifier.weight(1f).fillMaxWidth().testTag("chat-bubbles"), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)) {
                    if (background.isNotBlank()) item(key = "chat-background") { Text(background, Modifier.padding(12.dp), color = icon, fontSize = 13.sp, lineHeight = 21.sp) }
                    items(entries, key = { it.key }) { entry ->
                        when (entry) {
                            is ChatEntry.Note -> NotePreview(character, entry.post) { openedNote = entry.key.removePrefix("post-") }
                            is ChatEntry.Stamp -> StampRow(entry.at)
                            is ChatEntry.Bubble -> if (entry.mine) UserBubble(profile, entry.text, entry.label) { onMessage(entry.message) } else CharacterBubble(profile, character, entry.text, entry.showName, entry.label) { onMessage(entry.message) }
                            is ChatEntry.Variants -> VariantSwitch(entry.message, chatTint(profile.iconColor, Muted)) { delta -> onVariant(entry.message, delta) }
                            is ChatEntry.Typing -> TypingRow()
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 10.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                IconButton(onClick = { keyboard?.hide(); showEmoji = !showEmoji }) {
                    Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_chat_smile),
                        if (showEmoji) "收起表情" else "打开表情", Modifier.size(22.dp), tint = icon)
                }
                VariableInput(draft, onDraft, Modifier.weight(1f)) { inputValue, update ->
                    TextField(
                    value = inputValue, onValueChange = update,
                    placeholder = { Text("请输入聊天内容", fontSize = 14.sp, color = icon) }, maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { if (!generating && draft.isNotBlank()) { keyboard?.hide(); onSend() } }),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    textStyle = LocalTextStyle.current.copy(fontSize = 15.sp, color = icon),
                    shape = RoundedCornerShape(22.dp),
                    colors = TextFieldDefaults.colors(focusedContainerColor = input, unfocusedContainerColor = input, disabledContainerColor = Color.Transparent, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = Mauve)
                )
                }
                val canSend = generating || draft.isNotBlank()
                IconButton(onClick = { showEmoji = false; if (!generating) keyboard?.hide(); onSend() }, enabled = canSend) {
                    Glyph(if (generating) "stop" else "feather", if (generating) "停止生成" else "发送", tint = if (canSend) icon else Color.Transparent)
                }
            }
            if (showEmoji) ChatEmojiPicker(recentEmoji) { symbol -> onDraft(draft + symbol) }
        }
    }
}

private fun chatTint(hex: String, fallback: Color): Color = try {
    Color(android.graphics.Color.parseColor(hex))
} catch (_: IllegalArgumentException) {
    fallback
}

@Composable
private fun StampRow(at: Long) {
    val text = java.text.SimpleDateFormat("M 月 d 日 HH:mm", java.util.Locale.CHINA).format(java.util.Date(at))
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.Center) {
        Surface(shape = RoundedCornerShape(50), color = Color(0x66FFFFFF)) { Text(text, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), fontSize = 10.sp, color = Muted) }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun CharacterBubble(profile: ChatProfile, character: Character, text: String, showName: Boolean, label: String, onLongPress: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp), horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.Top) {
        Box(Modifier.padding(top = if (showName) 16.dp else 0.dp)) { Avatar(character, 30) }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.widthIn(max = 290.dp)) {
            if (showName && label.isNotBlank()) Text("${character.name} · $label", fontSize = 10.sp, color = chatTint(profile.iconColor, Muted), modifier = Modifier.padding(start = 6.dp, bottom = 3.dp))
            else if (showName) Text(character.name, fontSize = 10.sp, color = chatTint(profile.iconColor, Muted), modifier = Modifier.padding(start = 6.dp, bottom = 3.dp))
            Surface(
                shape = RoundedCornerShape(topStart = 6.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 18.dp),
                color = chatTint(profile.characterBubbleColor, Color(0xF2FFFFFF)), border = androidx.compose.foundation.BorderStroke(.6.dp, Color(0xCCFFFFFF)),
                modifier = Modifier.combinedClickable(onClick = onLongPress, onLongClick = onLongPress)
            ) { Text(text, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp), fontSize = profile.characterFontSize.sp, lineHeight = (profile.characterFontSize * 1.55f).sp,
                fontFamily = if (profile.characterFontId == "serif") RoomSerif else FontFamily.SansSerif,
                color = chatTint(profile.characterTextColor, Color(0xFF3F3145))) }
        }
        Spacer(Modifier.weight(1f))
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun UserBubble(profile: ChatProfile, text: String, label: String, onPress: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp), horizontalArrangement = Arrangement.End) {
        if (label.isNotBlank()) Text(label, fontSize = 10.sp, color = chatTint(profile.iconColor, Muted), modifier = Modifier.padding(end = 6.dp, top = 4.dp))
        Surface(
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 6.dp, bottomEnd = 18.dp, bottomStart = 18.dp),
            color = chatTint(profile.userBubbleColor, Color(0xF0DCC6EA)), border = androidx.compose.foundation.BorderStroke(.6.dp, Color(0xCCF3E7FB)),
            modifier = Modifier.combinedClickable(onClick = onPress, onLongClick = onPress)
        ) { Text(text, modifier = Modifier.widthIn(max = 290.dp).padding(horizontal = 14.dp, vertical = 10.dp), fontSize = profile.userFontSize.sp, lineHeight = (profile.userFontSize * 1.55f).sp,
                fontFamily = if (profile.userFontId == "serif") RoomSerif else FontFamily.SansSerif,
                color = chatTint(profile.userTextColor, Color(0xFF422C50))) }
    }
}

@Composable
private fun TypingRow() {
    var shown by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(380); shown = (shown + 1) % 3 } }
    Row(Modifier.fillMaxWidth().padding(start = 38.dp, top = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(3) { index ->
            Box(Modifier.size(if (index == shown) 7.dp else 5.dp).background(if (index == shown) Mauve.copy(alpha = .8f) else Mauve.copy(alpha = .35f), CircleShape))
        }
    }
}
