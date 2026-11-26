package room.mios

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable fun PluginManagerScreen(settings: Settings, vm: MioViewModel, onBack: () -> Unit) {
    Page("插件管理", "按你的习惯，选择卡片能力", onBack) {
        items(PluginManifests.builtIns, key = { it.id }) { plugin ->
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(plugin.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        Switch(PluginManifests.enabled(settings, plugin.id), { vm.savePluginState(plugin.id, it) },
                            Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).semantics { contentDescription = plugin.name })
                    }
                    Text("${plugin.version} · ${plugin.capabilities.joinToString(" · ")}", style = MaterialTheme.typography.labelMedium, color = Muted)
                    Text(plugin.description, style = MaterialTheme.typography.bodyLarge)
                    if (plugin.id == "remote-assets") Text("远程脚本可读取页面内容并发起网络请求，请仅加载可信角色卡。关闭后恢复离线资源策略。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
            }
        }
        item { Note("这些插件是 App 内置兼容实现，不安装 SillyTavern 扩展。开关自动保存，返回消息页后生效。") }
    }
}
