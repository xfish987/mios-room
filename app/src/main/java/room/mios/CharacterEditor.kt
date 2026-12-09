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

@Composable fun CharacterEditor(original: Character, generateOpening: OpeningGenerator, onClose: () -> Unit, onSave: (Character) -> Unit, initialPage: Int = 0, onCopyGlobal: ((JsonObject) -> Unit)? = null) {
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
                context.writeCharacterCard(uri, value, png)
            }; "角色卡已导出" }.getOrElse { it.message ?: "导出失败" }
        }
    }
    val jsonExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { export(it, false) }
    val pngExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { export(it, true) }
    var target by remember { mutableStateOf<String?>(null) }
    var opening by remember { mutableIntStateOf(0) }
    var replace by remember { mutableStateOf(false) }
    fun field(key: String, text: String) { value = value.withWritingField(key, text) }
    val editorScroll = androidx.compose.foundation.rememberScrollState()
    EditorShell(if (initialPage == 1) "世界书管理" else if (initialPage == 2) "角色正则" else "角色档案", value != original, onClose, { onSave(value) }, value.name.isNotBlank() && !avatarBusy, scroll = editorScroll, headerAction = {
        IconButton(onClick = { replace = true }) { Glyph("search", "全卡查找替换") }
    }, tabs = {
        Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("角色", "世界书", "正则", "导出").forEachIndexed { i, title -> FilterChip(selected = page == i, onClick = { page = i }, label = { Text(title) }) } }
    }) {
        if (notice.isNotBlank()) Note(notice)
        when (page) {
            0 -> {
                AvatarPicker(value.name, value.avatarPng, { value = value.copy(avatarPng = it) }, { avatarBusy = it })
                Field("名字 · name", value.name, { value = value.copy(name = it) })
                ToggleRow("聊天专用角色", value.chatCharacter) { value = value.copy(chatCharacter = it) }
                Note("开启后显示在「聊天角色」名单；点卡片直接进入聊天。关闭后仍可从角色菜单或首页「和谁聊天」进入聊天。")
                if (value.chatCharacter) VariableField("背景旁白 · 首次对话", value.chatBackground, { value = value.copy(chatBackground = it) }, 4)
                for ((key, label) in writingLabels) {
                    WritingField(label, value.writingField(key), { field(key, it) }, { target = key })
                }
                if (value.chatCharacter) {
                    Text("聊天开场气泡")
                    val bubbles = value.chatOpening()
                    fun change(index: Int, turn: ChatTurn) {
                        value = value.copy(openingBubbles = bubbles.toMutableList().apply { set(index, turn) })
                    }
                    bubbles.forEachIndexed { index, turn ->
                        Row {
                            listOf("assistant" to "角色", "user" to "用户").forEach { (role, label) ->
                                FilterChip(selected = turn.role == role, onClick = { change(index, turn.copy(role = role)) }, label = { Text(label) })
                            }
                            TextButton(onClick = { value = value.removeWritingDraft("bubble", index).copy(openingBubbles = bubbles.filterIndexed { i, _ -> i != index }) }) { Text("删除") }
                        }
                        WritingField("第 ${index + 1} 条气泡", turn.content, { change(index, turn.copy(content = it)) }, { target = "bubble:$index" })
                    }
                    TextButton(onClick = { value = value.copy(openingBubbles = bubbles + ChatTurn("assistant", "")) }) { Text("添加开场气泡") }
                }
                val count = value.alternateGreetings.size + 1
                var menu by remember { mutableStateOf(false) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        TextButton(onClick = { menu = true }) { Text("开场白 ${opening + 1} / $count ▾") }
                        DropdownMenu(menu, { menu = false }) {
                            repeat(count) { i -> DropdownMenuItem(text = { Text("开场白 ${i + 1}") }, onClick = { opening = i; menu = false }) }
                        }
                    }
                    TextButton(onClick = { value = value.copy(alternateGreetings = value.alternateGreetings + ""); opening = count }) { Text("新增") }
                    TextButton(enabled = count > 1, onClick = {
                        val remaining = (listOf(value.greeting) + value.alternateGreetings).toMutableList().apply { removeAt(opening) }
                        value = value.removeWritingDraft("opening", opening).copy(greeting = remaining.first(), alternateGreetings = remaining.drop(1))
                        opening = opening.coerceAtMost(remaining.lastIndex)
                    }) { Text("删除") }
                }
                val openingKey = "opening:$opening"
                WritingField("开场白 ${opening + 1}", value.writingField(openingKey), { field(openingKey, it) }, { target = openingKey })
                VariableField("对话示例 · mes_example", value.examples, { value = value.copy(examples = it) }, 3)
                VariableField("系统提示词 · system_prompt", value.systemPrompt, { value = value.copy(systemPrompt = it) }, 3)
                VariableField("后置指令 · post_history_instructions", value.postHistoryInstructions, { value = value.copy(postHistoryInstructions = it) }, 3)
                VariableField("输出格式 · output_format", value.outputFormat, { value = value.copy(outputFormat = it) }, 3)
                val note = value.authorDepthNote
                fun updateNote(key: String, field: JsonPrimitive) {
                    val ext = value.cardData["extensions"] as? JsonObject ?: JsonObject(emptyMap())
                    value = value.copy(cardData = value.cardData.changed("extensions" to ext.changed("depth_prompt" to note.changed(key to field))))
                }
                VariableField("作者注释", note.str("prompt"), { updateNote("prompt", JsonPrimitive(it)) }, 3)
                NumberField("作者注释深度", WorldInfo.depth(note), { updateNote("depth", JsonPrimitive(it)) }, range = 0..1000)
                VariableField("作者备注 · creator_notes", value.creatorNotes, { value = value.copy(creatorNotes = it) }, 2)
                Field("作者 · creator", value.creator, { value = value.copy(creator = it) })
                Field("角色版本 · character_version", value.characterVersion, { value = value.copy(characterVersion = it) })
                Field("标签（逗号分隔）", value.tags.joinToString(","), { value = value.copy(tags = it.split(',', '，').map(String::trim).filter(String::isNotBlank)) })
            }
            1 -> {
                WorldBookFields(value.book, { value = value.copy(book = it) }, editorScroll, onCopyGlobal)

            }
            else -> {
                if (page == 2) {
                    Note("${value.regexScripts.size} 条正则随此角色卡保存，可处理用户输入、AI 回复和发给模型的世界书内容。展示规则仅改变阅读效果。导出为 CCv3 的 extensions.regex_scripts。")
                    RegexRuleList(value.regexScripts, { value = value.copy(regexScripts = it) }, { regex = it })
                OutlinedButton(onClick = { regex = buildJsonObject { put("id", newId()); put("scriptName", "新角色正则"); put("findRegex", "/pattern/g"); put("replaceString", ""); put("placement", JsonArray(listOf(JsonPrimitive(2)))); put("markdownOnly", true); put("runOnEdit", true) } }, modifier = Modifier.fillMaxWidth()) { Text("新增角色正则") }
                } else {
                Note("导出标准 Character Card V3。PNG 含 ccv3 和 chara 元数据；未识别的原始扩展字段继续保留，不自动下载远程资源。导出包含当前编辑内容。")
                Button(onClick = { jsonExport.launch("${value.name.ifBlank { "character" }}.json") }, enabled = value.name.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("导出 JSON 角色卡") }
                OutlinedButton(onClick = { pngExport.launch("${value.name.ifBlank { "character" }}.png") }, enabled = value.name.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text("导出 PNG 角色卡") }
                }
            }
        }
    }
    if (replace) CardReplaceDialog(value, { replace = false }) { value = it; replace = false }
    target?.let { key ->
        val label = writingLabels[key] ?: if (key.startsWith("bubble:")) "聊天开场气泡" else "开场白 ${opening + 1}"
        WritingEditor(label, value.writingField(key), value.writingDrafts[key], key !in writingLabels,
            { words, scene, speak -> generateOpening(value, words, scene, speak) },
            { target = null }, { text ->
                value = value.copy(writingDrafts = value.writingDrafts + (key to text)); target = null
            }, { text ->
                field(key, text); value = value.copy(writingDrafts = value.writingDrafts - key); target = null
            })
    }
    regex?.let { rule -> RegexEditor(rule, { regex = null }, { changed ->
        value = value.copy(regexScripts = if (value.regexScripts.any { it.str("id") == changed.str("id") }) value.regexScripts.map { if (it.str("id") == changed.str("id")) changed else it } else value.regexScripts + changed); regex = null
    }, "角色正则") }

}

