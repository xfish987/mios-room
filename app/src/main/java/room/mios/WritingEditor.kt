package room.mios

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable internal fun WritingField(label: String, value: String, change: (String) -> Unit, open: () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        VariableInput(value, change) { input, update ->
            OutlinedTextField(input, update, label = { Text(label) }, modifier = Modifier.fillMaxWidth(),
                minLines = 3, maxLines = 12, trailingIcon = { Spacer(Modifier.width(48.dp)) })
        }
        IconButton(onClick = open, modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp)) {
            Glyph("sparkles", "高级编辑：$label")
        }
    }
}

private val sections = linkedMapOf(
    "basic info" to listOf("姓名", "年龄", "身份", "外貌"),
    "personality" to listOf("性格", "动机", "弱点", "喜好", "说话方式"),
    "background" to listOf("世界信息", "过去经历", "人物关系", "当前处境", "故事目标")
)
private fun template(format: String) = sections.entries.joinToString("\n\n") { (section, fields) ->
    when (format) {
        "YAML" -> section.replace(' ', '_') + ":\n" + fields.joinToString("\n") { "  $it: \"\"" }
        "Markdown" -> "## $section\n" + fields.joinToString("\n") { "- $it：" }
        else -> "<$section>\n" + fields.joinToString("\n") { "$it：" } + "\n</$section>"
    }
}

@Composable internal fun WritingEditor(label: String, source: String, draft: String?, opening: Boolean,
    generate: suspend (Int, String, Boolean) -> String, close: () -> Unit, saveDraft: (String) -> Unit, finish: (String) -> Unit) {
    val initial = draft ?: source
    var input by remember { mutableStateOf(TextFieldValue(initial, TextRange(initial.length))) }
    val focus = remember { FocusRequester() }
    var templates by remember { mutableStateOf(false) }
    var confirmLoad by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf(false) }
    var find by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var generator by remember { mutableStateOf(false) }
    var words by remember { mutableStateOf("300") }
    var scene by remember { mutableStateOf("") }
    var speak by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    fun insert(text: String, offset: Int = text.length) {
        val start = input.selection.min
        input = TextFieldValue(input.text.replaceRange(start, input.selection.max, text), TextRange(start + offset))
        focus.requestFocus()
    }
    EditorShell(label, input.text != initial, close, { finish(input.text) }, !busy, saveLabel = "定稿",
        headerAction = { TextButton(enabled = !busy, onClick = { saveDraft(input.text) }) { Text("保存草稿") } }) {
        Note("草稿随角色卡保存。定稿会将正文填回角色档案。")
        Row {
            TextButton(enabled = !busy, onClick = { insert("<>", 1) }) { Text("标签 <>") }
            TextButton(enabled = !busy, onClick = { insert("## 世界信息\n") }) { Text("## 世界信息") }
            Box {
                TextButton(enabled = !busy, onClick = { templates = true }) { Text("套用模板") }
                DropdownMenu(templates, { templates = false }) {
                    listOf("YAML", "标签式", "Markdown").forEach { format ->
                        DropdownMenuItem(text = { Text(format) }, onClick = { templates = false; insert(template(format)) })
                    }
                }
            }
        }
        VariableInput(input, { input = it }, inlineChoices = true) { current, update ->
            OutlinedTextField(current, update, enabled = !busy, modifier = Modifier.fillMaxWidth().focusRequester(focus),
                minLines = 8, maxLines = 16, label = { Text("正文") }, placeholder = { Text("输入 / 选择角色或用户变量") })
        }
        Row {
            TextButton(enabled = !busy && input.text != source, onClick = {
                if (input.text.isEmpty()) input = TextFieldValue(source, TextRange(source.length)) else confirmLoad = true
            }) { Text("从角色档案载入") }
            TextButton(onClick = { search = !search }) { Text(if (search) "收起查找工具" else "查找或替换词句") }
        }
        if (search) {
            Field("查找", find, { find = it })
            Field("替换为", replacement, { replacement = it })
            val match = find.isNotEmpty() && input.text.contains(find)
            Row {
                TextButton(enabled = !busy && match, onClick = {
                    val start = input.text.indexOf(find, input.selection.max).takeIf { it >= 0 } ?: input.text.indexOf(find)
                    input = input.copy(selection = TextRange(start, start + find.length))
                    focus.requestFocus()
                }) { Text("下一处") }
                TextButton(enabled = !busy && match, onClick = { input = TextFieldValue(input.text.replace(find, replacement)) }) { Text("全部替换") }
            }
        }
        if (opening) OutlinedButton(enabled = !busy, onClick = { generator = true }) { Text(if (busy) "正在生成…" else "生成开场白") }
        if (notice.isNotEmpty()) Note(notice)
    }
    if (confirmLoad) AlertDialog(onDismissRequest = { confirmLoad = false },
        title = { Text("从角色档案载入「$label」？") },
        text = { Text(if (source.isEmpty()) "档案中的这个字段为空。载入后，编辑器正文将被清空。" else "编辑器正文将被角色档案里「$label」的全文覆盖。") },
        dismissButton = { TextButton(onClick = { confirmLoad = false }) { Text("取消") } },
        confirmButton = { TextButton(onClick = {
            input = TextFieldValue(source, TextRange(source.length))
            confirmLoad = false
        }) { Text("确认载入") } })
    if (generator) AlertDialog(onDismissRequest = { generator = false }, title = { Text("生成开场白") }, text = {
        Column {
            Field("目标字数", words, { words = it })
            Field("场景指示", scene, { scene = it }, 3)
            ToggleRow("允许替用户发言", speak) { speak = it }
            Note(if (speak) "开场白中会出现用户的台词。" else "在用户即将行动前停笔。")
        }
    }, dismissButton = { TextButton(onClick = { generator = false }) { Text("取消") } },
        confirmButton = { TextButton(enabled = (words.toIntOrNull() ?: 0) > 0, onClick = {
            generator = false
            busy = true
            scope.launch {
                try {
                    input = TextFieldValue(generate(words.toInt(), scene, speak))
                    notice = "已生成，可修改后定稿。"
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { notice = "生成失败，请检查模型配置和网络后重试。" }
                finally { busy = false }
            }
        }) { Text("生成") } })
}

