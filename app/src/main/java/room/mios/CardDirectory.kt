package room.mios

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import java.io.ByteArrayOutputStream

internal fun Character.directoryEntry(): Character {
    val preview = if (avatarPng.isEmpty()) "" else runCatching {
        val bytes = Base64.decode(avatarPng, Base64.DEFAULT)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        options.inJustDecodeBounds = false
        options.inSampleSize = Integer.highestOneBit((maxOf(options.outWidth, options.outHeight) / 192).coerceAtLeast(1))
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        try {
            val stream = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 80, stream)
            Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
        } finally { bitmap.recycle() }
    }.getOrDefault("")
    return Character(id = id, name = name, description = description, personality = personality,
        initials = initials, tint = tint, tags = tags, avatarPng = preview, chatCharacter = chatCharacter,
        hiddenRecentChatAt = hiddenRecentChatAt, hiddenRecentBookAt = hiddenRecentBookAt, directoryOnly = true,
        directoryRevision = newId(), directoryAvatarHash = avatarPng.hashCode())
}
