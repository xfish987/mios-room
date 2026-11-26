package room.mios

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Base64

/** Decode only local media, off the UI thread, and never keep the previous character's portrait. */
@Composable
internal fun ChatBackdropImage(image: String?, builtin: Int?, opacity: Float, modifier: Modifier) {
    if (opacity <= 0f) return
    if (image.isNullOrBlank()) {
        if (builtin != null) Image(painterResource(builtin), null, modifier, contentScale = ContentScale.Crop, alpha = opacity)
        return
    }
    key(image) {
        val bitmap by produceState<ImageBitmap?>(null, image) {
            value = withContext(Dispatchers.Default) {
                runCatching {
                    val bytes = Base64.getDecoder().decode(image)
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    var sample = 1
                    while (maxOf(opts.outWidth, opts.outHeight) / sample > 2048) sample *= 2
                    opts.inJustDecodeBounds = false
                    opts.inSampleSize = sample
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
                }.getOrNull()
            }
        }
        bitmap?.let { Image(it, null, modifier, contentScale = ContentScale.Crop, alpha = opacity) }
    }
}
