package room.mios

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Paper = Color(0xFFF7F4F1)
val Ink = Color(0xFF48414E)
val Mauve = Color(0xFF82718E)
val Muted = Color(0xFF79717D)
val Sage = Color(0xFFE6EBE1)
val Blush = Color(0xFFF2E4E5)
val Lilac = Color(0xFFEDE7F1)
val MioColors = lightColorScheme(primary = Mauve, onPrimary = Color.White, primaryContainer = Lilac, onPrimaryContainer = Ink, secondary = Color(0xFF76806E), secondaryContainer = Sage, background = Paper, onBackground = Ink, surface = Color(0xFFFFFCFA), onSurface = Ink, surfaceVariant = Color(0xFFF0EAED), onSurfaceVariant = Muted, outline = Color(0xFFAAA0AC), outlineVariant = Color(0xFFE7DFE6), error = Color(0xFFA34E58))

@Composable fun MioTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = MioColors, typography = Typography(
        headlineLarge = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Serif, fontSize = 34.sp, fontWeight = FontWeight.Normal, lineHeight = 44.sp),
        headlineMedium = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Serif, fontSize = 27.sp, lineHeight = 36.sp),
        titleLarge = androidx.compose.ui.text.TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Medium),
        bodyLarge = androidx.compose.ui.text.TextStyle(fontSize = 16.sp, lineHeight = 26.sp),
        bodyMedium = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, lineHeight = 22.sp),
    ), shapes = Shapes(small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp)), content = content)
}
@Composable fun Glyph(name: String, label: String? = null, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) {
    val id = when (name) {
        "chat" -> R.drawable.ic_message_circle; "people" -> R.drawable.ic_users; "settings" -> R.drawable.ic_settings_2
        "plus" -> R.drawable.ic_plus; "back" -> R.drawable.ic_chevron_left; "next" -> R.drawable.ic_chevron_right
        "send" -> R.drawable.ic_send; "stop" -> R.drawable.ic_square; "sliders" -> R.drawable.ic_sliders_horizontal
        "book" -> R.drawable.ic_book_open; "memory" -> R.drawable.ic_brain; "sparkles" -> R.drawable.ic_sparkles
        "leaf" -> R.drawable.ic_leaf; "more" -> R.drawable.ic_ellipsis; "up" -> R.drawable.ic_arrow_up
        "down" -> R.drawable.ic_arrow_down; "check" -> R.drawable.ic_check; "delete" -> R.drawable.ic_trash_2
        "download" -> R.drawable.ic_download; "upload" -> R.drawable.ic_upload; "moon" -> R.drawable.ic_moon
        "edit" -> R.drawable.ic_pencil; else -> R.drawable.ic_x
    }
    Icon(painterResource(id), label, modifier.size(22.dp), tint = tint)
}
@Composable fun Avatar(character: Character, size: Int = 56) {
    val bitmap = remember(character.avatarPng) { if (character.avatarPng.isBlank()) null else runCatching { val bytes = java.util.Base64.getDecoder().decode(character.avatarPng); val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }; android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options); options.inSampleSize = (maxOf(options.outWidth, options.outHeight) / 256).coerceAtLeast(1); options.inJustDecodeBounds = false; android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap() }.getOrNull() }
    if (bitmap != null) { Image(bitmap, character.name, Modifier.size(size.dp).clip(CircleShape), contentScale = ContentScale.Crop); return }
    Box(Modifier.size(size.dp).background(listOf(Lilac, Sage, Blush)[character.tint.mod(3)], CircleShape), contentAlignment = Alignment.Center) {
        Text(character.initials.ifBlank { character.name.take(1) }, fontFamily = FontFamily.Serif, fontSize = (size * .38f).sp, color = Mauve)
    }
}
@Composable fun Botanical(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val color = Color(0xFF9BA58F).copy(alpha = .58f)
        val stem = Path().apply { moveTo(size.width * .25f, size.height); cubicTo(size.width * .7f, size.height * .7f, size.width * .3f, size.height * .35f, size.width * .7f, 0f) }
        drawPath(stem, color, style = Stroke(2.dp.toPx()))
        for (i in 1..5) {
            val y = size.height * (i / 6f); val x = size.width * (.48f + if (i % 2 == 0) .04f else 0f)
            val side = if (i % 2 == 0) 1 else -1
            val leaf = Path().apply { moveTo(x, y); quadraticBezierTo(x + side * size.width * .48f, y - size.height * .02f, x + side * size.width * .3f, y - size.height * .17f); quadraticBezierTo(x + side * size.width * .01f, y - size.height * .15f, x, y) }
            drawPath(leaf, color.copy(alpha = .27f)); drawPath(leaf, color, style = Stroke(1.dp.toPx()))
        }
    }
}
