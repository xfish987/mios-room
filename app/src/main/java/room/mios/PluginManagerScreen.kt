package room.mios

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable fun PluginManagerScreen(settings: Settings, vm: MioViewModel, story: Story? = null, onMemory: () -> Unit = {}, onBack: () -> Unit) {
    var paint by remember { mutableStateOf(false) }
    if (paint && PluginManifests.enabled(settings, "witch-paintbox")) {
        PaintboxScreen(story, vm) { paint = false }
        return
    }
    var models by remember { mutableStateOf(false) }
    if (models) LongMemoryModelEditor(settings, vm) { models = false }
    Page("插件管理", if (story == null) "开关对所有会话生效" else "记忆开关仅影响当前会话，其他插件开关全局生效", onBack) {
        items(PluginManifests.builtIns.filter { story == null || it.id != "remote-assets" }, key = { it.id }) { plugin ->
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(plugin.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        val memory = plugin.id == "shujuku"
                        val enabled = PluginManifests.enabled(settings, plugin.id, story)
                        Switch(enabled, { active ->
                            if (memory && story != null) {
                                if (active) vm.enableMemory(story.id) else vm.setStoryMemory(story.id, false)
                            } else vm.savePluginState(plugin.id, active)
                        },
                            Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics { contentDescription = plugin.name })
                    }
                    Text("${plugin.version} · ${plugin.capabilities.joinToString(" · ")}", style = MaterialTheme.typography.labelMedium, color = Muted)
                    Text(plugin.description, style = MaterialTheme.typography.bodyLarge)
                    if (plugin.id == "witch-paintbox" && PluginManifests.enabled(settings, plugin.id)) {
                        OutlinedButton(onClick = { paint = true }) { Text("打开画匣") }
                    }
                    if (plugin.id == "shujuku" && story != null) OutlinedButton(onClick = onMemory) { Text("查看记忆表与存档") }
                    if (plugin.id == "shujuku" && story == null) OutlinedButton(onClick = { models = true }) { Text("配置总结与向量模型") }
                    if (plugin.id == "remote-assets") Text("远程脚本可读取页面内容并发起网络请求，请仅加载可信角色卡。关闭后恢复离线资源策略。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        item { Note("这些插件是 App 内置兼容实现，不安装 SillyTavern 扩展。开关自动保存，返回消息页后生效。") }
    }
}
