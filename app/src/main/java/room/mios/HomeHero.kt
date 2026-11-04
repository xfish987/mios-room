package room.mios

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

@Serializable data class HomeHeroPreferences(
    val title: String = "把日常放轻，\n让故事慢慢发生。", val subtitle: String = "YOUR LITTLE ROOM",
    val titleSize: Float = 21f, val subtitleSize: Float = 9f, val background: String = ""
)

@Composable fun HomeHeroCard(value: HomeHeroPreferences, onSave: (HomeHeroPreferences) -> Unit) {
    var position by remember { mutableStateOf<Offset?>(null) }
    var editor by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    Box(Modifier.padding(bottom = 8.dp).pointerInput(Unit) { detectTapGestures(onLongPress = { position = it; haptics.performHapticFeedback(HapticFeedbackType.LongPress) }) }.semantics { onLongClick("编辑首页横幅") { position = Offset.Zero; true } }) {
        HomeHeroContent(value)
        position?.let { point -> Popup(popupPositionProvider = object : PopupPositionProvider {
            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
                val margin = with(density) { 12.dp.roundToPx() }; val gap = with(density) { 16.dp.roundToPx() }
                val x = (anchorBounds.left + point.x.toInt() - popupContentSize.width / 2).coerceIn(margin, (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin))
                val fingerY = anchorBounds.top + point.y.toInt()
                val y = (if (fingerY - popupContentSize.height - gap > margin) fingerY - popupContentSize.height - gap else fingerY + gap).coerceIn(margin, (windowSize.height - popupContentSize.height - margin).coerceAtLeast(margin))
                return IntOffset(x, y)
            }
        }, onDismissRequest = { position = null }, properties = PopupProperties(focusable = true)) {
            Surface(shape = CircleShape, color = Color(0xEEFFF9FF), border = BorderStroke(.7.dp, Color.White)) {
                IconButton(onClick = { position = null; editor = true }, modifier = Modifier.size(48.dp)) { Glyph("edit", "编辑横幅") }
            }
        } }
    }
    if (editor) HomeHeroEditor(value, { editor = false }, { onSave(it); editor = false })
}

@Composable internal fun HomeHeroContent(value: HomeHeroPreferences, modifier: Modifier = Modifier) {
    val bitmap = remember(value.background) { if (value.background.isBlank()) null else runCatching { val bytes = java.util.Base64.getDecoder().decode(value.background); android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull() }
    Surface(shape = RoundedCornerShape(23.dp), color = Color(0x18EBE9FF), modifier = modifier.shadow(12.dp, RoundedCornerShape(23.dp), ambientColor = Color(0xFFD5B4D8), spotColor = Color(0xFFCFA5D2))) {
        Box(Modifier.fillMaxWidth().height(156.dp).clip(RoundedCornerShape(23.dp))) {
            if (bitmap != null) Image(bitmap, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.CenterEnd)
            else Image(painterResource(R.drawable.home_daily), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.CenterEnd, alpha = .91f)
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Color(0x79E4EDFF), Color(0x26F0E9FF), Color(0x08FFFFFF)))))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.White.copy(alpha = .18f), Color.Transparent, Color(0x16D6DBFF)))))
            Column(Modifier.fillMaxSize().padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.Start) {
                Text(value.title, fontFamily = RoomSerif, fontSize = value.titleSize.coerceIn(14f, 32f).sp, lineHeight = (value.titleSize.coerceIn(14f, 32f) * 1.4f).sp, color = Color(0xFF584061), textAlign = TextAlign.Start, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (value.subtitle.isNotBlank()) Text(value.subtitle, fontSize = value.subtitleSize.coerceIn(7f, 16f).sp, letterSpacing = 1.6.sp, color = Color(0xFF9A86C0), textAlign = TextAlign.Start, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                Box(Modifier.padding(top = 8.dp).width(16.dp).height(1.dp).background(Color(0xFFB8A6E5)))
            }
            Box(Modifier.fillMaxSize().border(BorderStroke(.7.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = .85f), Color.White.copy(alpha = .12f), Color.White.copy(alpha = .65f)))), RoundedCornerShape(23.dp)))
        }
    }
}

@Composable internal fun HomeHeroEditor(original: HomeHeroPreferences, onClose: () -> Unit, onSave: (HomeHeroPreferences) -> Unit) {
    var value by remember { mutableStateOf(original) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            busy = true; error = ""
            try { val image = withContext(Dispatchers.IO) { val bitmap = loadAvatarSource(context, uri); try { val bytes = java.io.ByteArrayOutputStream(); bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, bytes); java.util.Base64.getEncoder().encodeToString(bytes.toByteArray()) } finally { bitmap.recycle() } }; value = value.copy(background = image) }
            catch (_: Exception) { error = "无法读取背景，请重新选择图片。" }
            finally { busy = false }
        }
    }
    EditorShell("横幅编辑", value != original, onClose, { onSave(value) }, value.title.isNotBlank() && !busy) {
        Text("预览", color = Muted)
        HomeHeroContent(value)
        OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(if (busy) "正在读取图片…" else "更换横幅背景") }
        if (value.background.isNotBlank()) TextButton(onClick = { value = value.copy(background = "") }, enabled = !busy) { Text("使用原始背景") }
        Field("大字标题", value.title, { value = value.copy(title = it.take(120)) }, 2)
        Text("大字字号 · ${value.titleSize.toInt()} sp", color = Ink)
        Slider(value.titleSize, { value = value.copy(titleSize = it) }, valueRange = 14f..32f)
        Field("紫色小字", value.subtitle, { value = value.copy(subtitle = it.take(120)) })
        Text("小字字号 · ${value.subtitleSize.toInt()} sp", color = Ink)
        Slider(value.subtitleSize, { value = value.copy(subtitleSize = it) }, valueRange = 7f..16f)
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
    }
}
