package room.mios

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.util.Base64

internal fun Context.writeCharacterCard(uri: Uri, character: Character, png: Boolean) {
    require(!character.directoryOnly) { "需要完整角色卡才能导出" }
    val card = exportSource(character)
    val bytes = if (png) {
        val cover = Base64.getDecoder().decode(card.avatarPng)
        if (cover.take(8) == listOf<Byte>(-119, 80, 78, 71, 13, 10, 26, 10)) {
            CharacterCards.png(card, byteArrayOf())
        } else {
            val bitmap = if (cover.isEmpty()) BitmapFactory.decodeResource(resources, R.drawable.app_icon)
                else BitmapFactory.decodeByteArray(cover, 0, cover.size)
            requireNotNull(bitmap) { "无法读取角色封面" }
            val output = ByteArrayOutputStream()
            try { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) } finally { bitmap.recycle() }
            CharacterCards.png(card.copy(avatarPng = ""), output.toByteArray())
        }
    } else CharacterCards.json(card).toByteArray(Charsets.UTF_8)
    require(bytes.size <= 20_000_000) { "导出文件超过本应用的 20 MB 导入上限" }
    contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } ?: error("无法写入文件")
}
