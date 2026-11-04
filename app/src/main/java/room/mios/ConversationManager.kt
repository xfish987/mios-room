package room.mios

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ConversationManager(character: Character, current: Story, data: AppData, vm: MioViewModel, onClose: () -> Unit, onOpen: (String) -> Unit, onEmpty: () -> Unit) {
    val rows = data.stories.filter { it.characterId == character.id }.sortedByDescending { maxOf(it.updated, it.lastOpened) }
    var deleting by remember { mutableStateOf<Story?>(null) }
    var renaming by remember { mutableStateOf<Story?>(null) }
    val running by vm.runningStory.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = onClose, containerColor = Paper, dragHandle = null) {
        Box {
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.chat_background), null, Modifier.matchParentSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)

        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text("${character.name} 的会话", style = MaterialTheme.typography.titleLarge)
            Note("${rows.size} 段独立会话 · 聊天与记忆分别保存")
            Button(onClick = { vm.newStory(character, current, onOpen) }, enabled = running == null, modifier = Modifier.fillMaxWidth()) { Glyph("plus"); Spacer(Modifier.width(8.dp)); Text("新建会话") }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp), contentPadding = PaddingValues(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(rows, key = { it.id }) { story ->
                    Surface(shape = MaterialTheme.shapes.medium, color = if (story.id == current.id) Lilac else MaterialTheme.colorScheme.surface) {
                        Column(Modifier.fillMaxWidth().padding(8.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).clickable(enabled = running == null) { onOpen(story.id) }.padding(8.dp)) {
                                    Text(story.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Note((if (story.id == current.id) "当前会话 · " else "") + SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(story.updated)))
                                }
                                IconButton(onClick = { renaming = story }, enabled = running != story.id) { Glyph("edit", "重命名会话 ${story.title}") }
                                IconButton(onClick = { deleting = story }, enabled = running != story.id) { Glyph("delete", "删除会话 ${story.title}") }
                            }
                            Text(story.messages.lastOrNull()?.text?.replace('\n', ' ')?.take(100) ?: "新的会话", Modifier.padding(horizontal = 8.dp, vertical = 4.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, color = Muted)
                        }
                    }
                }
            }
            if (running != null) Note("生成结束或停止后，可新建和切换会话。")
        }
        }
    }
    deleting?.let { story -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除这段会话？") }, text = { Text("「${story.title}」中的聊天、草稿及关联记忆将被删除，角色卡和其他会话会保留。") }, confirmButton = { TextButton(onClick = {
        val next = rows.firstOrNull { it.id != story.id }
        vm.deleteStory(story.id) { deleting = null; if (story.id == current.id) { if (next != null) onOpen(next.id) else onEmpty() } }
    }) { Text("删除") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } }) }
    renaming?.let { story -> TextEditorDialog("会话名称", story.title, { renaming = null }, { name -> vm.updateStory(story.id) { it.copy(title = name.trim()) }; renaming = null }) }
}
