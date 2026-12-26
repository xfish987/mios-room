package room.mios

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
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

/**
 * Numeric input that keeps its own draft text, so it can be cleared and retyped; only valid digits are committed.
 * (A plain Field that parses inside onValueChange silently rejects the empty state and the number can never be changed.)
 */
@Composable fun NumberField(label: String, value: Int, onChange: (Int) -> Unit, hint: String? = null, range: IntRange = 0..100_000, enabled: Boolean = true) {
    var text by remember { mutableStateOf(value.toString()) }
    LaunchedEffect(value) { if (text.toIntOrNull() != value) text = value.toString() }
    OutlinedTextField(
        value = text, enabled = enabled,
        onValueChange = { raw ->
            if (raw.any { !it.isDigit() } || raw.length > 6) return@OutlinedTextField
            text = raw
            raw.toIntOrNull()?.let { onChange(it.coerceIn(range)) }
        },
        label = { Text(label) }, modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), supportingText = hint?.let { { Text(it) } },
    )
}
@Composable fun EditorShell(title: String, dirty: Boolean, onClose: () -> Unit, onSave: () -> Unit, canSave: Boolean = true, tabs: @Composable ColumnScope.() -> Unit = {}, scroll: androidx.compose.foundation.ScrollState = rememberScrollState(), headerAction: @Composable () -> Unit = {}, saveLabel: String = "保存", body: @Composable ColumnScope.() -> Unit) {
    var discard by remember { mutableStateOf(false) }
    fun close() { if (dirty) discard = true else onClose() }
    Dialog(onDismissRequest = { close() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        RoomBackdrop {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) { IconButton(onClick = { close() }) { Glyph("back", "返回") }; Text(title, modifier = Modifier.weight(1f), fontSize = 21.sp, fontFamily = RoomSerif); headerAction(); TextButton(enabled = canSave, onClick = onSave) { Text(saveLabel) } }
                tabs()
                Column(Modifier.weight(1f).verticalScroll(scroll).padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = body)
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
        if (!PromptEngine.isOption(value)) ToggleRow("启用条目", value.enabled) { value = value.copy(enabled = it) }
        if (value.marker) Note("发送时自动填入「${value.id}」内容。可在列表中调整顺序。") else {
            VariableField("提示词", value.content, { value = value.copy(content = it) }, 6)
            Note("只移动其中一句时，可写 [@1]这句话[/@]。1 表示最新消息之前，0 表示最新消息之后。")
            Text("消息角色", fontSize = 14.sp, color = Muted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("system", "user", "assistant").forEach { role -> FilterChip(selected = value.role == role, onClick = { value = value.copy(role = role) }, label = { Text(role) }) } }
            Row(verticalAlignment = Alignment.CenterVertically) { Text("按深度插入", modifier = Modifier.weight(1f)); Switch(checked = value.depth >= 0, onCheckedChange = { value = value.copy(depth = if (it) 4 else -1) }) }
            if (value.depth >= 0) NumberField("深度（0 为末尾）", value.depth, { n -> value = value.copy(depth = n) }, range = 0..1000)
            HorizontalDivider()
            Field("会话选项名称", value.optionName, { value = value.copy(optionName = it) }, hint = "留空表示普通提示词；填写后在聊天页显示开关。")
            if (value.optionName.isNotBlank()) {
                Field("选项分组", value.group, { value = value.copy(group = it) })
                Row(verticalAlignment = Alignment.CenterVertically) { Text("同组互斥单选", modifier = Modifier.weight(1f)); Switch(checked = value.exclusive, enabled = value.group.isNotBlank(), onCheckedChange = { value = value.copy(exclusive = it) }) }
            }
            NumberField("注入顺序 · injection_order", value.order, { n -> value = value.copy(order = n) })
            Note("支持 {{char}}、{{user}}、{{getvar::变量}}、{{setvar::变量::值}}、{{addvar::变量::值}} 等宏。")
        }
    }
}

@Composable fun SettingsEditor(section: String, original: Settings, vm: MioViewModel, onBack: () -> Unit) {
    if (section == "reading") { ReadingAppearanceScreen(original, vm, onBack); return }
    var value by remember(section, original.activeChannelId) { mutableStateOf(original) }
    var discard by remember { mutableStateOf(false) }
    var baseline by remember(section, original.activeChannelId) { mutableStateOf(original) }
    val running by vm.runningStory.collectAsStateWithLifecycle()
    val dirty = value != baseline
    fun close() { if (dirty) discard = true else onBack() }
    LaunchedEffect(original) { if (original == value) { baseline = original } }
    BackHandler { close() }
    val title = when (section) { "ai" -> "AI 连接"; "parameters" -> "生成参数"; else -> "阅读外观" }
    Page(title, if (section == "parameters") "当前渠道 · " + (value.channels.firstOrNull { it.id == value.activeChannelId }?.name ?: value.generationControls().name) else "所有设置保存在本机", { close() }) {
        when (section) {
            "parameters" -> {
                val controls = value.generationControls()
                item { Text(listOf(controls.name, value.model).filter { it.isNotBlank() }.joinToString(" · ")); Note(controls.explanation) }
                if (controls.name == "DeepSeek") {
                    item { ToggleRow("思考模式", value.reasoningEnabled) { value = value.copy(reasoningEnabled = it) } }
                    item {
                        Text("思考强度")
                        if (!value.reasoningEnabled) Note("开启思考模式后生效。")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("low" to "低", "high" to "高", "max" to "最高").forEach { (id, title) ->
                                FilterChip(selected = value.deepSeek.effort == id, enabled = value.reasoningEnabled, onClick = { value = value.copy(deepSeek = value.deepSeek.copy(effort = id)) }, label = { Text(title) })
                            }
                        }
                    }
                }
                if (controls.sampling) {
                    item {
                        val temperature = value.temperature.coerceAtMost(controls.temperatureMax.toDouble())
                        val label = if (controls.name == "DeepSeek") "温度（temperature）" else "温度"
                        Text("$label  ${"%.2f".format(temperature)}")
                        Slider(value = temperature.toFloat(), onValueChange = { value = value.copy(temperature = it.toDouble()) },
                            valueRange = 0f..controls.temperatureMax, enabled = controls.temperatureAllowed && (!controls.singleSampler || value.topP >= 1.0))
                        if (!controls.temperatureAllowed) Note("思考模式下温度不生效。关闭思考后可调节，范围为 0 到 2。")
                    }
                    item {
                        val effectiveP = if (controls.topPAllowed) value.topP.coerceAtLeast(controls.minP) else 1.0
                        Text("Top P  ${"%.3f".format(effectiveP)}")
                        Slider(value = effectiveP.toFloat(), enabled = controls.topPAllowed,
                            onValueChange = { value = value.copy(topP = it.toDouble()) }, valueRange = controls.minP.toFloat()..1f)
                        if (!controls.topPAllowed) Note("当前模型和模式自动决定 Top P，已保存的设置会在支持时恢复。")
                    }
                    if (controls.topK) item {
                        NumberField("Top K", value.topKByChannel[value.activeChannelId] ?: 0,
                            { value = value.copy(topKByChannel = value.topKByChannel + (value.activeChannelId to it)) },
                            hint = "0 表示交给模型决定。仅在兼容接口支持 top_k 时填写，按渠道保存。")
                    }
                }
                item { NumberField("最大回复 Tokens", value.maxTokens, { value = value.copy(maxTokens = it) },
                    hint = if (controls.name == "DeepSeek") "1 到 393216 Tokens。开启思考时，这个额度包含思考和最终回复。" else null,
                    range = 0..999999) }
                item { Field("输入上下文预算（字符）", value.contextChars.toString(), { it.toIntOrNull()?.let { n -> value = value.copy(contextChars = n) } }, hint = "每次回复时优先参考最近的对话。调大字符数，可以保留更多早期聊天内容。") }
                if (controls.name == "DeepSeek") {
                    item { Field("停止词", value.deepSeek.stopText, { value = value.copy(deepSeek = value.deepSeek.copy(stopText = it)) }, lines = 3, hint = "每行一个，最多 16 个。遇到任一停止词就结束回复。") }
                    item { ToggleRow("输出 JSON 对象", value.deepSeek.jsonOutput) { value = value.copy(deepSeek = value.deepSeek.copy(jsonOutput = it)) } }
                }
            }
            else -> {
                item { Text("字号  ${value.fontSize.toInt()}"); Slider(value = value.fontSize, onValueChange = { value = value.copy(fontSize = it) }, valueRange = 14f..28f, steps = 13) }
                item { Text("行距  ${"%.2f".format(value.lineHeight)}"); Slider(value = value.lineHeight, onValueChange = { value = value.copy(lineHeight = it) }, valueRange = 1.4f..2.3f) }
                item { Surface(shape = RoundedCornerShape(24.dp)) { Text("窗外的雨停了。\n\n“慢慢来，”Mio 说，“故事才刚刚开始。”", modifier = Modifier.padding(24.dp), fontFamily = RoomSerif, fontSize = value.fontSize.sp, lineHeight = (value.fontSize * value.lineHeight).sp) } }
            }
        }
        item { Button(onClick = { val submitted = value; if (section == "parameters") vm.saveGeneration(submitted) { baseline = submitted } else vm.saveSettings(submitted, null, null) { baseline = submitted } }, modifier = Modifier.fillMaxWidth()) { Text("保存设置") } }
    }
    if (discard) AlertDialog(onDismissRequest = { discard = false }, title = { Text("有未保存的设置") }, text = { Text("返回将放弃本次修改。") }, confirmButton = { TextButton(onClick = onBack) { Text("放弃修改") } }, dismissButton = { TextButton(onClick = { discard = false }) { Text("继续编辑") } })
}
