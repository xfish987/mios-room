package room.mios

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

private val notePaper = Color(0xFFFFFCF5)
private val noteInk = Color(0xFF363430)

@Composable
internal fun NotePreview(character: Character, post: CommunityNote, open: () -> Unit) {
    Row(Modifier.padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Avatar(character, 32)
        Column(Modifier.widthIn(max = 260.dp).background(Color(0xFFF2F1F3), RoundedCornerShape(8.dp))
            .clickable(onClick = open).padding(12.dp)) {
            Text(post.title, fontSize = 15.sp, color = noteInk, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("@${post.author} 的笔记\n${post.shares} 人分享", Modifier.weight(1f), fontSize = 12.sp, color = Muted)
                Box(Modifier.size(48.dp).background(notePaper).padding(4.dp), contentAlignment = Alignment.Center) {
                    Text(post.cover.ifBlank { post.title }, fontSize = 9.sp, lineHeight = 11.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, color = noteInk)
                }
            }
            Text("小红书", Modifier.background(Color(0xFFDA2446), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp), color = Color.White, fontSize = 10.sp)
        }
    }
}

@Composable
private fun AuthorMark(name: String, small: Boolean = false) {
    val assets = LocalContext.current.assets
    val avatar by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, name) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val names = assets.list("avatar-presets").orEmpty().sorted()
            names.takeIf { it.isNotEmpty() }?.let {
                assets.open("avatar-presets/" + it[Math.floorMod(name.hashCode(), it.size)]).use { stream ->
                    android.graphics.BitmapFactory.decodeStream(stream, null,
                        android.graphics.BitmapFactory.Options().apply { inSampleSize = 8 })?.asImageBitmap()
                }
            }
        }
    }
    Box(Modifier.size(if (small) 24.dp else 36.dp).clip(CircleShape).background(notePaper), contentAlignment = Alignment.Center) {
        avatar?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

@Composable
internal fun CommunityNoteDetail(post: CommunityNote, send: suspend (String, String, String) -> Unit, close: () -> Unit) {
    var floor by remember { mutableStateOf("") }
    var target by remember { mutableStateOf(post.author) }
    var draft by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val expanded = remember { mutableStateMapOf<String, Boolean>() }
    val scope = rememberCoroutineScope()
    fun select(id: String, author: String) { if (!busy) { floor = id; target = author } }
    Dialog(onDismissRequest = { if (!busy) close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.White)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = close, enabled = !busy) { Glyph("back", "返回聊天") }
                AuthorMark(post.author)
                Text(post.author, Modifier.weight(1f), color = noteInk)
                Text("小红书", Modifier.padding(end = 16.dp), color = Color(0xFFD72242), fontWeight = FontWeight.Bold)
            }
            LazyColumn(Modifier.weight(1f).testTag("forum-content")) {
                item {
                    Column(Modifier.fillMaxWidth().aspectRatio(.80f).background(notePaper).padding(horizontal = 40.dp, vertical = 32.dp),
                        verticalArrangement = Arrangement.Center) {
                        Text("“", color = Color(0xFFDBCBA9), fontSize = 48.sp)
                        Text(post.cover.ifBlank { post.title }, color = noteInk, fontWeight = FontWeight.SemiBold, fontSize = 25.sp, lineHeight = 36.sp, maxLines = 8, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(24.dp))
                        HorizontalDivider(Modifier.align(Alignment.End).width(24.dp), thickness = 3.dp, color = Color(0xFFEDE6D4))
                    }
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(post.title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = noteInk)
                        Text(post.body, fontSize = 16.sp, lineHeight = 24.sp, color = noteInk)
                        if (post.tags.isNotEmpty()) Text(post.tags.joinToString("  ") { "#" + it.trimStart('#') }, color = Color(0xFF405978))
                        Text(listOf("AI 生成笔记", post.location).filter(String::isNotBlank).joinToString(" · "), fontSize = 12.sp, color = Muted)
                        HorizontalDivider()
                        Text("共 ${post.comments.size + post.comments.sumOf { it.responses.size } + post.replies.size} 条评论", color = noteInk)
                    }
                }
                items(post.comments.size) { index ->
                    val comment = post.comments[index]
                    val id = "comment-$index"
                    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AuthorMark(comment.author)
                        Column(Modifier.weight(1f)) {
                            Text(comment.author, fontSize = 13.sp, color = Color.DarkGray.copy(alpha = .7f))
                            Text(comment.text, Modifier.padding(top = 4.dp), color = noteInk, fontSize = 15.sp, lineHeight = 22.sp)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { select(id, comment.author) }, contentPadding = PaddingValues(0.dp)) { Text("回复", color = Color.DarkGray, fontSize = 12.sp, modifier = Modifier.testTag("reply-$id")) }
                                Spacer(Modifier.weight(1f))
                                Text("♡ ${comment.likes}", color = Color.Gray, fontSize = 13.sp)
                            }
                            ThreadReplies(id, post, comment.responses, expanded, ::select)
                        }
                    }
                }
                items(post.replies.filter { it.floor == it.id }, key = { it.id }) { root ->
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                        Text(root.author, color = Muted, fontSize = 12.sp)
                        Text(root.text, color = noteInk)
                        ThreadReplies(root.id, post, emptyList(), expanded, ::select)
                    }
                }
            }
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            if (floor.isNotEmpty()) TextButton(onClick = { select("", post.author) }) { Text("改为回复楼主") }
            HorizontalDivider(color = Color(0xFFEEEEEE))
            Row(Modifier.fillMaxWidth().imePadding().padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(draft, { draft = it }, Modifier.weight(1f).testTag("forum-input"), enabled = !busy, maxLines = 3,
                    shape = CircleShape, leadingIcon = { Glyph("edit", null, tint = Color.Gray) },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent,
                        focusedContainerColor = Color(0xFFF5F5F5), unfocusedContainerColor = Color(0xFFF5F5F5)),
                    placeholder = { Text(if (floor.isEmpty()) "说点什么…" else "回复 $target", fontSize = 14.sp) })
                TextButton(enabled = !busy && draft.isNotBlank(), onClick = {
                    busy = true
                    error = ""
                    scope.launch {
                        try {
                            send(floor, target, draft.trim())
                            if (floor.isNotEmpty()) expanded[floor] = true
                            draft = ""
                        } catch (e: Exception) { error = e.message ?: "回复失败，请重试" }
                        finally { busy = false }
                    }
                }) { Text(if (busy) "回复中" else "发送") }
            }
        }
    }
}

