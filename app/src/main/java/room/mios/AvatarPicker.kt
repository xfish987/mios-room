package room.mios

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.Base64

/** URI access is granted by Android's picker. Copy immediately; no library-wide permission is needed. */
suspend fun loadAvatarSource(context: Context, uri: Uri): Bitmap = withContext(Dispatchers.IO) {
    val bitmap = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val scale = 1536.0 / maxOf(info.size.width, info.size.height).coerceAtLeast(1)
            if (scale < 1) decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1), (info.size.height * scale).toInt().coerceAtLeast(1))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    } else {
        val bytes = context.contentResolver.openInputStream(uri)?.readBytesLimited(20_000_000) ?: error("无法读取所选图片")
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        require(options.outWidth > 0 && options.outHeight > 0) { "无法识别图片格式" }
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 1536) options.inSampleSize *= 2
        options.inJustDecodeBounds = false
        val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: error("无法解码图片")
        val orientation = runCatching { ExifInterface(bytes.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix().apply { when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { postRotate(90f); postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { postRotate(270f); postScale(-1f, 1f) }
        } }
        Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true).also { if (it !== raw) raw.recycle() }
    }
    bitmap

}

@Composable fun AvatarPicker(name: String, png: String, onChange: (String) -> Unit, onBusy: (Boolean) -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var candidate by remember { mutableStateOf<Bitmap?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            busy = true; onBusy(true); error = ""
            try { candidate = loadAvatarSource(context, uri) } catch (_: SecurityException) { error = "所选图片的访问授权已失效，请重新选择。" } catch (_: Exception) { error = "无法读取这张图片，请选择其他图片。" } finally { busy = false; onBusy(false) }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) { Avatar(Character(name = name.ifBlank { "新" }, avatarPng = png), 80) }
    OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "正在保存头像…" else "选择头像") }
    if (png.isNotBlank()) TextButton(onClick = { onChange("") }, enabled = !busy) { Text("移除头像") }
    Note("由系统授权读取所选图片，调整裁剪后保存到本机。取消选择或裁剪会保留原头像。")
    if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
    candidate?.let { bitmap -> AvatarCropper(bitmap, onClose = { candidate = null }, onConfirm = { png -> onChange(png); candidate = null }) }
}

@Composable fun Avatar(persona: Persona, size: Int = 56) = Avatar(Character(name = persona.name, avatarPng = persona.avatarPng), size)
