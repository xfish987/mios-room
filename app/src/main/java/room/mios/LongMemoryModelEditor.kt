package room.mios

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun LongMemoryModelEditor(original: Settings, vm: MioViewModel, onClose: () -> Unit) {
    var value by remember { mutableStateOf(original) }
    var baseline by remember { mutableStateOf(original) }
    var embeddingKey by remember { mutableStateOf("") }
    var summaryKey by remember { mutableStateOf("") }
    var clearEmbedding by remember { mutableStateOf(false) }
    var clearSummary by remember { mutableStateOf(false) }
    var chooseSummary by remember { mutableStateOf(false) }
    var manualSummary by remember { mutableStateOf(false) }
    var summaryChoices by remember { mutableStateOf<List<String>>(emptyList()) }
    var fetchedChatModels by remember { mutableStateOf<List<String>>(emptyList()) }
    var showPrompt by remember { mutableStateOf(false) }
    val keys by vm.keyStatus.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val summarySaved by vm.summaryKeySaved.collectAsStateWithLifecycle()
    val busy by vm.modelsBusy.collectAsStateWithLifecycle()
    val dirty = value != baseline || embeddingKey.isNotBlank() || summaryKey.isNotBlank() || clearEmbedding || clearSummary
    EditorShell("$MEMORY_PLUGIN_NAME · 记忆模型", dirty, onClose, {
        vm.saveLongMemorySettings(value, if (clearEmbedding) "" else embeddingKey.takeIf { it.isNotBlank() }, if (clearSummary) "" else summaryKey.takeIf { it.isNotBlank() }) {
            baseline = value; embeddingKey = ""; summaryKey = ""; clearEmbedding = false; clearSummary = false
        }
    }) {
        if (notice.isNotBlank()) Note(notice)
        ToggleRow("长期记忆默认开启", value.memoryEnabled) { value = value.copy(memoryEnabled = it) }
        Note("每段故事也可以单独开关。启用后，发送时召回本地记忆；总结与向量只在发送消息或明确的整理操作中调用 API，启动时不会自动联网。")
        ToggleRow("回复完成后整理较早历史", value.memoryAutoOrganize) { value = value.copy(memoryAutoOrganize = it) }
        Note("保留最近 6 条消息作为当前上下文；较早内容达到分段长度后才归档总结，不为每条回复生成小总结。某个片段总结失败时先跳过它，继续整理后面的片段，失败的片段稍后再重试。")
        HorizontalDivider()
        Text("总结模型", color = Ink)
        ToggleRow("沿用当前 AI 连接的地址与密钥", value.summaryUseChatModel) { value = value.copy(summaryUseChatModel = it) }
        if (value.summaryUseChatModel) {
            val route = value.summaryRoute()
            val activeChannel = value.channels.firstOrNull { it.id == value.activeChannelId }
            val fallbackChannel = AiChannel(id = value.activeChannelId, name = "当前 AI 连接", provider = "custom", baseUrl = value.baseUrl, model = value.model)
            val channelRows = (if (activeChannel == null) value.channels + fallbackChannel else value.channels).distinctBy { it.id }
            val routeChannel = value.channels.firstOrNull { it.id == value.summaryChannelId } ?: activeChannel
            val chatModels = channelRows.flatMap { channel ->
                val models = if (channel.id == value.activeChannelId && fetchedChatModels.isNotEmpty()) fetchedChatModels
                    else channel.models.ifEmpty { listOfNotNull(channel.model.ifBlank { null }) }
                models.map { Triple(channel.id, channel.name, it) }
            }.distinct()
            Note("当前使用：${routeChannel?.name ?: "当前 AI 连接"} · ${route.model.ifBlank { "尚未选择模型" }}。地址与密钥取自该渠道，不会另外调用总结服务。")
            Button(
                onClick = { vm.fetchModels(activeChannel ?: fallbackChannel, "") { rows -> fetchedChatModels = rows; chooseSummary = true } },
                enabled = !busy && (activeChannel?.baseUrl ?: value.baseUrl).startsWith("https://"),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (busy) "正在拉取…" else "拉取当前渠道的模型") }
            if (chatModels.isNotEmpty()) {
                ExposedDropdownMenuBox(expanded = chooseSummary, onExpandedChange = { chooseSummary = it }) {
                    OutlinedTextField(
                        value = value.summaryChatModel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("从 AI 模型中选择") },
                        placeholder = { Text(route.model.ifBlank { "沿用渠道当前模型" }) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = chooseSummary) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
                    )
                    ExposedDropdownMenu(expanded = chooseSummary, onDismissRequest = { chooseSummary = false }, modifier = Modifier.heightIn(max = 320.dp)) {
                        DropdownMenuItem(text = { Text("沿用渠道当前模型") }, onClick = { value = value.copy(summaryChannelId = "", summaryChatModel = ""); chooseSummary = false; manualSummary = false })
                        chatModels.forEach { (channelId, channelName, model) ->
                            DropdownMenuItem(text = { Text("$channelName · $model") }, onClick = { value = value.copy(summaryChannelId = channelId, summaryChatModel = model); chooseSummary = false; manualSummary = false })
                        }
                    }
                }
            } else {
                Note("还没有拉取到模型列表。可以先到「AI 连接」拉取模型，或在下面手动填写模型名称。")
            }
            TextButton(onClick = { manualSummary = !manualSummary }) { Text(if (manualSummary) "收起手动填写" else "手动填写模型名称") }
            if (manualSummary) Field("总结模型名称", value.summaryChatModel, { value = value.copy(summaryChatModel = it) }, hint = "留空则沿用渠道当前模型；须与渠道的模型 ID 完全一致")
        } else {
            Field("总结 API 地址", value.summaryUrl, { value = value.copy(summaryUrl = it) }, hint = "HTTPS Chat Completions 兼容地址，可包含 /v1")
            Field(if (summarySaved) "总结 API Key（已保存）" else "总结 API Key", summaryKey, { summaryKey = it; clearSummary = false }, secret = true)
            if (summarySaved) Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(clearSummary, { clearSummary = it }); Text("保存时清除独立总结密钥") }
            Button(
                onClick = { vm.fetchModels(AiChannel(id = "summary", name = "总结服务", provider = "custom", baseUrl = value.summaryUrl), summaryKey) { rows -> summaryChoices = rows; chooseSummary = true } },
                enabled = !busy && value.summaryUrl.startsWith("https://"),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (busy) "正在拉取…" else "拉取总结模型") }
            if (summaryChoices.isNotEmpty()) {
                ExposedDropdownMenuBox(expanded = chooseSummary, onExpandedChange = { chooseSummary = it }) {
                    OutlinedTextField(
                        value = value.summaryModel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("从总结服务的模型中选择") },
                        placeholder = { Text("先拉取模型") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = chooseSummary) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
                    )
                    ExposedDropdownMenu(expanded = chooseSummary, onDismissRequest = { chooseSummary = false }, modifier = Modifier.heightIn(max = 320.dp)) {
                        summaryChoices.forEach { model -> DropdownMenuItem(text = { Text(model) }, onClick = { value = value.copy(summaryModel = model); chooseSummary = false }) }
                    }
                }
            }
            Field("总结模型名称", value.summaryModel, { value = value.copy(summaryModel = it) }, hint = "可以从拉取到的列表选择，也可以手动填写")
        }
        TextButton(onClick = { showPrompt = true }) { Text("查看总结提示词") }
        HorizontalDivider()
        Text("向量模型", color = Ink)
        Field("向量 API 完整地址", value.embeddingUrl, { value = value.copy(embeddingUrl = it) })
        Field("向量模型名称", value.embeddingModel, { value = value.copy(embeddingModel = it) })
        Field(if (keys.second) "向量 API Key（已保存）" else "向量 API Key", embeddingKey, { embeddingKey = it; clearEmbedding = false }, secret = true)
        if (keys.second) Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(clearEmbedding, { clearEmbedding = it }); Text("保存时清除向量密钥") }
        Field("向量维度", value.dimensions.toString(), { it.toIntOrNull()?.let { dimension -> value = value.copy(dimensions = dimension) } }, hint = "自定义 32–8192；智谱 256–2048")
        ToggleRow("向接口发送 dimensions 参数", value.embeddingSendDimensions) { value = value.copy(embeddingSendDimensions = it) }
        Note("固定维度且不接受 dimensions 的服务可关闭此项。更换模型或维度后，只使用对应空间的新索引；没有可用向量时仍可本地关键词召回。")
        HorizontalDivider()
        Field("分段长度（字符）", value.memoryChunkChars.toString(), { it.toIntOrNull()?.let { n -> value = value.copy(memoryChunkChars = n) } }, hint = "800–4000，默认 2200")
        Field("查询向量等待上限（毫秒）", value.memoryRetrievalTimeoutMs.toString(), { it.toLongOrNull()?.let { n -> value = value.copy(memoryRetrievalTimeoutMs = n) } }, hint = "100–1500，默认 650；超时使用本地关键词，不等待总结")
        Field("记忆召回预算（估算 Tokens）", value.memoryTokenBudget.toString(), { it.toIntOrNull()?.let { n -> value = value.copy(memoryTokenBudget = n) } }, hint = "512–8000；先保证当前上下文，再使用记忆预算")
    }
    if (showPrompt) AlertDialog(
        onDismissRequest = { showPrompt = false },
        title = { Text("总结提示词") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("这段文本作为 system 消息，与片段原文一起发送给总结模型。模型只输出 JSON，App 在本地校验后写入记忆。", color = Muted, fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                Text(MEMORY_SUMMARY_PROMPT, fontSize = 13.sp, lineHeight = 20.sp)
            }
        },
        confirmButton = { TextButton({ showPrompt = false }) { Text("关闭") } },
    )
}
