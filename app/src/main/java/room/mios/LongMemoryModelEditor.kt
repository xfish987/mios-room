package room.mios

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable fun LongMemoryModelEditor(original: Settings, vm: MioViewModel, onClose: () -> Unit) {
    var value by remember { mutableStateOf(original) }
    var baseline by remember { mutableStateOf(original) }
    var embeddingKey by remember { mutableStateOf("") }
    var summaryKey by remember { mutableStateOf("") }
    var clearEmbedding by remember { mutableStateOf(false) }
    var clearSummary by remember { mutableStateOf(false) }
    val keys by vm.keyStatus.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val summarySaved by vm.summaryKeySaved.collectAsStateWithLifecycle()
    EditorShell("记忆模型", value != baseline || embeddingKey.isNotBlank() || summaryKey.isNotBlank() || clearEmbedding || clearSummary, onClose, {
        vm.saveLongMemorySettings(value, if (clearEmbedding) "" else embeddingKey.takeIf { it.isNotBlank() }, if (clearSummary) "" else summaryKey.takeIf { it.isNotBlank() }) {
            baseline = value; embeddingKey = ""; summaryKey = ""; clearEmbedding = false; clearSummary = false
        }
    }) {
        if (notice.isNotBlank()) Note(notice)
        ToggleRow("长期记忆默认开启", value.memoryEnabled) { value = value.copy(memoryEnabled = it) }
        Note("每段故事也可以单独开关。启用后，发送时召回本地记忆；总结与向量只在发送消息或明确的整理操作中调用 API，启动时不会自动联网。")
        ToggleRow("回复完成后整理较早历史", value.memoryAutoOrganize) { value = value.copy(memoryAutoOrganize = it) }
        Note("保留最近 6 条消息作为当前上下文；较早内容达到分段长度后才归档总结，不为每条回复生成小总结。")
        HorizontalDivider()
        Text("总结模型", color = Ink)
        ToggleRow("沿用当前 AI 连接的模型与密钥", value.summaryUseChatModel) { value = value.copy(summaryUseChatModel = it) }
        if (!value.summaryUseChatModel) {
            Field("总结 API 地址", value.summaryUrl, { value = value.copy(summaryUrl = it) }, hint = "HTTPS Chat Completions 兼容地址，可包含 /v1")
            Field("总结模型名称", value.summaryModel, { value = value.copy(summaryModel = it) })
            Field(if (summarySaved) "总结 API Key（已保存）" else "总结 API Key", summaryKey, { summaryKey = it; clearSummary = false }, secret = true)
            if (summarySaved) Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(clearSummary, { clearSummary = it }); Text("保存时清除独立总结密钥") }
        }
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
}
