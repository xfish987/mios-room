package room.mios

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class BackupTest {
    @Test fun fullRoundTripPreservesAllPersonalFieldsAndFonts() {
        val message = Message(id = "m", role = "user", text = "约定周三去旧书店。", edited = true)
        val c = Character(id = "c", name = "小兰", avatarPng = "角色图片", tags = listOf("收藏"), book = kotlinx.serialization.json.buildJsonObject { put("entries", kotlinx.serialization.json.JsonArray(emptyList())) })
        val data = AppData(characters = listOf(c), personas = listOf(Persona("p", "我", avatarPng = "用户头像")), stories = listOf(Story("s", "c", "旧书店", personaId = "p", messages = listOf(message), draft = "未发送草稿")), avatarLibrary = listOf("原图一", "原图二"), characterTags = listOf("收藏"), activePersonaId = "p", memories = listOf(Memory(storyId = "s", content = "约定", sourceIds = listOf("m"))))
        val settings = Settings(homeHero = HomeHeroPreferences(title = "我的房间", background = "横幅图片"), readingFonts = listOf(ReadingFont("f", "自选字体", "custom.font")), readingProfiles = listOf(ReadingProfile(fontId = "f", backgroundId = "photo")), readingBackgrounds = listOf(ReadingBackground("photo", "照片", "背景图片")), channels = listOf(AiChannel(reasoningEnabled = true)))
        val bytes = byteArrayOf(1, 2, 3, 4)
        val raw = BackupCodec.encode(data, settings) { bytes }
        val restored = BackupCodec.decode(raw)
        assertEquals(data, restored.data); assertEquals(settings, restored.settings)
        assertArrayEquals(bytes, restored.fonts.getValue("custom.font"))
        assertFalse(raw.contains("secret_")); assertFalse(raw.contains("apiKey"))
    }
    @Test fun oldBackupKeepsSettingsAndDefaultsNewFields() {
        val old = """{"version":1,"characters":[{"id":"c","name":"Mio","avatarPng":"photo"}],"stories":[{"id":"s","characterId":"c","title":"旧故事","messages":[{"id":"m","role":"user","text":"旧记录"}]}]}"""
        val restored = BackupCodec.decode(old)
        assertNull(restored.settings); assertEquals("photo", restored.data.characters.single().avatarPng)
        assertEquals("旧记录", restored.data.stories.single().messages.single().text)
        assertFalse(Settings().reasoningEnabled); assertFalse(AiChannel().reasoningEnabled)
    }
    @Test fun invalidReferencesAndFontTraversalAreRejectedBeforeWrites() {
        assertTrue(runCatching { BackupCodec.decode(codec.encodeToString(AppData(stories = listOf(Story(characterId = "missing", title = "bad"))))) }.isFailure)
        assertTrue(runCatching { BackupCodec.safeName("../secret.font") }.isFailure)
        val raw = BackupCodec.encode(AppData(), Settings(readingFonts = listOf(ReadingFont("f", "font", "valid.font")))) { byteArrayOf(1, 2) }
        assertTrue(runCatching { BackupCodec.decode(raw.replace("AQI=", "AQM=")) }.isFailure)
    }
}
