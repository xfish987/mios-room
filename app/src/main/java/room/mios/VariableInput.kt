package room.mios

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties

private val variables = listOf("char", "user", "lastUserMessage", "description", "personality", "scenario", "persona",
    "first_mes", "mes_example", "system_prompt", "post_history_instructions", "output_format", "alternate_greetings",
    "creator_notes", "creator", "character_version", "tags", "chat_background", "opening_bubbles")
private val partialVariable = Regex("""(?<![a-zA-Z0-9_/])(?:/|\{{1,2}[a-zA-Z_]*|[a-zA-Z_]+)$""")

@Composable
internal fun VariableInput(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier,
    field: @Composable (TextFieldValue, (TextFieldValue) -> Unit) -> Unit) {
    var editing by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val current = if (editing.text == value) editing else TextFieldValue(value, TextRange(editing.selection.end.coerceAtMost(value.length)))
    VariableInput(current, { next ->
        editing = next
        if (next.text != current.text) onChange(next.text)
    }, modifier, field = field)
}

@Composable
internal fun VariableInput(current: TextFieldValue, onChange: (TextFieldValue) -> Unit, modifier: Modifier = Modifier, inlineChoices: Boolean = false,
    field: @Composable (TextFieldValue, (TextFieldValue) -> Unit) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    var dismissed by remember { mutableStateOf(false) }
    val cursor = current.selection.end
    val match = if (focused && !dismissed && current.selection.collapsed)
        partialVariable.find(current.text.take(cursor)) else null
    val choices = match?.let { m -> variables.filter { it.startsWith(m.value.trimStart('{', '/'), true) } }.orEmpty()
    Column(modifier.onFocusChanged { focused = it.hasFocus }) {
        fun select(name: String) {
            val start = match?.range?.first ?: return
            val token = "{{$name}}"
            val end = if (current.text.startsWith("}}", cursor)) cursor + 2 else cursor
            val result = current.text.replaceRange(start, end, token)
            dismissed = true
            onChange(TextFieldValue(result, TextRange(start + token.length)))
        }
        if (inlineChoices && choices.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                choices.forEach { name -> AssistChip(onClick = { select(name) }, label = { Text("{{$name}}") }) }
            }
        }
        field(current) { next ->
            dismissed = false
            onChange(next)
        }
        if (!inlineChoices) {
            Box {
                DropdownMenu(expanded = choices.isNotEmpty(), onDismissRequest = { dismissed = true },
                    modifier = Modifier.heightIn(max = 240.dp), properties = PopupProperties(focusable = false)) {
                    choices.forEach { name -> DropdownMenuItem(text = { Text("{{$name}}") }, onClick = { select(name) }) }
                }
            }
        }
    }
}

@Composable internal fun VariableField(label: String, value: String, onChange: (String) -> Unit, lines: Int) {
    VariableInput(value, onChange) { input, update ->
        OutlinedTextField(input, update, label = { Text(label) }, modifier = Modifier.fillMaxWidth(),
            minLines = lines, maxLines = 12, shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
    }
}

