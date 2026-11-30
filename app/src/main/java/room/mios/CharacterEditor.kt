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
import java.io.InputStream
import java.util.Base64

fun InputStream.readBytesLimited(limit: Int): ByteArray = use {
    val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(8192)
    while (true) { val n = read(buffer); if (n < 0) break; require(out.size() + n <= limit) { "文件过大" }; out.write(buffer, 0, n) }
    out.toByteArray()
}

@Composable fun CharacterEditor(original: Character, onClose: () -> Unit, onSave: (Character) -> Unit, initialPage: Int = 0, onCopyGlobal: ((JsonObject) -> Unit)? = null) {
    var value by remember { mutableStateOf(original) }
    var avatarBusy by remember { mutableStateOf(false) }
    var page by remember(initialPage) { mutableIntStateOf(initialPage) }
    var regex by remember { mutableStateOf<JsonObject?>(null) }
    var notice by remember { mutableStateOf("") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun export(uri: android.net.Uri?, png: Boolean) {
        if (uri == null) return
        scope.launch {
            notice = runCatching { withContext(Dispatchers.IO) {
                val bytes = if (png) {
                    val bitmap = android.graphics.BitmapFactory.decodeResource(context.resources, R.drawable.app_icon)
                    val fallback = java.io.ByteArrayOutputStream().apply { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, this) }.toByteArray()
                    bitmap.recycle()
                    CharacterCards.png(value, fallback)
                } else CharacterCards.json(value).toByteArray(Charsets.UTF_8)
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("无法写入文件")
            }; "角色卡已导出" }.getOrElse { it.message ?: "导出失败" }
        }
    }
    val jsonExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { export(it, false) }
    val pngExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { export(it, true) }
    val editorScroll = androidx.compose.foundation.rememberScrollState()
    EditorShell(if (initialPage == 1) "世界书管理" else if (initialPage == 2) "角色正则" else "角色档案", value != original, onClose, { onSave(value) }, value.name.isNotBlank() && !avatarBusy, scroll = editorScroll, tabs = {
        Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("角色", "世界书", "正则", "导出").forEachIndexed { i, title -> FilterChip(selected = page == i, onClick = { page = i }, label = { Text(title) }) } }
    }) {
        if (notice.isNotBlank()) Note(notice)
        when (page) {
            0 -> {
                AvatarPicker(value.name, value.avatarPng, { value = value.copy(avatarPng = it) }, { avatarBusy = it })
                Field("名字 · name", value.name, { value = value.copy(name = it) })
                ToggleRow("聊天专用角色", value.chatCharacter) { value = value.copy(chatCharacter = it) }
                Note("开启后显示在「聊天角色」名单；点卡片直接进入聊天。关闭后仍可从角色菜单或首页「和谁聊天」进入聊天。")
                if (value.chatCharacter) Field("背景旁白 · 首次对话", value.chatBackground, { value = value.copy(chatBackground = it) }, 4)
                Field("角色描述 · description", value.description, { value = value.copy(description = it) }, 4)
                Field("性格 · personality", value.personality, { value = value.copy(personality = it) }, 2)
                Field("故事背景 · scenario", value.scenario, { value = value.copy(scenario = it) }, 3)
                Field("开场白 · first_mes", value.greeting, { value = value.copy(greeting = it) }, 4)
                Field("对话示例 · mes_example", value.examples, { value = value.copy(examples = it) }, 3)
                Field("系统提示词 · system_prompt", value.systemPrompt, { value = value.copy(systemPrompt = it) }, 3)
                Field("后置指令 · post_history_instructions", value.postHistoryInstructions, { value = value.copy(postHistoryInstructions = it) }, 3)
                Field("输出格式 · output_format", value.outputFormat, { value = value.copy(outputFormat = it) }, 3)
                Field("备选开场白（空行分隔）", value.alternateGreetings.joinToString("\n\n"), { value = value.copy(alternateGreetings = it.split("\n\n").filter(String::isNotBlank)) }, 3)
                Field("作者备注 · creator_notes", value.creatorNotes, { value = value.copy(creatorNotes = it) }, 2)
                Field("作者 · creator", value.creator, { value = value.copy(creator = it) })
                Field("角色版本 · character_version", value.characterVersion, { value = value.copy(characterVersion = it) })
                Field("标签（逗号分隔）", value.tags.joinToString(","), { value = value.copy(tags = it.split(',', '，').map(String::trim).filter(String::isNotBlank)) })
            }
            1 -> {
                WorldBookFields(value.book, { value = value.copy(book = it) }, editorScroll, onCopyGlobal)

            }
            else -> {
                if (page == 2) {
                    Note("${value.regexScripts.size} 条正则随此角色卡保存，只对该角色的消息生效；展示正则不改写原始聊天，发送正则只处理出站文本，世界书内容不受影响。导出为 CCv3 的 extensions.regex_scripts。")
                    value.regexScripts.forEach { rule ->
                        Surface(shape = MaterialTheme.shapes.medium) {
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) { Text(rule.str("scriptName", "正则"), modifier = Modifier.weight(1f)); Switch(checked = !rule.bool("disabled"), onCheckedChange = { on -> value = value.copy(regexScripts = value.regexScripts.map { if (it === rule) it.changed("disabled" to JsonPrimitive(!on)) else it }) }) }
                                TavernRegex.error(rule)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                    IconButton(onClick = { regex = rule }) { Glyph("edit", "编辑角色正则 ${rule.str("scriptName")}") }
                                    IconButton(onClick = { value = value.copy(regexScripts = value.regexScripts.filterNot { it === rule }) }) { Glyph("delete", "删除角色正则 ${rule.str("scriptName")}") }
                                }
                            }
                        }
                    }
                    OutlinedButton(onClick = { regex = buildJsonObject { put("id", newId()); put("scriptName", "新角色正则"); put("findRegex", "/pattern/g"); put("replaceString", ""); put("placement", JsonArray(listOf(JsonPrimitive(2)))); put("markdownOnly", true); put("runOnEdit", true) } }, modifier = Modifier.fillMaxWidth()) { Text("新增角色正则") }
                } else {
                Note("导出标准 Character Card V3。PNG 含 ccv3 和 chara 元数据；未识别的原始扩展字段继续保留，不自动下载远程资源。导出包含当前编辑内容。")
                Button(onClick = { jsonExport.launch("${value.name.ifBlank { "character" }}.json") }, enabled = value.name.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("导出 JSON 角色卡") }
                OutlinedButton(onClick = { pngExport.launch("${value.name.ifBlank { "character" }}.png") }, enabled = value.name.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("导出 PNG 角色卡") }
                }
            }
        }
    }
    regex?.let { rule -> RegexEditor(rule, { regex = null }, { changed ->
        value = value.copy(regexScripts = if (value.regexScripts.any { it.str("id") == changed.str("id") }) value.regexScripts.map { if (it.str("id") == changed.str("id")) changed else it } else value.regexScripts + changed); regex = null
    }, "角色正则") }

}

