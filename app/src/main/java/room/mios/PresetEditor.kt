package room.mios

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun PresetEditor(original: Preset, favorites: List<PromptEntry>, toggleFavorite: (PromptEntry) -> Unit, editFavorite: (PromptEntry?, PromptEntry?) -> Unit, onClose: () -> Unit, onSave: (Preset) -> Unit) {
    var value by remember { mutableStateOf(original) }
    var selected by remember { mutableStateOf<PromptEntry?>(null) }
    var regex by remember { mutableStateOf<JsonObject?>(null) }
    var tab by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var library by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf<PromptEntry?>(null) }
    var actions by remember { mutableStateOf<PromptEntry?>(null) }
    var deleting by remember { mutableStateOf<PromptEntry?>(null) }
    val editorScroll = androidx.compose.foundation.rememberScrollState()
    if (library) {
        androidx.activity.compose.BackHandler { library = false }
        var editing by remember { mutableStateOf<PromptEntry?>(null) }
        var creating by remember { mutableStateOf<PromptEntry?>(null) }
        var renaming by remember { mutableStateOf<PromptEntry?>(null) }
        var removing by remember { mutableStateOf<PromptEntry?>(null) }
        var menu by remember { mutableStateOf<PromptEntry?>(null) }
        RoomBackdrop {
            Page("提示词收藏夹", onBack = { library = false }, actions = { TextButton(onClick = { creating = PromptEntry() }) { Text("新建") } }) {
                if (favorites.isEmpty()) item { Note("点提示词条目旁的空心星即可收藏。") }
                items(favorites.size) { index ->
                    val entry = favorites[index]
                    val exists = value.entries.any { it.id == entry.id }
                    Surface(shape = MaterialTheme.shapes.medium) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable {
                                    editing = entry
                                }, verticalAlignment = Alignment.CenterVertically) {
                                    Text("${index + 1}. ${entry.name}", Modifier.padding(start = 8.dp))
                                }
                                TextButton(enabled = !entry.marker || !exists, onClick = {
                                    value = value.copy(entries = value.entries + entry.copy(id = if (exists) newId() else entry.id))
                                    query = ""
                                    library = false
                                }) { Text(if (entry.marker && exists) "已存在" else "添加") }
                                Box {
                                    IconButton(onClick = { menu = entry }) { Glyph("more", "管理收藏：${entry.name}") }
                                    DropdownMenu(expanded = menu == entry, onDismissRequest = { menu = null }) {
                                        DropdownMenuItem(text = { Text("重命名") }, onClick = { menu = null; renaming = entry })
                                        DropdownMenuItem(text = { Text("删除收藏") }, onClick = { menu = null; removing = entry })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        editing?.let { entry -> PromptEntryEditor(entry, { editing = null }) {
            editFavorite(entry, it)
            editing = null
        } }
        creating?.let { draft -> PromptEntryEditor(draft, { creating = null }) {
            editFavorite(null, it)
            creating = null
        } }
        renaming?.let { entry ->
            var name by remember(entry) { mutableStateOf(entry.name) }
            AlertDialog(onDismissRequest = { renaming = null }, title = { Text("重命名收藏") },
                text = { Field("收藏名称", name, { name = it }) },
                confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = {
                    editFavorite(entry, entry.copy(name = name.trim()))
                    renaming = null
                }) { Text("保存") } }, dismissButton = { TextButton(onClick = { renaming = null }) { Text("取消") } })
        }
        removing?.let { entry ->
            AlertDialog(onDismissRequest = { removing = null }, title = { Text("删除收藏「${entry.name}」？") },
                confirmButton = { TextButton(onClick = { editFavorite(entry, null); removing = null }) { Text("删除") } },
                dismissButton = { TextButton(onClick = { removing = null }) { Text("取消") } })
        }
        return
    }
    EditorShell("提示词预设", value != original, onClose, { onSave(value) }, value.name.isNotBlank() && value.entries.isNotEmpty(), scroll = editorScroll, headerAction = { StarButton("提示词收藏夹", true) { library = true } }, tabs = {
        Row(Modifier.padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("提示词", "正则", "格式").forEachIndexed { i, name -> FilterChip(selected = tab == i, onClick = { tab = i }, label = { Text(name) }) } }
    }) {
        Field("预设名称", value.name, { value = value.copy(name = it) })
        val mergeKey = "mio_merge_adjacent_roles"
        val merge = (value.source[mergeKey] as? JsonPrimitive)?.booleanOrNull
        ToggleRow("合并相邻同角色提示词", merge ?: value.entries.any { it.enabled && "{{压缩相邻消息" in it.content }) {
            value = value.copy(source = value.source.changed(mergeKey to JsonPrimitive(it)))
        }
        when (tab) {
            0 -> {
                Note("SillyTavern prompts / prompt_order：从上到下编排，固定动态标记可关闭。房间内的选项覆盖值独立保存。")
                Field("搜索提示词", query, { query = it })
                value.entries.forEachIndexed { index, entry -> if (entry.name.contains(query, true)) {
                    Surface(shape = MaterialTheme.shapes.medium) {
                        Column(Modifier.fillMaxWidth().padding(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Row(Modifier.weight(1f).heightIn(min = 48.dp).clickable {
                                    selected = entry
                                }, verticalAlignment = Alignment.CenterVertically) {
                                    Text("${index + 1}. ${entry.name}", Modifier.padding(start = 6.dp),
                                        color = if (PromptEngine.isOption(entry) || entry.enabled) Ink else Muted)
                                }
                                StarButton("收藏 ${entry.name}", entry in favorites) { toggleFavorite(entry) }
                                IconButton(onClick = { actions = entry }) { Glyph("more", "更多操作：${entry.name}") }
                            }
                        }
                    }
                } }
                OutlinedButton(onClick = { selected = PromptEntry() }, modifier = Modifier.fillMaxWidth()) { Text("新增提示词") }
            }
            1 -> {
                Note("${value.regexScripts.size} 条正则随此预设保存。展示正则不改原始聊天；发送正则只处理出站文本。正文 HTML 本地渲染，脚本可运行；无宿主 API、联网或文件访问。")
                RegexRuleList(value.regexScripts, { value = value.copy(regexScripts = it) }, { regex = it })
                OutlinedButton(onClick = { regex = buildJsonObject { put("id", newId()); put("scriptName", "新正则"); put("findRegex", "/pattern/g"); put("replaceString", ""); put("placement", JsonArray(listOf(JsonPrimitive(2)))); put("markdownOnly", true); put("runOnEdit", true) } }, modifier = Modifier.fillMaxWidth()) { Text("新增正则") }
            }
            else -> {
                listOf("wi_format" to "世界书格式 · {0}", "scenario_format" to "场景格式 · {{scenario}}", "personality_format" to "性格格式 · {{personality}}", "new_chat_prompt" to "新聊天提示词", "new_example_chat_prompt" to "示例对话前缀", "continue_nudge_prompt" to "继续提示词", "assistant_prefill" to "Assistant 预填").forEach { (key, label) -> Field(label, value.source.str(key), { value = value.copy(source = value.source.changed(key to JsonPrimitive(it))) }, 2) }
                ToggleRow("合并相邻 system 消息", value.source.bool("squash_system_messages")) { value = value.copy(source = value.source.changed("squash_system_messages" to JsonPrimitive(it))) }
                Note("保留导入的扩展与未知字段。Tavern Helper、STscript、远程素材及 JavaScript 不执行；外部扩展宏若未兼容会在发送前提示。")
            }
        }
    }
    actions?.let { entry ->
        val index = value.entries.indexOfFirst { it.id == entry.id }
        fun shift(delta: Int) {
            val rows = value.entries.toMutableList()
            java.util.Collections.swap(rows, index, index + delta)
            value = value.copy(entries = rows)
            actions = null
        }
        ModalBottomSheet(onDismissRequest = { actions = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp)) {
                Text(entry.name, style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { actions = null; moving = entry }, modifier = Modifier.fillMaxWidth()) { Text("按序号移动") }
                TextButton(enabled = index > 0, onClick = { shift(-1) }, modifier = Modifier.fillMaxWidth()) { Text("上移一位") }
                TextButton(enabled = index < value.entries.lastIndex, onClick = { shift(1) }, modifier = Modifier.fillMaxWidth()) { Text("下移一位") }
                if (!entry.marker) {
                    HorizontalDivider()
                    TextButton(onClick = { actions = null; deleting = entry }, modifier = Modifier.fillMaxWidth()) {
                        Text("删除条目", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
    deleting?.let { entry ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除「${entry.name}」？") },
            confirmButton = { TextButton(onClick = {
                value = value.copy(entries = value.entries.filterNot { it.id == entry.id })
                deleting = null
            }) { Text("删除") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } })
    }
    moving?.let { entry ->
        var number by remember(entry.id) { mutableStateOf("") }
        val target = number.toIntOrNull()
        AlertDialog(onDismissRequest = { moving = null }, title = { Text("移动「${entry.name}」") },
            text = { OutlinedTextField(number, { number = it.filter(Char::isDigit).take(9) },
                label = { Text("放到哪个序号后面") }, supportingText = { Text("1–${value.entries.size}，填 0 移到最前面") },
                singleLine = true, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number)) },
            confirmButton = { TextButton(enabled = target != null && target in 0..value.entries.size, onClick = {
                val anchor = value.entries.getOrNull(target!! - 1)
                if (anchor != entry) {
                    val rows = value.entries.toMutableList()
                    rows.remove(entry)
                    rows.add(rows.indexOf(anchor) + 1, entry)
                    value = value.copy(entries = rows)
                }
                moving = null
            }) { Text("确认移动") } }, dismissButton = { TextButton(onClick = { moving = null }) { Text("取消") } })
    }
    selected?.let { entry -> PromptEntryEditor(entry, { selected = null }, { changed -> value = value.copy(entries = if (value.entries.any { it.id == changed.id }) value.entries.map { if (it.id == changed.id) changed else it } else value.entries + changed); selected = null }) }
    regex?.let { rule -> RegexEditor(rule, { regex = null }, { changed -> value = value.copy(regexScripts = if (value.regexScripts.any { it.str("id") == changed.str("id") }) value.regexScripts.map { if (it.str("id") == changed.str("id")) changed else it } else value.regexScripts + changed); regex = null }) }
}

@Composable private fun StarButton(label: String, filled: Boolean, click: () -> Unit) {
    IconButton(onClick = click, modifier = Modifier.semantics { contentDescription = label }) {
        Text(if (filled) "★" else "☆", color = Mauve, style = MaterialTheme.typography.headlineSmall)
    }
}

@Composable fun RegexEditor(original: JsonObject, onClose: () -> Unit, onSave: (JsonObject) -> Unit, title: String = "预设正则") {
    var v by remember { mutableStateOf(original) }
    var test by remember { mutableStateOf("") }
    val sources = listOf(1 to "用户输入", 2 to "AI 回复", 3 to "斜杠命令", 5 to "世界书", 6 to "推理内容")
    var testing by remember { mutableStateOf(true) }
    fun str(key: String, text: String) { v = v.changed(key to JsonPrimitive(text)) }
    EditorShell(title, v != original, onClose, { onSave(v) }, v.str("scriptName").isNotBlank() && TavernRegex.error(v) == null) {
        OutlinedButton(onClick = { testing = !testing }) { Text(if (testing) "收起测试模式" else "打开测试模式") }
        Field("名称 · scriptName", v.str("scriptName"), { str("scriptName", it) })
        Field("查找 · findRegex", v.str("findRegex"), { str("findRegex", it) }, 3)
        TavernRegex.error(v)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Field("替换 · replaceString", v.str("replaceString"), { str("replaceString", it) }, 5)
        Field("裁剪 · trimStrings（每行一项）", if (v["trimStrings"] is JsonArray) v.strings("trimStrings").joinToString("\n") else v.str("trimStrings"), { v = v.changed("trimStrings" to JsonArray(it.lines().filter(String::isNotEmpty).map(::JsonPrimitive))) }, 2)
        val placements = when (val p = v["placement"]) { is JsonArray -> p.mapNotNull { it.jsonPrimitive.intOrNull }; is JsonPrimitive -> listOfNotNull(p.intOrNull); else -> emptyList() }
        sources.forEach { (id, title) -> RegexCheck(title, id in placements) { on -> v = v.changed("placement" to JsonArray((if (on) placements + id else placements - id).map(::JsonPrimitive))) } }
        listOf("disabled" to "禁用", "runOnEdit" to "编辑后运行", "markdownOnly" to "仅影响展示", "promptOnly" to "仅影响发送").forEach { (key, title) -> RegexCheck(title, v.bool(key)) { v = v.changed(key to JsonPrimitive(it)) } }
        Note("展示与发送均不勾选时，两个阶段都运行；同时勾选时，各自在对应阶段运行。")
        listOf("minDepth" to "最小深度（空为不限）", "maxDepth" to "最大深度（空为不限）").forEach { (key, title) -> Field(title, v.str(key), { v = v.changed(key to (it.toIntOrNull()?.let(::JsonPrimitive) ?: JsonNull)) }) }
        Text("查找表达式中的宏")
        Row { listOf("不替换", "原样替换", "转义后替换").forEachIndexed { index, label ->
            FilterChip(selected = v.num("substituteRegex") == index, onClick = { v = v.changed("substituteRegex" to JsonPrimitive(index)) }, label = { Text(label) })
        } }
        if (testing) {
        Field("测试输入", test, { test = it }, 3)
        val locations = sources.filter { it.first in placements }
        var location by remember(placements) { mutableIntStateOf(locations.firstOrNull()?.first ?: 2) }
        if (locations.size > 1) Row(Modifier.horizontalScroll(rememberScrollState())) {
            locations.forEach { (id, label) -> FilterChip(selected = id == location, onClick = { location = id }, label = { Text(label) }) }
        }
        val depth = v.num("minDepth").coerceAtLeast(0)
        fun preview(display: Boolean) = runCatching {
            TavernRegex.apply(test, listOf(v), location, display, depth, macros = TavernMacros(mapOf("char" to "角色", "user" to "用户")))
        }.getOrElse { "预览失败，请检查表达式或宏。" }
        if (location != 5) Note("展示预览\n" + preview(true))
        Note("发送预览\n" + preview(false))
        }
    }
}


@Composable private fun RegexCheck(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { change(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onCheckedChange = change)
        Text(label)
    }
}


@Composable internal fun RegexRuleList(rules: List<JsonObject>, save: (List<JsonObject>) -> Unit, edit: (JsonObject) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selection by remember { mutableStateOf(emptySet<String>()) }
    var feedback by remember { mutableStateOf("") }
    var exportBody by remember { mutableStateOf("") }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            feedback = runCatching { withContext(Dispatchers.IO) {
                requireNotNull(context.contentResolver.openOutputStream(uri)).bufferedWriter().use { it.write(exportBody) }
            }; "规则已导出" }.getOrElse { "导出失败" }
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching { withContext(Dispatchers.IO) {
                val parsed = requireNotNull(context.contentResolver.openInputStream(uri)).bufferedReader().use { codec.parseToJsonElement(it.readText()) }
                (if (parsed is JsonArray) parsed.toList() else listOf(parsed)).map { element ->
                    val rule = element.jsonObject
                    require(rule.str("findRegex").isNotBlank() && rule["placement"] != null)
                    rule.changed("id" to JsonPrimitive(newId()))
                }
            } }.onSuccess { save(rules + it); feedback = "已导入 ${it.size} 条规则" }.onFailure { feedback = "无法导入，请选择 ST 正则 JSON 文件" }
        }
    }
    Row {
        TextButton(onClick = { importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text("导入规则") }
        TextButton(enabled = rules.isNotEmpty(), onClick = {
            val selected = rules.filter { selection.isEmpty() || it.str("id") in selection }
            exportBody = (selected.singleOrNull() ?: JsonArray(selected)).toString()
            export.launch("regex.json")
        }) { Text("导出规则") }
    }
    if (feedback.isNotBlank()) Note(feedback)
    if (selection.isNotEmpty()) Row {
        listOf(false to "批量启用", true to "批量禁用").forEach { (disabled, label) ->
            TextButton(onClick = { save(rules.map { if (it.str("id") in selection) it.changed("disabled" to JsonPrimitive(disabled)) else it }); selection = emptySet() }) { Text(label) }
        }
    }
    rules.forEachIndexed { index, rule ->
        val id = rule.str("id")
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(id in selection, { selection = if (it) selection + id else selection - id })
                Text(rule.str("scriptName", "正则"), Modifier.weight(1f))
                Switch(!rule.bool("disabled"), { on -> save(rules.mapIndexed { i, r -> if (i == index) r.changed("disabled" to JsonPrimitive(!on)) else r }) })
            }
            TavernRegex.error(rule)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row {
                listOf(-1 to "上移", 1 to "下移").forEach { (delta, label) ->
                    TextButton(enabled = index + delta in rules.indices, onClick = { save(rules.toMutableList().apply { add(index + delta, removeAt(index)) }) }) { Text(label) }
                }
                IconButton(onClick = { edit(rule) }) { Glyph("edit", "编辑正则 " + rule.str("scriptName")) }
                IconButton(onClick = { save(rules.filterIndexed { i, _ -> i != index }); selection = selection - id }) { Glyph("delete", "删除正则 " + rule.str("scriptName")) }
            }
        }
    }
}
