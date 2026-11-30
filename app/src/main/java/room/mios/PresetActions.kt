package room.mios

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun PresetActions(preset: Preset, choices: Map<String, Boolean>, vm: MioViewModel, isDefault: Boolean) {
    val resolver = LocalContext.current.contentResolver
    var menu by remember { mutableStateOf(false) }
    var formats by rememberSaveable { mutableStateOf(false) }
    var portable by rememberSaveable { mutableStateOf(true) }
    val writer = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.action {
            withContext(Dispatchers.IO) {
                val json = if (portable) TavernPresets.portable(preset, choices) else TavernPresets.json(preset)
                resolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(json) } ?: error("无法写入文件")
            }
            vm.notice.value = "已导出「${preset.name}」"
        }
    }
    IconButton(onClick = { formats = true }) { Glyph("download", "导出预设：${preset.name}", tint = Mauve) }
    Box {
        IconButton(onClick = { menu = true }) { Glyph("more", "更多操作：${preset.name}", tint = Muted) }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text(if (isDefault) "已是默认预设" else "设为默认预设") }, enabled = !isDefault, onClick = {
                menu = false
                vm.updateData { it.copy(defaultPresetId = preset.id) }
            })
        }
    }
    if (formats) AlertDialog(onDismissRequest = { formats = false }, title = { Text("导出预设") },
        text = { Text(preset.name) },
        confirmButton = { TextButton(onClick = { formats = false; portable = true; writer.launch("${preset.name}.mio.json") }) { Text("完整预设") } },
        dismissButton = { TextButton(onClick = { formats = false; portable = false; writer.launch("${preset.name}.json") }) { Text("SillyTavern JSON") } })
}
