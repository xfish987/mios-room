package room.mios

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.jsonObject
import java.util.Base64

@Serializable data class BackupFont(val fileName: String, val data: String, val sha256: String)
@Serializable data class PersonalBackup(
    val format: String = "mios-room-backup", val backupVersion: Int = 2,
    val appData: AppData, val settings: Settings, val fonts: List<BackupFont> = emptyList()
)
data class RestoredBackup(val data: AppData, val settings: Settings?, val fonts: Map<String, ByteArray>)

/** Keys live in a separate Keystore-backed store and are never serializable here. */
object BackupCodec {
    const val MAX_BYTES = 160_000_000
    fun encode(data: AppData, settings: Settings, readFont: (String) -> ByteArray): String {
        val fonts = settings.readingFonts.map { font ->
            safeName(font.fileName)
            val bytes = readFont(font.fileName)
            require(bytes.isNotEmpty() && bytes.size <= 40_000_000) { "备份字体缺失或过大：${font.name}" }
            BackupFont(font.fileName, Base64.getEncoder().encodeToString(bytes), digest(bytes))
        }
        return codec.encodeToString(PersonalBackup(appData = data, settings = settings, fonts = fonts)).also {
            require(it.toByteArray().size <= MAX_BYTES) { "备份超过 160 MB，请先清理不需要的图片或字体" }
        }
    }
    fun decode(raw: String): RestoredBackup {
        require(raw.length <= MAX_BYTES) { "备份超过 160 MB" }
        val root = codec.parseToJsonElement(raw).jsonObject
        val result = if ("format" in root) {
            val backup = codec.decodeFromString<PersonalBackup>(raw)
            require(backup.format == "mios-room-backup" && backup.backupVersion == 2) { "不支持的备份版本" }
            unique(backup.fonts.map { it.fileName })
            val fonts = backup.fonts.associate { font ->
                safeName(font.fileName)
                val bytes = Base64.getDecoder().decode(font.data)
                require(bytes.isNotEmpty() && bytes.size <= 40_000_000 && digest(bytes) == font.sha256) { "备份字体校验失败" }
                font.fileName to bytes
            }
            require(backup.settings.readingFonts.all { it.fileName in fonts }) { "备份缺少自选字体" }
            validateSettings(backup.settings)
            RestoredBackup(backup.appData, backup.settings, fonts)
        } else RestoredBackup(codec.decodeFromString<AppData>(raw), null, emptyMap())
        validateData(result.data)
        return result
    }
    fun validateSettings(settings: Settings) {
            unique(settings.chatProfiles.map { it.id })
            unique(settings.chatBackgrounds.map { it.id })
            require(settings.availableChatProfiles().any { it.id == settings.activeChatProfileId }) { "备份中的聊天方案不存在" }
            settings.availableChatProfiles().forEach { settings.withChatProfile(it, false) }
            unique(settings.readingProfiles.map { it.id })
            unique(settings.readingFonts.map { it.id })
            unique(settings.readingBackgrounds.map { it.id })
            settings.availableReadingProfiles().forEach { profile ->
                require(profile.fontId in setOf("serif", "sans") || settings.readingFonts.any { it.id == profile.fontId }) { "阅读方案缺少字体" }
                require(profile.backgroundId in setOf("solid", "stardust", "mist", "window", "shelf", "night") || settings.readingBackgrounds.any { it.id == profile.backgroundId }) { "阅读方案缺少背景" }
                settings.withReadingProfile(profile, false)
            }
    }
    fun validateData(data: AppData) {
        require(data.version == 1 && data.personas.isNotEmpty() && data.presets.isNotEmpty()) { "不支持的备份格式" }
        unique(data.characters.map { it.id }); unique(data.personas.map { it.id }); unique(data.presets.map { it.id }); unique(data.stories.map { it.id })
        unique(data.memories.map { it.id }); unique(data.memorySegments.map { it.id })
        require(data.stories.all { s -> data.characters.any { it.id == s.characterId } }) { "备份中的角色引用不完整" }
        data.stories.forEach { unique(it.messages.map { m -> m.id }) }
        val stories = data.stories.mapTo(hashSetOf()) { it.id }
        val archives = data.memoryArchives.associateBy { it.id }
        fun knownOrigin(storyId: String, archiveId: String): Boolean =
            storyId in stories || archives[archiveId]?.characterId?.isNotBlank() == true
        require(data.memories.all { knownOrigin(it.storyId, it.archiveId) } &&
            data.memorySegments.all { knownOrigin(it.storyId, it.archiveId) }) { "备份中的记忆引用不完整" }
    }
    fun safeName(name: String) { require(name.matches(Regex("[A-Za-z0-9_-]+\\.font"))) { "备份字体文件名不合法" } }
    private fun unique(ids: List<String>) { require(ids.all { it.isNotBlank() } && ids.size == ids.distinct().size) { "备份包含重复或空标识" } }
    private fun digest(bytes: ByteArray) = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
