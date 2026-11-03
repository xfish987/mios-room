package room.mios

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Matrix
import android.graphics.Paint
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Base64
import kotlin.math.roundToInt

data class AvatarCropState(val zoom: Float = 1f, val x: Float = 0f, val y: Float = 0f) {
    fun bounded(width: Int, height: Int): AvatarCropState {
        val z = zoom.coerceIn(1f, 5f)
        val minimum = minOf(width, height).coerceAtLeast(1).toFloat()
        val maxX = (width / minimum * z - 1f) / 2f
        val maxY = (height / minimum * z - 1f) / 2f
        return copy(zoom = z, x = x.coerceIn(-maxX, maxX), y = y.coerceIn(-maxY, maxY))
    }
    fun transform(width: Int, height: Int, scale: Float, dx: Float = 0f, dy: Float = 0f, pivotX: Float = 0f, pivotY: Float = 0f): AvatarCropState {
        val next = (zoom * scale).coerceIn(1f, 5f); val factor = next / zoom
        return copy(zoom = next, x = x * factor + pivotX * (1f - factor) + dx, y = y * factor + pivotY * (1f - factor) + dy).bounded(width, height)
    }
}

fun cropAvatarPng(bitmap: Bitmap, transform: AvatarCropState): String {
    val state = transform.bounded(bitmap.width, bitmap.height)
    val output = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
    val factor = 512f / minOf(bitmap.width, bitmap.height) * state.zoom
    val matrix = Matrix().apply { postScale(factor, factor); postTranslate((512 - bitmap.width * factor) / 2f + state.x * 512, (512 - bitmap.height * factor) / 2f + state.y * 512) }
    AndroidCanvas(output).drawBitmap(bitmap, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
    val bytes = ByteArrayOutputStream().apply { check(output.compress(Bitmap.CompressFormat.PNG, 100, this)) }.toByteArray()
    output.recycle()
    return Base64.getEncoder().encodeToString(bytes)
}

@Composable fun AvatarCropper(source: Bitmap, onClose: () -> Unit, onConfirm: (String) -> Unit) {
    var rotation by remember { mutableIntStateOf(0) }
    val bitmap = remember(source, rotation) { if (rotation == 0) source else Bitmap.createBitmap(source, 0, 0, source.width, source.height, Matrix().apply { postRotate(rotation.toFloat()) }, true) }
    DisposableEffect(bitmap) { onDispose { if (bitmap !== source && !bitmap.isRecycled) bitmap.recycle() } }
    val image = remember(bitmap) { bitmap.asImageBitmap() }
    var state by remember(bitmap) { mutableStateOf(AvatarCropState()) }
    var side by remember { mutableFloatStateOf(1f) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    Dialog(onDismissRequest = { if (!busy) onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = Paper) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose, enabled = !busy) { Glyph("back", "取消裁剪") }
                    Text("调整头像", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(enabled = !busy, onClick = { busy = true; scope.launch { try { val png = withContext(Dispatchers.Default) { cropAvatarPng(bitmap, state) }; onConfirm(png) } catch (_: Exception) { error = "保存头像失败，请重试。" } finally { busy = false } } }) { Text(if (busy) "保存中…" else "使用头像") }
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(24.dp)) {
                val edge = minOf(maxWidth, maxHeight)
                Canvas(Modifier.size(edge).align(Alignment.Center).clipToBounds().semantics { contentDescription = "头像裁剪区域" }.onSizeChanged { side = it.width.toFloat().coerceAtLeast(1f) }.pointerInput(bitmap, busy) {
                    detectTransformGestures { centroid, pan, zoom, _ -> if (!busy) state = state.transform(bitmap.width, bitmap.height, zoom, pan.x / side, pan.y / side, centroid.x / side - .5f, centroid.y / side - .5f) }
                }) {
                    drawRect(Color(0xFF29252E))
                    val factor = size.width / minOf(bitmap.width, bitmap.height) * state.zoom
                    val w = bitmap.width * factor; val h = bitmap.height * factor
                    drawImage(image, dstOffset = IntOffset(((size.width - w) / 2f + state.x * size.width).roundToInt(), ((size.height - h) / 2f + state.y * size.height).roundToInt()), dstSize = IntSize(w.roundToInt(), h.roundToInt()))
                    val shade = Path().apply { fillType = PathFillType.EvenOdd; addRect(Rect(Offset.Zero, size)); addOval(Rect(Offset.Zero, size)) }
                    drawPath(shade, Color.Black.copy(alpha = .55f)); drawCircle(Color.White, radius = size.width / 2 - 2.dp.toPx(), style = Stroke(2.dp.toPx()))
                }
                }
                Column(Modifier.padding(horizontal = 24.dp)) {
                    Note("拖动调整位置，双指缩放。圆框内是头像显示范围。")
                    Text("缩放  ${"%.1f".format(state.zoom)}×")
                    Slider(value = state.zoom, onValueChange = { state = state.transform(bitmap.width, bitmap.height, it / state.zoom) }, valueRange = 1f..5f, enabled = !busy)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        TextButton(onClick = { rotation = (rotation + 90) % 360 }, enabled = !busy) { Text("旋转 90°") }
                        TextButton(onClick = { state = AvatarCropState() }, enabled = !busy) { Text("重置") }
                    }
                    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
        BackHandler { if (!busy) onClose() }
    }
}
