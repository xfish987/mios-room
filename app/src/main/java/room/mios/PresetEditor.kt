package room.mios

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

@Composable fun PresetEditor(original: Preset, onClose: () -> Unit, onSave: (Preset) -> Unit) {
    var value by remember { mutableStateOf(original) }
    var selected by remember { mutableStateOf<PromptEntry?>(null) }
    var regex by remember { mutableStateOf<JsonObject?>(null) }
    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var notice by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope(); val context = LocalContext.current
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { notice = runCatching { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(TavernPresets.json(value)) } ?: error("无法写入文件") }; "已导出 SillyTavern 预设" }.getOrElse { it.message ?: "导出失败" } }
    }
    EditorShell("提示词预设", value != original, onClose, { onSave(value) }, value.name.isNotBlank() && value.entries.isNotEmpty(), tabs = {
        Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("提示词", "正则", "格式").forEachIndexed { i, name -> FilterChip(selected = tab == i, onClick = { tab = i }, label = { Text(name) }) } }
    }) {
        Field("预设名称", value.name, { value = value.copy(name = it) })
        if (notice.isNotBlank()) Note(notice)
        when (tab) {
            0 -> {
                Note("SillyTavern prompts / prompt_order：从上到下编排，固定动态标记可关闭。房间内的选项覆盖值独立保存。")
                Field("搜索提示词", query, { query = it })
                value.entries.forEachIndexed { index, entry -> if (entry.name.contains(query, true)) {
                    Surface(shape = MaterialTheme.shapes.medium) {
                        Column(Modifier.fillMaxWidth().padding(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).clickable { selected = entry }.padding(8.dp)) { Text("${index + 1}. ${entry.name}"); Note(if (entry.marker) "动态标记 · ${entry.id}" else "${entry.role}" + if (entry.depth >= 0) " · 深度 ${entry.depth}" else "") }
                                Switch(checked = entry.enabled, onCheckedChange = { on -> value = value.copy(entries = value.entries.map { if (it.id == entry.id) it.copy(enabled = on) else it }) })
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                IconButton(enabled = index > 0, onClick = { val rows = value.entries.toMutableList(); java.util.Collections.swap(rows, index, index - 1); value = value.copy(entries = rows) }) { Glyph("up", "上移 ${entry.name}") }
                                IconButton(enabled = index < value.entries.lastIndex, onClick = { val rows = value.entries.toMutableList(); java.util.Collections.swap(rows, index, index + 1); value = value.copy(entries = rows) }) { Glyph("down", "下移 ${entry.name}") }
                                IconButton(onClick = { selected = entry }) { Glyph("edit", "编辑 ${entry.name}") }
                                if (!entry.marker) IconButton(onClick = { value = value.copy(entries = value.entries.filterNot { it.id == entry.id }) }) { Glyph("delete", "删除 ${entry.name}") }
                            }
                        }
                    }
                } }
                OutlinedButton(onClick = { selected = PromptEntry() }, modifier = Modifier.fillMaxWidth()) { Text("新增提示词") }
            }
            1 -> {
                Note("${value.regexScripts.size} 条正则随此预设保存。展示正则不改原始聊天；发送正则只处理出站文本。正文 HTML 本地渲染，脚本可运行；无宿主 API、联网或文件访问。")
                value.regexScripts.forEach { rule ->
                    Surface(shape = MaterialTheme.shapes.medium) {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) { Text(rule.str("scriptName", "正则"), modifier = Modifier.weight(1f)); Switch(checked = !rule.bool("disabled"), onCheckedChange = { on -> value = value.copy(regexScripts = value.regexScripts.map { if (it === rule) it.changed("disabled" to JsonPrimitive(!on)) else it }) }) }
                            TavernRegex.error(rule)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                IconButton(onClick = { regex = rule }) { Glyph("edit", "编辑正则 ${rule.str("scriptName")}") }
                                IconButton(onClick = { value = value.copy(regexScripts = value.regexScripts.filterNot { it === rule }) }) { Glyph("delete", "删除正则 ${rule.str("scriptName")}") }
                            }
                        }
                    }
                }
                OutlinedButton(onClick = { regex = buildJsonObject { put("id", newId()); put("scriptName", "新正则"); put("findRegex", "/pattern/g"); put("replaceString", ""); put("placement", JsonArray(listOf(JsonPrimitive(2)))); put("markdownOnly", true); put("runOnEdit", true) } }, modifier = Modifier.fillMaxWidth()) { Text("新增正则") }
            }
            else -> {
                listOf("wi_format" to "世界书格式 · {0}", "scenario_format" to "场景格式 · {{scenario}}", "personality_format" to "性格格式 · {{personality}}", "new_chat_prompt" to "新聊天提示词", "new_example_chat_prompt" to "示例对话前缀", "continue_nudge_prompt" to "继续提示词", "assistant_prefill" to "Assistant 预填").forEach { (key, label) -> Field(label, value.source.str(key), { value = value.copy(source = value.source.changed(key to JsonPrimitive(it))) }, 2) }
                ToggleRow("合并相邻 system 消息", value.source.bool("squash_system_messages")) { value = value.copy(source = value.source.changed("squash_system_messages" to JsonPrimitive(it))) }
                Note("保留导入的扩展与未知字段。Tavern Helper、STscript、远程素材及 JavaScript 不执行；外部扩展宏若未兼容会在发送前提示。")
                OutlinedButton(onClick = { exporter.launch("${value.name}.json") }, modifier = Modifier.fillMaxWidth()) { Text("导出 SillyTavern 预设 JSON") }
            }
        }
    }
    selected?.let { entry -> PromptEntryEditor(entry, { selected = null }, { changed -> value = value.copy(entries = if (value.entries.any { it.id == changed.id }) value.entries.map { if (it.id == changed.id) changed else it } else value.entries + changed); selected = null }) }
    regex?.let { rule -> RegexEditor(rule, { regex = null }, { changed -> value = value.copy(regexScripts = if (value.regexScripts.any { it.str("id") == changed.str("id") }) value.regexScripts.map { if (it.str("id") == changed.str("id")) changed else it } else value.regexScripts + changed); regex = null }) }
}

