package room.mios

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.*

@Composable
fun LocalWorkshopEditor(character: Character, onClose: () -> Unit, onSave: (WorkshopDraft) -> Unit) {
    val original = remember { character }
    val fields = remember { listOf("regex" to "角色正则", "scripts" to "角色脚本", "book" to "主世界书") }
    val initial = remember { mapOf("regex" to JsonArray(original.regexScripts).toString(), "scripts" to JsonArray(original.tavernHelperScripts).toString(), "book" to original.book.toString()) }
    val edits = remember { mutableStateMapOf<String, String>() }
    var selected by remember { mutableStateOf("regex") }
    var preview by remember { mutableStateOf<WorkshopDraft?>(null) }
    var error by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onClose, title = { Text(if (preview == null) "本地工坊 · ${original.name}" else "确认写入角色卡") }, text = {
        Column {
            if (preview == null) {
                Row { fields.forEach { (key, label) -> TextButton(onClick = { selected = key }) { Text(label) } } }
                OutlinedTextField(value = edits[selected] ?: initial.getValue(selected), onValueChange = { edits[selected] = it; error = "" }, label = { Text(fields.first { it.first == selected }.second + " JSON") }, modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp))
            } else Text("将更新 ${original.name} 的${preview!!.summary}。使用这张卡的故事都会读取修改。")
            if (error.isNotEmpty()) Text(error)
        }
    }, confirmButton = { TextButton(onClick = {
        val ready = preview
        if (original != character) error = "角色已变更，请关闭后重新读取"
        else if (ready != null) onSave(ready)
        else runCatching {
            val patch = buildJsonObject { for ((key, value) in edits) if (value != initial[key]) put(key, codec.parseToJsonElement(value)) }
            WorkshopDraft.parse(buildJsonObject { put("characterId", original.id); put("patch", patch) }.toString(), original.id)
        }.onSuccess { preview = it }.onFailure { error = "请检查修改内容和 JSON 格式" }
    }, enabled = edits.any { it.value != initial[it.key] }) { Text(if (preview == null) "预览修改" else "写入角色卡") } }, dismissButton = { TextButton(onClick = onClose) { Text("取消") } })
}
