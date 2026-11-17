package room.mios

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable fun Field(label: String, value: String, onChange: (String) -> Unit, lines: Int = 1, secret: Boolean = false, hint: String? = null) {
    OutlinedTextField(value = value, onValueChange = onChange, label = { Text(label) }, modifier = Modifier.fillMaxWidth(), minLines = lines, maxLines = if (lines > 1) 12 else 1, singleLine = lines == 1, shape = RoundedCornerShape(16.dp), visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None, supportingText = hint?.let { { Text(it) } })
}
@Composable fun EditorShell(title: String, dirty: Boolean, onClose: () -> Unit, onSave: () -> Unit, canSave: Boolean = true, tabs: @Composable ColumnScope.() -> Unit = {}, body: @Composable ColumnScope.() -> Unit) {
    var discard by remember { mutableStateOf(false) }
    fun close() { if (dirty) discard = true else onClose() }
    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        RoomBackdrop {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(onClick = { close() }) { Glyph("back", "返回") }; Text(title, modifier = Modifier.weight(1f), fontSize = 21.sp, fontFamily = RoomSerif); TextButton(enabled = canSave, onClick = onSave) { Text("保存") } }
                tabs()
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = body)
            }
        }
        BackHandler { close() }
        if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("有未保存的修改") }, text = { Text("返回后，这次编辑的内容将被丢弃。") }, confirmButton = { TextButton(onClick = onClose) { Text("放弃修改") } }, dismissButton = { TextButton(onClick = { discard = false }) { Text("继续编辑") } })
    }
}
@Composable fun PersonaEditor(original: Persona, onClose: () -> Unit, onSave: (Persona) -> Unit) {
    var value by remember { mutableStateOf(original) }
    var avatarBusy by remember { mutableStateOf(false) }
    EditorShell("用户角色", value != original, onClose, { onSave(value) }, value.name.isNotBlank() && !avatarBusy) {
        AvatarPicker(value.name, value.avatarPng, { value = value.copy(avatarPng = it) }, { avatarBusy = it })
        Field("故事中的名字", value.name, { value = value.copy(name = it) })
        Field("身份与自我描述", value.description, { value = value.copy(description = it) }, 6)
        Note("在每段故事的设置中选择身份。切换身份只影响之后的 AI 请求，不修改已有聊天。")
    }
}
@Composable fun TextEditorDialog(title: String, original: String, onClose: () -> Unit, onSave: (String) -> Unit) {
    var value by remember { mutableStateOf(original) }
    EditorShell(title, value != original, onClose, { onSave(value) }, value.isNotBlank()) { Field("内容", value, { value = it }, 10) }
}
@Composable fun PromptEntryEditor(original: PromptEntry, onClose: () -> Unit, onSave: (PromptEntry) -> Unit) {
    var value by remember { mutableStateOf(original) }
    EditorShell("提示词条目", value != original, onClose, { onSave(value) }, value.name.isNotBlank()) {
        Field("条目名称", value.name, { value = value.copy(name = it) })
        if (value.marker) Note("发送时自动填入「${value.id}」内容。可在列表中调整顺序。") else {
            Field("提示词", value.content, { value = value.copy(content = it) }, 6)
            Text("消息角色", fontSize = 14.sp, color = Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("system", "user", "assistant").forEach { role -> FilterChip(selected = value.role == role, onClick = { value = value.copy(role = role) }, label = { Text(role) }) } }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("按深度插入", modifier = Modifier.weight(1f)); Switch(checked = value.depth >= 0, onCheckedChange = { value = value.copy(depth = if (it) 4 else -1) }) }
            if (value.depth >= 0) Field("深度（0 为末尾）", value.depth.toString(), { it.toIntOrNull()?.let { n -> value = value.copy(depth = n.coerceIn(0, 1000)) } })
            HorizontalDivider()
            Field("会话选项名称", value.optionName, { value = value.copy(optionName = it) }, hint = "留空表示普通提示词；填写后在聊天页显示开关。")
            if (value.optionName.isNotBlank()) {
                Field("选项分组", value.group, { value = value.copy(group = it) })
                Row(verticalAlignment = Alignment.CenterVertically) { Text("同组互斥单选", modifier = Modifier.weight(1f)); Switch(checked = value.exclusive, enabled = value.group.isNotBlank(), onCheckedChange = { value = value.copy(exclusive = it) }) }
            }
            Field("注入顺序 · injection_order", value.order.toString(), { it.toIntOrNull()?.let { n -> value = value.copy(order = n) } })
            Note("支持 {{char}}、{{user}}、{{getvar::变量}}、{{setvar::变量::值}}、{{addvar::变量::值}} 等宏。")
        }
    }
}