@Composable fun RegexEditor(original: JsonObject, onClose: () -> Unit, onSave: (JsonObject) -> Unit, title: String = "预设正则") {
    var v by remember { mutableStateOf(original) }
    var test by remember { mutableStateOf("") }
    fun str(key: String, text: String) { v = v.changed(key to JsonPrimitive(text)) }
    EditorShell(title, v != original, onClose, { onSave(v) }, v.str("scriptName").isNotBlank() && TavernRegex.error(v) == null) {
        Field("名称 · scriptName", v.str("scriptName"), { str("scriptName", it) })
        Field("查找 · findRegex", v.str("findRegex"), { str("findRegex", it) }, 3)
        TavernRegex.error(v)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Field("替换 · replaceString", v.str("replaceString"), { str("replaceString", it) }, 5)
        Field("裁剪 · trimStrings（每行一项）", if (v["trimStrings"] is JsonArray) v.strings("trimStrings").joinToString("\n") else v.str("trimStrings"), { v = v.changed("trimStrings" to JsonArray(it.lines().filter(String::isNotEmpty).map(::JsonPrimitive))) }, 2)
        val placements = when (val p = v["placement"]) { is JsonArray -> p.mapNotNull { it.jsonPrimitive.intOrNull }; is JsonPrimitive -> listOfNotNull(p.intOrNull); else -> emptyList() }
        listOf(1 to "用户输入", 2 to "AI 回复", 5 to "世界书").forEach { (id, title) -> ToggleRow(title, id in placements) { on -> v = v.changed("placement" to JsonArray((if (on) placements + id else placements - id).map(::JsonPrimitive))) } }
        listOf("disabled" to "禁用", "runOnEdit" to "编辑后运行", "markdownOnly" to "仅影响展示", "promptOnly" to "仅影响发送").forEach { (key, title) -> ToggleRow(title, v.bool(key)) { v = v.changed(key to JsonPrimitive(it)) } }
        Note("展示与发送均不勾选时，两个阶段都运行；同时勾选时，各自在对应阶段运行。")
        listOf("minDepth" to "最小深度（空为不限）", "maxDepth" to "最大深度（空为不限）").forEach { (key, title) -> Field(title, v.str(key), { v = v.changed(key to (it.toIntOrNull()?.let(::JsonPrimitive) ?: JsonNull)) }) }
        Field("查找宏替换（0 关闭 / 1 原样 / 2 转义）", v.num("substituteRegex").toString(), { it.toIntOrNull()?.let { n -> v = v.changed("substituteRegex" to JsonPrimitive(n.coerceIn(0, 2))) } })
        Field("测试输入", test, { test = it }, 3)
        Note("测试输出：\n" + runCatching { TavernRegex.apply(test, listOf(v.changed("disabled" to JsonPrimitive(false), "placement" to JsonArray(listOf(JsonPrimitive(2))))), 2, !v.bool("promptOnly")) }.getOrDefault("表达式无效"))
    }
}
