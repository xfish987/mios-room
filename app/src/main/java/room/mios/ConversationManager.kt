package room.mios

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One character's conversations, split into chats and stories. The tab decides what the list shows and what the
 * primary action creates, so the two kinds of sessions never mix in one list.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ConversationManager(character: Character, current: Story, data: AppData, vm: MioViewModel, onClose: () -> Unit, onOpen: (String) -> Unit, onEmpty: () -> Unit) {
    val rows = data.stories.filter { it.characterId == character.id }.sortedByDescending { maxOf(it.updated, it.lastOpened) }
    val chats = rows.filter { it.mode == "chat" }
    val books = rows.filter { it.mode != "chat" }
    var tab by rememberSaveable { mutableIntStateOf(if (current.mode == "chat") 0 else 1) }
    var deleting by remember { mutableStateOf<Story?>(null) }
    var renaming by remember { mutableStateOf<Story?>(null) }
    val running by vm.runningStory.collectAsStateWithLifecycle()
    val shown = if (tab == 0) chats else books
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Paper, dragHandle = null) {
        Box {
            androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.chat_background), null, Modifier.matchParentSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
                Text("${character.name} 的会话", style = MaterialTheme.typography.titleLarge)
                Note("${chats.size} 段聊天 · ${books.size} 段故事，分别保存")
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth().padding(3.dp).background(Color(0x66FFFFFF), RoundedCornerShape(16.dp)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TabButton("聊天 ${chats.size}", tab == 0, Modifier.weight(1f)) { tab = 0 }
                    TabButton("故事 ${books.size}", tab == 1, Modifier.weight(1f)) { tab = 1 }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = {
                        if (tab == 0) vm.newStory(character, current.copy(id = newId(), mode = "book", presetId = current.bookPresetId.ifBlank { current.presetId }, messages = emptyList()), mode = "chat", open = onOpen)
                        else vm.newStory(character, current, open = onOpen)
                    },
                    enabled = running == null, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)
                ) { Glyph(if (tab == 0) "chat" else "plus"); Spacer(Modifier.width(8.dp)); Text(if (tab == 0) "新建聊天" else "新建故事") }
                if (shown.isEmpty()) {
                    Box(Modifier.fillMaxWidth().padding(vertical = 36.dp), contentAlignment = Alignment.Center) {
                        Text(if (tab == 0) "还没有聊天，点上面的新建开始。" else "还没有故事，点上面的新建开始。", color = Muted, fontSize = 13.sp)
                    }
                } else {
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), contentPadding = PaddingValues(top = 14.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(shown, key = { it.id }) { story -> ConversationRow(story, current, running, { onOpen(story.id) }, { renaming = story }, { deleting = story }) }
                    }
                }
                if (running != null) Note("生成结束或停止后，可新建和切换会话。")
            }
        }
    }
    deleting?.let { story -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除这段会话？") }, text = { Text("「${story.title}」中的聊天和草稿将删除。收藏和记忆保存在角色存档中，同一角色选用该存档后仍可回忆。") }, confirmButton = { TextButton(onClick = {
        val next = rows.firstOrNull { it.id != story.id }
        vm.deleteStory(story.id) { deleting = null; if (story.id == current.id) { if (next != null) onOpen(next.id) else onEmpty() } }
    }) { Text("删除") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } }) }
    renaming?.let { story -> TextEditorDialog("会话名称", story.title, { renaming = null }, { name -> vm.updateStory(story.id) { it.copy(title = name.trim()) }; renaming = null }) }
}

@Composable
private fun TabButton(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp), color = if (selected) Color(0xFFEADCF3) else Color.Transparent,
        modifier = modifier.clickable(onClick = onClick)
    ) { Text(label, color = if (selected) Color(0xFF5C4670) else Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 9.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
}

@Composable
private fun ConversationRow(story: Story, current: Story, running: String?, onOpen: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    val isChat = story.mode == "chat"
    androidx.compose.material3.Surface(shape = MaterialTheme.shapes.medium, color = if (story.id == current.id) Lilac else Color(0xD9FFFFFF)) {
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, top = 8.dp, end = 4.dp, bottom = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).clickable(enabled = running == null, onClick = onOpen).padding(vertical = 6.dp, horizontal = 2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(6.dp), color = if (isChat) Color(0x33C2A9D8) else Color(0x33A8C3B5)) {
                            Text(if (isChat) "聊天" else "故事", fontSize = 10.sp, color = Muted, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(story.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp, color = Ink)
                    }
                    Spacer(Modifier.height(4.dp))
                    Note(
                        "${story.messages.size} 条 · " +
                            SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(story.updated)) +
                            if (story.id == current.id) " · 当前" else ""
                    )
                }
                IconButton(onClick = onRename, enabled = running != story.id) { Glyph("edit", "重命名会话 ${story.title}") }
                IconButton(onClick = onDelete, enabled = running != story.id) { Glyph("delete", "删除会话 ${story.title}") }
            }
            Text(
                story.messages.lastOrNull()?.let { ChatBubbles.preview(it.text) }?.take(120)?.ifBlank { null }
                    ?: if (isChat) "还没有消息，由你先开口。" else "还没有消息。",
                Modifier.padding(horizontal = 2.dp, vertical = 2.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, color = Muted, fontSize = 12.sp
            )
        }
    }
}