@Composable fun SettingsEditor(section: String, original: Settings, vm: MioViewModel, onBack: () -> Unit) {
    if (section == "reading") { ReadingAppearanceScreen(original, vm, onBack); return }
    if (section == "memory") { LongMemoryModelEditor(original, vm, onBack); return }
    var value by remember(section) { mutableStateOf(original) }
    var embeddingKey by remember { mutableStateOf("") }
    var clearEmbedding by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    var baseline by remember(section) { mutableStateOf(original) }
    val keys by vm.keyStatus.collectAsStateWithLifecycle()
    val running by vm.runningStory.collectAsStateWithLifecycle()
    val dirty = value != baseline || embeddingKey.isNotBlank() || clearEmbedding
    fun close() { if (dirty) discard = true else onBack() }
    LaunchedEffect(original) { if (original == value) { baseline = original } }
    BackHandler { close() }
    val title = when (section) { "ai" -> "AI 连接"; "parameters" -> "生成参数"; "memory" -> "记忆模型"; else -> "阅读外观" }
    Page(title, "所有设置保存在本机", { close() }) {
        when (section) {
            "parameters" -> {
                item { Text("温度  ${"%.2f".format(value.temperature)}"); Slider(value = value.temperature.toFloat(), onValueChange = { value = value.copy(temperature = it.toDouble()) }, valueRange = 0f..2f); Note("越高越富于变化；模型不支持的参数可能被拒绝。") }
                item { Text("Top P  ${"%.2f".format(value.topP)}"); Slider(value = value.topP.toFloat(), onValueChange = { value = value.copy(topP = it.toDouble()) }, valueRange = .05f..1f) }
                item { Field("最大回复 Tokens", value.maxTokens.toString(), { it.toIntOrNull()?.let { n -> value = value.copy(maxTokens = n) } }) }
                item { Field("输入上下文预算（字符）", value.contextChars.toString(), { it.toIntOrNull()?.let { n -> value = value.copy(contextChars = n) } }, hint = "第一版按字符裁剪早期聊天，不等同于模型 Token 上限。") }
            }
            "memory" -> {
                item { Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text("使用长期记忆"); Text("按故事隔离，本地检索", fontSize = 12.sp, color = Muted) }; Switch(checked = value.memoryEnabled, onCheckedChange = { value = value.copy(memoryEnabled = it) }) } }
                item { Note("先将消息存为记忆，再到故事设置中手动生成向量。生成向量会将记忆文本发给所选 API；向量生成后保存在手机。自动剧情摘要将在后续版本迁移。") }
                item { Field("向量 API 完整地址", value.embeddingUrl, { value = value.copy(embeddingUrl = it) }) }
                item { Field("向量模型", value.embeddingModel, { value = value.copy(embeddingModel = it) }) }
                item { Field(if (keys.second) "向量 API Key（已保存）" else "向量 API Key", embeddingKey, { embeddingKey = it; clearEmbedding = false }, secret = true) }
                if (keys.second) item { Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(checked = clearEmbedding, onCheckedChange = { clearEmbedding = it }); Text("保存时移除向量密钥", fontSize = 14.sp) } }
                item { Field("向量维度", value.dimensions.toString(), { it.toIntOrNull()?.let { n -> value = value.copy(dimensions = n) } }, hint = "更换接口、模型或维度后，在故事中重新生成索引。") }
                item { Field("召回条数", value.recallCount.toString(), { it.toIntOrNull()?.let { n -> value = value.copy(recallCount = n) } }) }
            }
            else -> {
                item { Text("字号  ${value.fontSize.toInt()}"); Slider(value = value.fontSize, onValueChange = { value = value.copy(fontSize = it) }, valueRange = 14f..28f, steps = 13) }
                item { Text("行距  ${"%.2f".format(value.lineHeight)}"); Slider(value = value.lineHeight, onValueChange = { value = value.copy(lineHeight = it) }, valueRange = 1.4f..2.3f) }
                item { Surface(shape = RoundedCornerShape(24.dp)) { Text("窗外的雨停了。\n\n“慢慢来，”Mio 说，“故事才刚刚开始。”", modifier = Modifier.padding(24.dp), fontFamily = RoomSerif, fontSize = value.fontSize.sp, lineHeight = (value.fontSize * value.lineHeight).sp) } }
            }
        }
        item { Button(onClick = { vm.saveSettings(value, null, if (clearEmbedding) "" else embeddingKey.takeIf { it.isNotBlank() }); embeddingKey = ""; clearEmbedding = false }, modifier = Modifier.fillMaxWidth()) { Text("保存设置") } }
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("有未保存的设置") }, text = { Text("返回将放弃本次修改。") }, confirmButton = { TextButton(onClick = onBack) { Text("放弃修改") } }, dismissButton = { TextButton(onClick = { discard = false }) { Text("继续编辑") } })
}

