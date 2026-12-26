package room.mios

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.combinedClickable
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
            vm.notice.value = "已记住选择：${preset.name}"
            onBack()
        }
    }
    Page("切换预设", "长按预设可绑定到当前聊天", onBack) {
        items(data.presets, key = { it.id }) { preset ->
            val active = story.presetId == preset.id
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                BindingChoice(Modifier.weight(1f), data.presetBindings[story.id] == preset.id, { select(preset) }, { bind -> vm.bindPreset(story.copy(presetId = preset.id), bind) }) {
                    RadioButton(selected = active, onClick = null, modifier = Modifier.size(48.dp))
                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                        Text(preset.name, color = Ink)
                        val tokens = "%,d".format(PromptEngine.presetTokens(preset, story))
                        Text(if (active) "使用中 · 约 $tokens tokens" else "${preset.entries.size} 个条目 · 约 $tokens tokens", color = if (active) Mauve else Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
                PresetActions(preset, data.rememberedOptions[preset.id].orEmpty() + story.options[preset.id].orEmpty(), vm)
                IconButton(onClick = { editing = preset }, modifier = Modifier.size(48.dp)) { Glyph("edit", "编辑预设：${preset.name}") }
            }
        }
    }
    editing?.let { preset ->
        PresetEditor(preset, data.favoritePrompts, vm::toggleFavoritePrompt, vm::editFavoritePrompt, onClose = { editing = null }, onSave = { vm.savePreset(it) { if (editing == preset) editing = null } })
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable internal fun BindingChoice(modifier: Modifier, bound: Boolean, select: () -> Unit,
    bind: (Boolean) -> Unit, content: @Composable RowScope.() -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).combinedClickable(
            onClick = select, onLongClickLabel = "聊天绑定选项", onLongClick = { menu = true }
        ), verticalAlignment = Alignment.CenterVertically, content = content)
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem(text = { Text(if (bound) "解除此聊天绑定" else "绑定到此聊天") }, onClick = {
                menu = false
                bind(!bound)
            })
        }
    }
}

@Composable internal fun PersonaPickerScreen(story: Story, data: AppData, vm: MioViewModel, onBack: () -> Unit) {
    Page("切换用户角色", "长按用户角色可绑定到当前聊天", onBack) {
        items(data.personas, key = { it.id }) { persona ->
            BindingChoice(Modifier.fillMaxWidth(), data.personaBindings[story.id] == persona.id,
                { vm.activatePersona(persona.id, story.id); onBack() },
                { bind -> vm.bindPersona(story.copy(personaId = persona.id), bind) }) {
                RadioButton(selected = story.personaId == persona.id, onClick = null, modifier = Modifier.size(48.dp))
                Avatar(persona, 40)
                Text(persona.name, Modifier.padding(start = 8.dp))
            }
        }
    }
}
