package room.mios

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.serialization.json.JsonObject
import kotlin.math.roundToInt

@Composable
internal fun WorldEntryList(entries: List<JsonObject>, scroll: ScrollState, onEdit: (Int) -> Unit, onReorder: (List<JsonObject>) -> Unit) {
    if (entries.isEmpty()) return
    val spacing = 8.dp
    val height = 88.dp
    val density = LocalDensity.current
    val stride = with(density) { height.roundToPx() + spacing.roundToPx() }
    val edge = with(density) { 64.dp.toPx() }
    val haptic = LocalHapticFeedback.current
    var source by remember { mutableIntStateOf(-1) }
    var displacement by remember { mutableFloatStateOf(0f) }
    var fingerY by remember { mutableFloatStateOf(0f) }
    var top by remember { mutableFloatStateOf(0f) }
    var bottom by remember { mutableFloatStateOf(0f) }
    val target by remember(entries, stride) { derivedStateOf {
        (source + (displacement / stride).roundToInt()).coerceIn(entries.indices)
    } }
    val save by rememberUpdatedState(onReorder)
    LaunchedEffect(source) {
        if (source < 0) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val direction = when {
                fingerY < top + edge -> -((top + edge - fingerY) / edge).coerceIn(0f, 1f)
                fingerY > bottom - edge -> ((fingerY - bottom + edge) / edge).coerceIn(0f, 1f)
                else -> 0f
            }
            val seconds = ((now - previous) / 1e9f).coerceAtMost(.05f)
            previous = now
            if (direction != 0f) {
                val amount = scroll.scrollBy(direction * stride * 7 * seconds)
                displacement += amount
                fingerY += amount
            }
        }
    }
    Column(Modifier.fillMaxWidth().onGloballyPositioned {
        val bounds = it.boundsInRoot()
        val origin = it.positionInRoot().y
        top = bounds.top - origin
        bottom = bounds.bottom - origin
    }.pointerInput(entries, stride) {
        detectDragGesturesAfterLongPress(
            onDragStart = { point ->
                val index = (point.y / stride).toInt()
                if (index in entries.indices) {
                    source = index
                    displacement = 0f
                    fingerY = point.y
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            },
            onDragCancel = { source = -1 },
            onDragEnd = {
                if (source >= 0 && source != target) {
                    val rows = entries.toMutableList()
                    rows.add(target, rows.removeAt(source))
                    save(rows)
                }
                source = -1
            }
        ) { change, delta ->
            change.consume()
            displacement += delta.y
            fingerY = change.position.y
        }
    }, verticalArrangement = Arrangement.spacedBy(spacing)) {
        entries.forEachIndexed { index, entry ->
            val lifted = index == source
            Box(Modifier.fillMaxWidth().height(height).zIndex(if (lifted) 1f else 0f).graphicsLayer {
                translationY = when {
                    lifted -> displacement
                    source < 0 -> 0f
                    index > source && index <= target -> -stride.toFloat()
                    index < source && index >= target -> stride.toFloat()
                    else -> 0f
                }
                alpha = if (lifted) .94f else 1f
            }) {
                MenuRow("book", entry.str("name").ifBlank { entry.str("comment", "条目 ${index + 1}") },
                    (if (entry.bool("constant")) "常驻" else entry.strings("keys").joinToString("、")) +
                        if (entry.bool("enabled", true)) " · 已启用" else " · 已关闭") { onEdit(index) }
            }
        }
    }
}
