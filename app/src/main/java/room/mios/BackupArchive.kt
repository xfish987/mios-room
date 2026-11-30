@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
package room.mios

import kotlinx.serialization.json.encodeToStream
import kotlinx.serialization.json.decodeFromStream
import java.io.*
import java.util.zip.*

class StagedBackup(val data: AppData, val settings: Settings?, val fonts: Map<String, File>, private val directory: File, val privateFile: File? = null) : AutoCloseable {
    override fun close() { directory.listFiles()?.forEach { it.delete() }; directory.delete() }
}

/** Stream large fonts and JSON directly; never construct a base64 copy of a font. */
object BackupArchive {
    fun write(output: OutputStream, data: AppData, settings: Settings, privateBytes: ByteArray? = null, fontFile: (String) -> File) {
        ZipOutputStream(BufferedOutputStream(output)).use { zip ->
            zip.putNextEntry(ZipEntry("format.txt")); zip.write((if (privateBytes == null) "mios-room-backup:3" else "mios-room-backup:4").toByteArray()); zip.closeEntry()
            zip.putNextEntry(ZipEntry("data.json")); codec.encodeToStream(data, zip); zip.closeEntry()
            zip.putNextEntry(ZipEntry("settings.json")); codec.encodeToStream(settings, zip); zip.closeEntry()
            privateBytes?.let { zip.putNextEntry(ZipEntry("private.bin")); zip.write(it); zip.closeEntry() }
            settings.readingFonts.distinctBy { it.fileName }.forEach { font ->
                BackupCodec.safeName(font.fileName)
                val file = fontFile(font.fileName)
                require(file.exists() && file.length() in 1..40_000_000) { "自选字体缺失，请重新导入后备份" }
                zip.putNextEntry(ZipEntry("fonts/${font.fileName}")); file.inputStream().use { it.copyTo(zip) }; zip.closeEntry()
            }
        }
    }
    fun read(input: InputStream, cache: File): StagedBackup {
        val directory = File(cache, "backup-${newId()}").apply { mkdirs() }
        try {
            val buffered = BufferedInputStream(input)
            buffered.mark(4); val signature = ByteArray(4); val count = buffered.read(signature); buffered.reset()
            if (count != 4 || signature[0] != 0x50.toByte() || signature[1] != 0x4b.toByte()) {
                val legacy = BackupCodec.decode(buffered.use { it.readBytesLimited(BackupCodec.MAX_BYTES).toString(Charsets.UTF_8) })
                val fonts = legacy.fonts.mapValues { (name, bytes) -> File(directory, name).apply { writeBytes(bytes) } }
                return StagedBackup(legacy.data, legacy.settings, fonts, directory)
            }
            var available = directory.usableSpace
            val files = linkedMapOf<String, File>()
            ZipInputStream(buffered).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    require(!entry.isDirectory && entry.name !in files) { "备份条目不合法" }
                    require(entry.name in setOf("format.txt", "data.json", "settings.json", "private.bin") || entry.name.startsWith("fonts/")) { "未知备份条目" }
                    val name = if (entry.name.startsWith("fonts/")) entry.name.removePrefix("fonts/").also(BackupCodec::safeName) else entry.name
                    val file = File(directory, name)
                    var size = 0L
                    file.outputStream().buffered().use { out ->
                        val buffer = ByteArray(32768)
                        while (true) { val n = zip.read(buffer); if (n < 0) break; size += n; available -= n
                            if (available < 16_777_216) {
                                available = directory.usableSpace
                                require(available >= 16_777_216) { "设备剩余空间不足，无法完整恢复备份" }
                            }
                            require(entry.name != "format.txt" || size <= 128) { "备份格式标记无效" }
                            require(!entry.name.startsWith("fonts/") || size <= 40_000_000) { "备份字体过大" }
                            out.write(buffer, 0, n)
                        }
                    }
                    files[entry.name] = file; zip.closeEntry()
                }
            }
            val version = files["format.txt"]?.readText()
            require(version == (if ("private.bin" in files) "mios-room-backup:4" else "mios-room-backup:3")) { "不支持的备份版本" }
            val data = files.getValue("data.json").inputStream().use { codec.decodeFromStream<AppData>(it) }
            val settings = files.getValue("settings.json").inputStream().use { codec.decodeFromStream<Settings>(it) }
            BackupCodec.validateData(data)
            BackupCodec.validateSettings(settings)
            val fonts = files.filterKeys { it.startsWith("fonts/") }.mapKeys { it.key.removePrefix("fonts/") }
            require(settings.readingFonts.all { it.fileName in fonts }) { "备份缺少自选字体" }
            return StagedBackup(data, settings, fonts, directory, files["private.bin"])
        } catch (e: Throwable) {
            directory.listFiles()?.forEach { it.delete() }; directory.delete(); throw e
        }
    }
}