@Composable
private fun ThreadReplies(id: String, post: CommunityNote, initial: List<NoteComment>, expanded: MutableMap<String, Boolean>, select: (String, String) -> Unit) {
    val added = post.replies.filter { it.floor == id && it.id != id }
    val count = initial.size + added.size
    if (count == 0) return
    Column {
        val visible = if (expanded[id] == true) count else 1
        repeat(visible) { index ->
            val comment = initial.getOrNull(index)
            val reply = if (comment == null) added[index - initial.size] else null
            val author = comment?.author ?: reply!!.author
            Row(Modifier.fillMaxWidth().clickable(enabled = reply?.mine != true) { select(id, author) }
                .heightIn(min = 48.dp).padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AuthorMark(author, small = true)
                Column {
                    Text(author, color = Color.Gray, fontSize = 12.sp)
                    Text(comment?.text ?: "回复 ${reply!!.to}：${reply.text}", color = noteInk, fontSize = 14.sp, lineHeight = 21.sp)
                }
            }
        }
        if (count > 1) TextButton(modifier = Modifier.testTag("forum-expand-$id"), onClick = { expanded[id] = expanded[id] != true }) {
            Text(if (expanded[id] == true) "收起回复" else "展开 ${count - 1} 条回复", color = Color.DarkGray, fontSize = 12.sp)
        }
    }
}
