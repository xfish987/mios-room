package room.mios

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ChannelSettings(settings: Settings, vm: MioViewModel, onBack: () -> Unit) {
    var editing by remember { mutableStateOf<AiChannel?>(null) }
    val running by vm.runningStory.collectAsStateWithLifecycle()
    val keys by vm.keyStatus.collectAsStateWithLifecycle()
    Page("AI 连接", "每个渠道独立保存模型与密钥", onBack, actions = {
        IconButton(onClick = { editing = AiChannel(id = newId(), name = "自定义渠道", provider = "custom", baseUrl = "https://", model = "") }) { Glyph("plus", "新增渠道") }
    }) {
        item { Note("选择 DeepSeek、Grok 模板或自定义兼容接口。启动和切换渠道均不联网；只有拉取模型、测试连接和生成时调用 API。") }
        items(settings.channels, key = { it.id }) { channel ->
            Surface(shape = MaterialTheme.shapes.large) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = settings.activeChannelId == channel.id, enabled = running == null, onClick = { vm.activateChannel(channel.id) })
                    Column(Modifier.weight(1f).clickable { editing = channel }.padding(8.dp)) { Text(channel.name); Note(channel.model.ifBlank { "尚未选择模型" }) }
                    IconButton(onClick = { editing = channel }) { Glyph("edit", "编辑渠道 ${channel.name}") }
                }
            }
        }
        item { OutlinedButton(onClick = { editing = AiChannel(id = newId(), name = "DeepSeek") }, modifier = Modifier.fillMaxWidth()) { Text("从 DeepSeek 模板新建") } }
        item { OutlinedButton(onClick = { editing = AiChannel(id = newId(), name = "Grok", provider = "grok", baseUrl = "https://api.x.ai/v1", model = "grok-4.6", models = listOf("grok-4.6")) }, modifier = Modifier.fillMaxWidth()) { Text("从 Grok 模板新建") } }
        item {
            if (!keys.first || settings.model.isBlank()) {
                Button(onClick = { editing = settings.channels.firstOrNull { it.id == settings.activeChannelId } }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(if (!keys.first) "配置当前渠道 · 填写 API Key" else "配置当前渠道 · 选择模型")
                }
            } else {
                OutlinedButton(onClick = vm::testConnection, enabled = running == null, modifier = Modifier.fillMaxWidth()) { Text(if (running == "test") "测试中…" else "测试当前渠道") }
                Note("测试会发送简短文本，可能产生 API 费用。")
            }
        }
    }
    editing?.let { original ->
        var value by remember(original.id) { mutableStateOf(original) }
        var key by remember(original.id) { mutableStateOf("") }
        var choose by remember(original.id) { mutableStateOf(false) }
        var manual by remember(original.id) { mutableStateOf(false) }
        val busy by vm.modelsBusy.collectAsStateWithLifecycle()
        val status by vm.notice.collectAsStateWithLifecycle()
        val saved by produceState(false, original.id) { this.value = vm.hasChannelKey(original.id) }
        val hasKey = key.isNotBlank() || (saved && value.baseUrl == original.baseUrl)
        val issue = channelIssue(value, hasKey)
        fun changeEndpoint(next: AiChannel) {
            if (value.baseUrl != next.baseUrl) key = ""
            value = next; choose = false; manual = false
        }
        EditorShell("AI 渠道", value != original || key.isNotBlank(), { editing = null }, { vm.saveChannel(value, key) { editing = null } }, issue == null && running == null && !busy) {
            if (status.isNotBlank()) Note(status)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = value.provider == "deepseek", enabled = !busy, onClick = { if (value.provider != "deepseek") changeEndpoint(value.copy(provider = "deepseek", baseUrl = "https://api.deepseek.com", models = emptyList(), model = "")) }, label = { Text("DeepSeek") })
                FilterChip(selected = value.provider == "grok", enabled = !busy, onClick = { if (value.provider != "grok") changeEndpoint(value.copy(provider = "grok", baseUrl = "https://api.x.ai/v1", model = "grok-4.6", models = listOf("grok-4.6"))) }, label = { Text("Grok") })
                FilterChip(selected = value.provider == "custom", enabled = !busy, onClick = { value = value.copy(provider = "custom") }, label = { Text("自定义") })
            }
            if (value.provider == "custom") {
                var familiesOpen by remember { mutableStateOf(false) }
                val families = mapOf("auto" to "自动识别", "gemini" to "Gemini", "deepseek" to "DeepSeek", "openai" to "OpenAI", "claude" to "Claude", "custom" to "通用兼容")
                Box {
                    OutlinedButton(onClick = { familiesOpen = true }) { Text("生成参数 · " + (families[value.parameterFamily] ?: "自动识别")) }
                    DropdownMenu(expanded = familiesOpen, onDismissRequest = { familiesOpen = false }) {
                        families.forEach { (id, label) -> DropdownMenuItem(text = { Text(label) }, onClick = {
                            value = value.copy(parameterFamily = id); familiesOpen = false
                        }) }
                    }
                }
                Note("模型使用别名时，可手动选择参数类型。接口地址需支持 OpenAI 聊天格式。")
            }
            Field("渠道名称", value.name, { value = value.copy(name = it) })
            Field("API 地址", value.baseUrl, { if (!busy) changeEndpoint(value.copy(baseUrl = it, model = "", models = emptyList())) }, hint = "兼容 OpenAI 的 API 根地址，可包含 /v1")
            Field(if (saved && value.baseUrl == original.baseUrl) "API Key（已保存，留空保留）" else "API Key", key, { if (!busy) key = it }, secret = true)
            issue?.let { Note(it) }
            Button(onClick = { vm.fetchModels(value, key) { rows -> value = value.copy(models = rows); choose = true } }, enabled = !busy && channelIssue(value.copy(model = "_"), hasKey) == null, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "正在拉取…" else "拉取模型") }
            ExposedDropdownMenuBox(expanded = choose, onExpandedChange = { if (value.models.isNotEmpty()) choose = it }) {
                OutlinedTextField(value = value.model, onValueChange = {}, readOnly = true, label = { Text("选择模型") }, placeholder = { Text(if (value.models.isEmpty()) "先拉取模型" else "请从列表选择") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = choose) }, modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable))
                ExposedDropdownMenu(expanded = choose, onDismissRequest = { choose = false }, modifier = Modifier.heightIn(max = 320.dp)) {
                    value.models.forEach { model -> DropdownMenuItem(text = { Text(model) }, onClick = { value = value.copy(model = model); choose = false; manual = false }) }
                }
            }
            TextButton(onClick = { manual = !manual }) { Text(if (manual) "返回模型列表" else "无法拉取？手动填写") }
            if (manual) Field("手动模型名称", value.model, { value = value.copy(model = it) }, hint = "仅用于渠道不提供模型列表的情况；须与渠道的模型 ID 完全一致，含连字符。")
            Note("保存后激活此渠道。密钥经 Android Keystore 加密，不参与备份。")
        }
    }
}