@Composable fun StorySettings(story: Story, data: AppData, vm: MioViewModel, onBack: () -> Unit, onDelete: () -> Unit) {
    var confirmDelete by remember { mutableStateOf(false) }
    var editingMemory by remember { mutableStateOf<Memory?>(null) }
    val busy by vm.memoryBusy.collectAsStateWithLifecycle()
    val running by vm.runningStory.collectAsStateWithLifecycle()
    val allMemories = data.memories.filter { it.storyId == story.id && it.valid }
    val memories = allMemories.filter { it.kind == "manual" }
    val summaryCount = allMemories.count { it.kind == "summary" }
    val factCount = allMemories.count { it.kind == "fact" }
    Page("故事设置", story.title, onBack) {
        item { Text("用户角色", fontSize = 14.sp, color = Muted) }
        items(data.personas) { p -> Row(Modifier.fillMaxWidth().clickable { vm.updateStory(story.id) { it.copy(personaId = p.id) } }, verticalAlignment = Alignment.CenterVertically) { RadioButton(selected = story.personaId == p.id, onClick = { vm.updateStory(story.id) { it.copy(personaId = p.id) } }); Text(p.name) } }
        item { Text("提示词预设", fontSize = 14.sp, color = Muted) }
        val presetChoices = if (story.mode == "chat") data.presets.filter { it.id == CHAT_PRESET_ID } else data.presets
        if (story.mode == "chat") item { Note("聊天模式固定使用聊天预设；其他预设只在阅读模式选择。") }
        items(presetChoices) { p -> Row(Modifier.fillMaxWidth().clickable { vm.updateStory(story.id) { it.copy(presetId = p.id) } }, verticalAlignment = Alignment.CenterVertically) { RadioButton(selected = story.presetId == p.id, onClick = { vm.updateStory(story.id) { it.copy(presetId = p.id) } }); Text(p.name, modifier = Modifier.weight(1f)) } }
        item { Row(verticalAlignment = Alignment.CenterVertically) { Text("置顶故事", modifier = Modifier.weight(1f)); Switch(checked = story.pinned, onCheckedChange = { value -> vm.updateStory(story.id) { it.copy(pinned = value) } }) } }
        item { HorizontalDivider(); Spacer(Modifier.height(16.dp)); Text("故事记忆", fontFamily = RoomSerif, fontSize = 23.sp); Note("${memories.size} 条手动 · $summaryCount 条总结 · $factCount 条事实。开启会话记忆与自动整理请在「记忆管理」中操作；来源被编辑后旧记忆会失效。") }
        item { OutlinedButton(onClick = { editingMemory = Memory(storyId = story.id, content = "") }, modifier = Modifier.fillMaxWidth()) { Text("新增记忆") } }
        items(memories, key = { it.id }) { m -> Surface(shape = RoundedCornerShape(20.dp)) { Column(Modifier.fillMaxWidth().padding(16.dp)) { Text(m.content, fontSize = 15.sp); Note(if (m.sourceIds.isEmpty()) "手动记忆" else "来自 ${m.sourceIds.size} 条消息"); Row(verticalAlignment = Alignment.CenterVertically) { Text(if (m.vector.isEmpty()) "尚未生成向量" else "已生成向量", fontSize = 12.sp, color = Muted, modifier = Modifier.weight(1f)); IconButton(onClick = { editingMemory = m }) { Glyph("edit", "编辑记忆") }; IconButton(onClick = { vm.deleteMemory(m.id) }) { Glyph("delete", "删除记忆") } } } } }
        item { OutlinedButton(onClick = { vm.indexMemories(story.id) }, enabled = allMemories.isNotEmpty() && !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "正在调用向量 API…" else "调用 API 生成 / 更新向量") }; Note("只有点击按钮才生成索引。开启长期记忆后，发送聊天会调用向量 API 检索；接口失败时使用本地关键词召回。") }
        item { Spacer(Modifier.height(16.dp)); TextButton(onClick = { confirmDelete = true }, enabled = running != story.id && !busy) { Text("删除这段故事", color = MaterialTheme.colorScheme.error) } }
    }
    editingMemory?.let { m -> TextEditorDialog("编辑记忆", m.content, onClose = { editingMemory = null }, onSave = { vm.saveMemory(m.copy(content = it)); editingMemory = null }) }
    if (confirmDelete) AlertDialog(onDismissRequest = { confirmDelete = false }, title = { Text("删除这段故事？") }, text = { Text("聊天记录和这段故事的记忆都会从本机移除。角色档案仍会保留。") }, confirmButton = { TextButton(onClick = onDelete) { Text("删除") } }, dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("取消") } })
}

