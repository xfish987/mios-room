package room.mios

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

@Composable
private fun CopyShareActions(text: String) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    TextButton(enabled = text.isNotBlank(), onClick = { clipboard.setText(AnnotatedString(text)) }) { Text("复制") }
    TextButton(enabled = text.isNotBlank(), onClick = {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(send, "分享文字"))
    }) { Text("分享") }
}

@Composable
internal fun FavoriteActions(text: String, remove: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Row {
        CopyShareActions(text)
        TextButton(onClick = { confirm = true }) { Text("取消收藏") }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, title = { Text("移除这条收藏？") },
        confirmButton = { TextButton(onClick = { confirm = false; remove() }) { Text("移除") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("保留") } })
}

@Composable
internal fun MessageExcerptDialog(text: String, onClose: () -> Unit, onFavorite: (String) -> Unit,
    onEdit: () -> Unit, onDelete: () -> Unit, onRegenerate: (() -> Unit)?) {
    var value by remember(text) { mutableStateOf(TextFieldValue(text)) }
    val range = value.selection
    val excerpt = if (range.collapsed) text else text.substring(range.min, range.max)
    AlertDialog(onDismissRequest = onClose, title = { Text("消息摘录") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            OutlinedTextField(value, { value = it }, readOnly = true, maxLines = 7,
                label = { Text("长按文字，拖动选区") }, modifier = Modifier.fillMaxWidth())
            Row {
                TextButton(enabled = excerpt.isNotBlank(), onClick = { onFavorite(excerpt) }) { Text(if (range.collapsed) "收藏整段" else "收藏选区") }
                CopyShareActions(excerpt)
            }
            HorizontalDivider()
            Row {
                TextButton(onClick = onEdit) { Text("编辑") }
                onRegenerate?.let { TextButton(onClick = it) { Text("重新生成") } }
                TextButton(onClick = onDelete) { Text("删除") }
            }
        }
    }, confirmButton = { TextButton(onClick = onClose) { Text("关闭") } })
}
