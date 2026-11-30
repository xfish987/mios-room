package room.mios

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun PresetPickerScreen(story: Story, data: AppData, vm: MioViewModel, onBack: () -> Unit) {
    var editing by remember { mutableStateOf<Preset?>(null) }
    BackHandler(enabled = editing == null, onBack = onBack)
    fun select(preset: Preset) {
        vm.selectPreset(story.id, preset.id) {
            vm.notice.value = "已切换预设：${preset.name}"
            onBack()
        }
    }
    Page("切换预设", "切换角色后继续使用上次选择的预设", onBack) {
        item { Note("聊天与阅读均可使用任意预设。小猫之神会按当前会话模式调整聊天格式；编辑预设会影响所有使用它的会话。") }
        items(data.presets, key = { it.id }) { preset ->
            val active = story.presetId == preset.id
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).heightIn(min = 64.dp).clickable { select(preset) }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = active, onClick = { select(preset) }, modifier = Modifier.size(48.dp))
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(preset.name, color = Ink)
                        val tokens = "%,d".format(PromptEngine.presetTokens(preset, story))
                        Text(if (active) "使用中 · 约 $tokens tokens" else "${preset.entries.size} 个条目 · 约 $tokens tokens", color = if (active) Mauve else Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
                PresetActions(preset, data.rememberedOptions[preset.id].orEmpty() + story.options[preset.id].orEmpty(), vm, data.defaultPresetId == preset.id)
                IconButton(onClick = { editing = preset }, modifier = Modifier.size(48.dp)) { Glyph("edit", "编辑预设：${preset.name}") }
            }
        }
    }
    editing?.let { preset ->
        PresetEditor(preset, onClose = { editing = null }, onSave = { vm.savePreset(it); editing = null })
    }
}