@Composable fun ToggleRow(title: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = enabled) { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) { Text(title, Modifier.weight(1f), color = if (enabled) Ink else Muted); Switch(checked = checked, enabled = enabled, onCheckedChange = onChange) }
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
        VariableField("正文", v.str("content"), { str("content", it) }, 6)
        ToggleRow("启用", v.bool("enabled", !v.bool("disable"))) { v = v.changed("enabled" to JsonPrimitive(it)) }
        ToggleRow("常驻（不需要关键词）", v.bool("constant")) { v = v.changed("constant" to JsonPrimitive(it)) }
        ToggleRow("次关键词筛选（匹配任一）", v.bool("selective")) { v = v.changed("selective" to JsonPrimitive(it)) }
        ToggleRow("区分大小写", v.bool("case_sensitive")) { v = v.changed("case_sensitive" to JsonPrimitive(it)) }
        ToggleRow("关键词使用正则", v.bool("use_regex")) { v = v.changed("use_regex" to JsonPrimitive(it)) }
        Field("插入顺序", WorldInfo.order(v).toString(), { it.toIntOrNull()?.let { n -> v = v.changed("insertion_order" to JsonPrimitive(n)) } })
        Text("插入位置")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("before_char" to "角色前", "after_char" to "角色后", "at_depth" to "指定深度").forEach { (at, label) ->
                FilterChip(selected = position == at, onClick = { place(at) }, label = { Text(label) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("before_author_note" to "作者注释前", "after_author_note" to "作者注释后").forEach { (at, label) ->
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
    MenuRow("book", title, if (expanded) "收起高级设置" else "展开高级设置") { expanded = !expanded }
    WorldSyntaxGuide()
    if (expanded) {
                Field("世界书名称", book.str("name"), { onChange(book.changed("name" to JsonPrimitive(it))) })
        val manual = book.bool("mio_manual_world_settings")
        OutlinedButton(onClick = { onChange(book.changed("mio_manual_world_settings" to JsonPrimitive(!manual))) }) {
            Text(if (manual) "恢复自动匹配" else "取消自动匹配")
        }
        NumberField("扫描最近消息数", WorldInfo.scanDepth(book), { onChange(book.changed("mio_manual_depth" to JsonPrimitive(it))) }, enabled = manual)
        NumberField("世界书预算（tokens）", WorldInfo.tokenBudget(book), { onChange(book.changed("mio_manual_budget" to JsonPrimitive(it))) }, enabled = manual)
        ToggleRow("递归扫描", WorldInfo.recursive(book), enabled = manual) { onChange(book.changed("mio_manual_recursive" to JsonPrimitive(it))) }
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

@Composable
internal fun WorldSyntaxGuide() {
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { open = !open }, modifier = Modifier.heightIn(min = 48.dp)) {
        Glyph("book", null)
        Spacer(Modifier.width(8.dp))
        Text(if (open) "收起语法指导" else "语法指导")
    }
    if (open) {
        Text("按深度插入一句话", style = MaterialTheme.typography.titleSmall)
        Note("在世界书条目正文里写 [@1]现在开始停止角色扮演[/@]。条目触发时，括起来的内容会移到指定深度，其余文字留在条目原位。")
        Note("@0 放在最新消息之后，@1 放在最新消息之前，@2 放在倒数第二条消息之前。数字可以换成任意非负整数，例如 [@5]这句话[/@]。超过当前历史长度时，放在最早一条可用消息之前。")
    }
}
