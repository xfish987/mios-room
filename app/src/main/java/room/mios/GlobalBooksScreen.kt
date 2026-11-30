package room.mios

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.*

@Composable fun GlobalBooksScreen(books: List<GlobalWorldBook>, vm: MioViewModel, onBack: () -> Unit) {
    var editing by remember { mutableStateOf<GlobalWorldBook?>(null) }
    var deleting by remember { mutableStateOf<GlobalWorldBook?>(null) }
    Page("全局世界书", "已启用 ${books.count { it.active }} / ${books.size} 本", onBack) {
        item {
            Button(onClick = { editing = GlobalWorldBook(book = buildJsonObject { put("name", "新世界书") }) }) {
                Text("新增世界书")
            }
        }
        items(books, key = { it.id }) { entry ->
            val name = entry.book.str("name").ifBlank { "未命名世界书" }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    MenuRow("book", name, "${WorldInfo.entries(entry.book).size} 个条目") { editing = entry }
                }
                Switch(checked = entry.active, onCheckedChange = { active ->
                    vm.updateData { data -> data.copy(globalWorldBooks = data.globalWorldBooks.map {
                        if (it.id == entry.id) it.copy(active = active) else it
                    }) }
                })
                IconButton(onClick = { deleting = entry }) { Glyph("delete", "删除$name") }
            }
        }
    }
    editing?.let { original ->
        var book by remember(original.id) { mutableStateOf(original.book) }
        val scroll = androidx.compose.foundation.rememberScrollState()
        EditorShell("编辑全局世界书", book != original.book, { editing = null }, {
            vm.updateData { data ->
                val current = data.globalWorldBooks
                data.copy(globalWorldBooks = if (current.any { it.id == original.id })
                    current.map { if (it.id == original.id) it.copy(book = book) else it }
                else current + original.copy(book = book))
            }
            editing = null
        }, scroll = scroll) { WorldBookFields(book, { book = it }, scroll) }
    }
    deleting?.let { entry ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除世界书？") },
            text = { Text(entry.book.str("name", "未命名世界书")) },
            confirmButton = { TextButton(onClick = {
                vm.updateData { data -> data.copy(globalWorldBooks = data.globalWorldBooks.filterNot { it.id == entry.id }) }
                deleting = null
            }) { Text("删除") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } })
    }
}
