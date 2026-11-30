package room.mios

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.serialization.Serializable

@Serializable
data class HomeAppearance(
    val mode: String = "default",
    val start: String = "#F6EFF9",
    val end: String = "#C8DDF5",
    val accent: String = "#765579",
    val image: String = "",
) {
    fun accentColor() = homeColor(accent, Mauve)
}

private fun homeColor(hex: String, fallback: Color) =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)

@Composable
internal fun HomeBackground(value: HomeAppearance, modifier: Modifier) {
    val start = homeColor(value.start, Paper)
    Box(modifier.background(Brush.linearGradient(listOf(start, if (value.mode == "gradient") homeColor(value.end, start) else start)))) {
        when (value.mode) {
            "photo" -> ChatBackdropImage(value.image, R.drawable.home_background, 1f, Modifier.matchParentSize())
            "solid", "gradient" -> Unit
            else -> ChatBackdropImage(null, R.drawable.home_background, 1f, Modifier.matchParentSize())
        }
    }
}

@Composable
internal fun HomeAppearanceScreen(saved: HomeAppearance, onSave: (HomeAppearance) -> Unit, onBack: () -> Unit) {
    var draft by remember(saved) { mutableStateOf(saved) }
    Page("首页外观", "最近聊天页", onBack) {
        item {
            Box(Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(20.dp))) {
                HomeBackground(draft, Modifier.matchParentSize())
                Surface(Modifier.align(Alignment.BottomStart).padding(12.dp), shape = RoundedCornerShape(16.dp), color = Color.White.copy(alpha = .92f)) {
                    Text("最近聊天", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), color = draft.accentColor())
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("default" to "原图", "solid" to "纯色", "gradient" to "渐变", "photo" to "照片").forEach { (mode, label) ->
                    FilterChip(draft.mode == mode, { draft = draft.copy(mode = mode) }, label = { Text(label) })
                }
            }
        }
        if (draft.mode == "solid" || draft.mode == "gradient") item {
            AppearanceColor(if (draft.mode == "solid") "背景色" else "渐变起色", draft.start) { draft = draft.copy(start = it) }
        }
        if (draft.mode == "gradient") item { AppearanceColor("渐变终色", draft.end) { draft = draft.copy(end = it) } }
        if (draft.mode == "photo") item { ChatPhotoButton("选择本机背景图") { draft = draft.copy(image = it) } }
        item { AppearanceColor("强调色", draft.accent) { draft = draft.copy(accent = it) } }
        item { Button(onClick = { onSave(draft) }, enabled = draft.mode != "photo" || draft.image.isNotBlank(), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("保存首页外观") } }
    }
}