@Composable internal fun CardReplaceDialog(card: Character, close: () -> Unit, apply: (Character) -> Unit) {
    var find by remember { mutableStateOf("") }
    var replacement by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var result by remember { mutableStateOf(card) }
    var scopes by remember { mutableStateOf(setOf(ReplaceScope.ALL)) }
    AlertDialog(onDismissRequest = close, title = { Text(if (confirm) "确认替换？" else "全卡查找替换") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (confirm) Text("将所有「$find」替换为「$replacement」，范围为${scopes.joinToString("、") { it.label }}。")
            else {
                Field("查找名词", find, { find = it; notice = "" })
                Field("替换为", replacement, { replacement = it; notice = "" })
                Text("替换范围")
                ReplaceScope.entries.chunked(2).forEach { pair ->
                    Row {
                        pair.forEach { scope ->
                            val checked = scope in scopes
                            Row(Modifier.weight(1f).heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox) {
                                scopes = scopes.toggleScope(scope)
                                notice = ""
                            }, verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked, onCheckedChange = null)
                                Spacer(Modifier.width(8.dp))
                                Text(scope.label)
                            }
                        }
                    }
                }
                if (notice.isNotEmpty()) Note(notice)
            }
        }
    }, dismissButton = { TextButton(onClick = { if (confirm) confirm = false else close() }) { Text("取消") } },
        confirmButton = { TextButton(enabled = scopes.isNotEmpty() && find.isNotEmpty() && find != replacement, onClick = {
            if (confirm) apply(result) else {
                result = card.replaceCardText(find, replacement, scopes)
                if (result == card) notice = "没有找到匹配文字" else confirm = true
            }
        }) { Text(if (confirm) "确认替换" else "检查匹配") } })
}