@Composable fun ToggleRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) { Text(title, Modifier.weight(1f)); Switch(checked = checked, onCheckedChange = onChange) }
}

@Composable fun WorldEntryEditor(original: JsonObject, onClose: () -> Unit, onSave: (JsonObject?) -> Unit) {
    var v by remember { mutableStateOf(original) }
    fun str(key: String, text: String) { v = v.changed(key to JsonPrimitive(text)) }
    var primary by remember { mutableStateOf(original.strings("keys").ifEmpty { original.strings("key") }.joinToString(",")) }
    var secondary by remember { mutableStateOf(original.strings("secondary_keys").ifEmpty { original.strings("keysecondary") }.joinToString(",")) }
    fun keywords(raw: String) = JsonArray(raw.split(',', '，').map(String::trim).filter(String::isNotEmpty).map(::JsonPrimitive))
    fun updated() = JsonObject(v - "key" - "keysecondary").changed("keys" to keywords(primary), "secondary_keys" to keywords(secondary))
    val position = WorldInfo.position(v)
    var depthText by remember { mutableStateOf(WorldInfo.depth(original).toString()) }
    fun place(at: String = position, role: String = WorldInfo.role(v)) {
        v = WorldInfo.withPlacement(v, at, depthText.toIntOrNull() ?: WorldInfo.depth(v), role)
    }
    EditorShell("世界书条目", v != original || primary != original.strings("keys").joinToString(",") || secondary != original.strings("secondary_keys").joinToString(","), onClose, { onSave(updated()) }, canSave = position != "at_depth" || depthText.toIntOrNull() != null) {
        Field("标题", v.str("name", v.str("comment")), { str("name", it) })
        Field("主关键词（逗号分隔）", primary, { primary = it })
        Field("次关键词（逗号分隔）", secondary, { secondary = it })
        Field("正文", v.str("content"), { str("content", it) }, 6)
        ToggleRow("启用", v.bool("enabled", true)) { v = v.changed("enabled" to JsonPrimitive(it)) }
        ToggleRow("常驻（不需要关键词）", v.bool("constant")) { v = v.changed("constant" to JsonPrimitive(it)) }
        ToggleRow("次关键词筛选（匹配任一）", v.bool("selective")) { v = v.changed("selective" to JsonPrimitive(it)) }
        ToggleRow("区分大小写", v.bool("case_sensitive")) { v = v.changed("case_sensitive" to JsonPrimitive(it)) }
        ToggleRow("关键词使用正则", v.bool("use_regex")) { v = v.changed("use_regex" to JsonPrimitive(it)) }
        Field("插入顺序", v.num("insertion_order", 100).toString(), { it.toIntOrNull()?.let { n -> v = v.changed("insertion_order" to JsonPrimitive(n)) } })
        Text("插入位置")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("before_char" to "角色前", "after_char" to "角色后", "at_depth" to "指定深度").forEach { (at, label) ->
                FilterChip(selected = position == at, onClick = { place(at) }, label = { Text(label) })
            }
        }
        if (position == "at_depth") {
            Field("插入深度", depthText, { input ->
                if (input.all(Char::isDigit)) {
                    depthText = input
                    if (input.toIntOrNull() != null) place()
                }
            }, hint = "0 插在最新消息之后，1 插在最新消息之前。")
            Text("消息身份")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("system" to "系统", "user" to "用户", "assistant" to "助手").forEach { (role, label) ->
                    FilterChip(selected = WorldInfo.role(v) == role, onClick = { place(role = role) }, label = { Text(label) })
                }
            }
        }
        TextButton(onClick = { onSave(null) }) { Text("删除此条目") }
    }
}

