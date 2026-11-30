package room.mios

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.saveable.Saver
import kotlinx.serialization.encodeToString
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Base64

@Composable
fun ChatAppearanceScreen(settings: Settings, vm: MioViewModel, onBack: () -> Unit) {
    ChatAppearanceEditor(settings, vm::saveChatProfile, vm::activateChatProfile, vm::deleteChatProfile, vm::addChatBackground, onBack)
}

@Composable
internal fun ChatAppearanceEditor(settings: Settings, onSave: (ChatProfile, Boolean) -> Unit,
    onActivate: (String) -> Unit, onDelete: (String) -> Unit, onBackground: (ReadingBackground) -> Unit, onBack: () -> Unit) {
    val profiles = settings.availableChatProfiles()
    val active = settings.activeChatProfile()
    val saver = remember { Saver<ChatProfile, String>(save = { codec.encodeToString(it) }, restore = { codec.decodeFromString<ChatProfile>(it) }) }
    var draft by rememberSaveable(stateSaver = saver) { mutableStateOf(active) }
    var baseline by rememberSaveable(stateSaver = saver) { mutableStateOf(active) }
    var menu by remember { mutableStateOf(false) }
    var dialog by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val dirty = draft != baseline
    fun guard(action: () -> Unit) { if (dirty) pending = action else action() }
    fun select(p: ChatProfile) { draft = p; baseline = p }
    LaunchedEffect(profiles, draft) { if (draft in profiles) baseline = draft }
    BackHandler { guard(onBack) }
    Page("聊天外观", if (dirty) "有未保存的调整" else "仅用于聊天模式", { guard(onBack) }) {
        item {
            Text("聊天预设", style = MaterialTheme.typography.titleMedium)
            Box {
                OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(draft.name + if (active.id == draft.id) " · 已启用" else ""); Spacer(Modifier.weight(1f)); Glyph("down", "切换聊天预设")
                }
                DropdownMenu(menu, { menu = false }) { profiles.forEach { p ->
                    DropdownMenuItem(text = { Text(p.name + if (p.id == active.id) " · 已启用" else "") }, onClick = { menu = false; guard { select(p); onActivate(p.id) } })
                }
                    if (profiles.none { it.id == "midnight" }) DropdownMenuItem(text = { Text("黑夜") }, onClick = {
                        menu = false
                        guard { val p = ChatProfile(id = "midnight", name = generateSequence("黑夜") { it + "·" }.first { n -> profiles.none { it.name == n } }).withStardustColors(); select(p); onSave(p, true) }
                    })
                }
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                listOf("新增", "重命名", "另存为", "删除").forEach { action -> TextButton(onClick = {
                    val open = { name = if (action == "重命名") draft.name else ""; dialog = action }
                    if (action == "新增") guard(open) else open()
                }, enabled = action != "删除" || profiles.size > 1) { Text(action) } }
            }
            Button(onClick = { onSave(draft, true) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("保存并启用") }
        }
        item {
            Text("聊天背景", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf("none" to "纯色", "avatar" to "当前角色头像") + readingBackgrounds.filterNot { it.first == "solid" } + settings.chatBackgrounds.map { it.id to it.name }).forEach { (id, label) ->
                    FilterChip(draft.backgroundId == id, { draft = draft.copy(backgroundId = id) }, label = { Text(label) })
                }
            }
            key(draft.id) {
                ChatPhotoButton("从本机选择背景") { image ->
                    val bg = ReadingBackground(newId(), "自选背景 ${settings.chatBackgrounds.size + 1}", image)
                    onBackground(bg); draft = draft.copy(backgroundId = bg.id)
                }
            }
        }
        item { AppearanceColor("背景底色", draft.backgroundColor) { draft = draft.copy(backgroundColor = it) } }
        if (draft.backgroundId != "none") item { AppearanceSlider("背景图不透明度", "${(draft.backgroundAlpha * 100).toInt()}%", draft.backgroundAlpha, 0f..1f) { draft = draft.copy(backgroundAlpha = it) } }
        item { Text("角色消息", style = MaterialTheme.typography.titleMedium) }
        item { AppearanceColor("角色气泡颜色", draft.characterBubbleColor) { draft = draft.copy(characterBubbleColor = it) } }
        item { AppearanceColor("角色文字颜色", draft.characterTextColor) { draft = draft.copy(characterTextColor = it) } }
        item { ChatFontChoice("角色字体", draft.characterFontId) { draft = draft.copy(characterFontId = it) } }
        item { AppearanceSlider("角色字号", "${draft.characterFontSize.toInt()} sp", draft.characterFontSize, 12f..28f) { draft = draft.copy(characterFontSize = it.toInt().toFloat()) } }
        item { Text("我的消息", style = MaterialTheme.typography.titleMedium) }
        item { AppearanceColor("我的气泡颜色", draft.userBubbleColor) { draft = draft.copy(userBubbleColor = it) } }
        item { AppearanceColor("我的文字颜色", draft.userTextColor) { draft = draft.copy(userTextColor = it) } }
        item { ChatFontChoice("我的字体", draft.userFontId) { draft = draft.copy(userFontId = it) } }
        item { AppearanceSlider("我的字号", "${draft.userFontSize.toInt()} sp", draft.userFontSize, 12f..28f) { draft = draft.copy(userFontSize = it.toInt().toFloat()) } }
        item { Text("输入与操作", style = MaterialTheme.typography.titleMedium) }
        item { AppearanceColor("输入框颜色", draft.inputColor) { draft = draft.copy(inputColor = it) } }
        item { AppearanceColor("图标颜色", draft.iconColor) { draft = draft.copy(iconColor = it) } }
        item { Button(onClick = { onSave(draft, true) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("保存聊天外观") } }
    }
    if (pending != null) AlertDialog(onDismissRequest = { pending = null }, title = { Text("放弃未保存的调整？") }, confirmButton = { TextButton(onClick = { val action = pending; pending = null; action?.invoke() }) { Text("放弃调整") } }, dismissButton = { TextButton(onClick = { pending = null }) { Text("继续编辑") } })
    if (dialog == "删除") AlertDialog(onDismissRequest = { dialog = "" }, title = { Text("删除「${draft.name}」？") }, text = { Text("只删除这份聊天预设，不影响聊天记录。") }, confirmButton = { TextButton(onClick = { val id = draft.id; select(profiles.first { it.id != id }); onDelete(id); dialog = "" }) { Text("删除") } }, dismissButton = { TextButton(onClick = { dialog = "" }) { Text("取消") } })
    else if (dialog.isNotEmpty()) {
        val duplicate = profiles.any { it.name.equals(name.trim(), true) && (dialog != "重命名" || it.id != draft.id) }
        AlertDialog(onDismissRequest = { dialog = "" }, title = { Text("${dialog}聊天预设") }, text = { OutlinedTextField(name, { name = it.take(30) }, label = { Text("预设名称") }, singleLine = true, isError = duplicate, supportingText = { if (duplicate) Text("已有同名预设") }) }, confirmButton = { TextButton(enabled = name.isNotBlank() && !duplicate, onClick = {
            val n = name.trim()
            when (dialog) {
                "重命名" -> { onSave(baseline.copy(name = n), false); baseline = baseline.copy(name = n); draft = draft.copy(name = n) }
                else -> { val p = (if (dialog == "新增") ChatProfile() else draft).copy(id = newId(), name = n); select(p); onSave(p, true) }
            }
            dialog = ""
        }) { Text("保存") } }, dismissButton = { TextButton(onClick = { dialog = "" }) { Text("取消") } })
    }
}

@Composable
private fun ChatFontChoice(label: String, value: String, onChange: (String) -> Unit) {
    Column { Text(label); Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("sans" to "系统黑体", "serif" to "思源宋体").forEach { (id, name) -> FilterChip(selected = value == id, onClick = { onChange(id) }, label = { Text(name) }) }
    } }
}

/** Imports just the selected photo; the editor never retains a provider URI. */
@Composable
internal fun ChatPhotoButton(label: String, onPhoto: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val receive by rememberUpdatedState(onPhoto)
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            busy = true
            error = false
            try {
                val image = withContext(Dispatchers.IO) {
                    val bitmap = loadAvatarSource(context, uri)
                    try {
                        val out = ByteArrayOutputStream()
                        check(bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out))
                        Base64.getEncoder().encodeToString(out.toByteArray())
                    } finally { bitmap.recycle() }
                }
                receive(image)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { error = true }
            finally { busy = false }
        }
    }
    OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !busy,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(if (busy) "正在读取图片…" else label) }
    if (error) Text("无法读取图片，原设置已保留。请重新选择。", color = MaterialTheme.colorScheme.error)
}