@Composable fun WorldBookFields(book: JsonObject, onChange: (JsonObject) -> Unit, scroll: androidx.compose.foundation.ScrollState, onCopyGlobal: ((JsonObject) -> Unit)? = null) {
    var expanded by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var selected by remember { mutableStateOf<JsonObject?>(null) }
    var selectedIndex by remember { mutableIntStateOf(-1) }
    val bookImport = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { notice = runCatching {
            val book = withContext(Dispatchers.IO) { codec.parseToJsonElement(context.contentResolver.openInputStream(uri)?.readBytesLimited(4_000_000)?.toString(Charsets.UTF_8) ?: error("无法读取世界书")).jsonObject }
            val normalized = WorldInfo.entries(book).map { entry -> entry.changed("keys" to JsonArray(entry.strings("keys").ifEmpty { entry.strings("key") }.map(::JsonPrimitive)), "secondary_keys" to JsonArray(entry.strings("secondary_keys").ifEmpty { entry.strings("keysecondary") }.map(::JsonPrimitive)), "enabled" to JsonPrimitive(entry.bool("enabled", !entry.bool("disable"))), "insertion_order" to JsonPrimitive(entry.num("insertion_order", entry.num("order", 100))), "position" to JsonPrimitive(entry.str("position").ifBlank { if (entry.num("position") == 1) "after_char" else "before_char" })) }
            onChange(book.changed("entries" to JsonArray(normalized))); "世界书已载入"
        }.getOrElse { it.message ?: "世界书导入失败" } }
    }
    if (notice.isNotBlank()) Note(notice)
    val title = book.str("name").ifBlank { "未命名世界书" }
    MenuRow("book", title, "扫描 ${book.num("scan_depth", 2)} 条消息 · ${book.num("token_budget", 2048)} tokens · ${if (expanded) "收起设置" else "展开设置"}") { expanded = !expanded }
    if (expanded) {
                Field("世界书名称", book.str("name"), { onChange(book.changed("name" to JsonPrimitive(it))) })
                Field("扫描最近消息数", book.num("scan_depth", 2).toString(), { it.toIntOrNull()?.let { n -> onChange(book.changed("scan_depth" to JsonPrimitive(n.coerceIn(1, 100)))) } })
                Field("世界书预算（Tokens 估算）", book.num("token_budget", 2048).toString(), { it.toIntOrNull()?.let { n -> onChange(book.changed("token_budget" to JsonPrimitive(n.coerceIn(1, 32000)))) } })
                ToggleRow("递归扫描", book.bool("recursive_scanning")) { onChange(book.changed("recursive_scanning" to JsonPrimitive(it))) }
        TextButton(onClick = { expanded = false }) { Text("完成设置") }
    }
                OutlinedButton(onClick = { bookImport.launch(arrayOf("application/json", "text/*")) }, modifier = Modifier.fillMaxWidth()) { Text("导入世界书 JSON") }
    WorldEntryList(remember(book) { WorldInfo.entries(book) }, scroll,
        onEdit = { index -> selectedIndex = index; selected = WorldInfo.entries(book)[index] },
        onReorder = { rows -> onChange(book.changed("entries" to JsonArray(rows))) })
                Button(onClick = { selectedIndex = -1; selected = buildJsonObject { put("id", WorldInfo.entries(book).size); put("name", "新条目"); put("enabled", true); put("content", ""); put("keys", JsonArray(emptyList())); put("position", "before_char") } }, modifier = Modifier.fillMaxWidth()) { Text("新增世界书条目") }
    if (onCopyGlobal != null && book.isNotEmpty()) {
        OutlinedButton(onClick = { onCopyGlobal(book) }) { Text("另存为全局世界书") }
        TextButton(onClick = { onChange(JsonObject(emptyMap())) }) { Text("移除角色世界书") }
    }
    selected?.let { entry ->
        WorldEntryEditor(entry, { selected = null }, { changed ->
            val rows = WorldInfo.entries(book).toMutableList()
            if (selectedIndex < 0) { if (changed != null) rows.add(changed) } else if (changed == null) rows.removeAt(selectedIndex) else rows[selectedIndex] = changed
            onChange(book.changed("entries" to JsonArray(rows))); selected = null
        })
    }
}
