package room.mios

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class ChatAppearanceTest {
    @Test fun legacySettingsGetIndependentChatDefaults() {
        val old = codec.decodeFromString<Settings>("""{"fontSize":26,"lineHeight":2.1}""")
        assertEquals(ChatProfile(), old.activeChatProfile())
        assertEquals(26f, old.activeReadingProfile().fontSize)
    }

    @Test fun copyRenameActivateAndDeletePreserveOtherSettings() {
        val base = Settings(model = "model", fontSize = 21f)
        val custom = ChatProfile(id = "custom", name = " 副本 ", userFontSize = 19f)
        val added = base.withChatProfile(custom, false)
        assertEquals("default", added.activeChatProfileId)
        val active = added.activateChatProfile(custom.id)
        assertEquals("副本", active.activeChatProfile().name)
        val renamed = active.withChatProfile(custom.copy(name = "暖黄"), false)
        assertEquals("暖黄", renamed.activeChatProfile().name)
        val removed = renamed.withoutChatProfile(custom.id)
        assertEquals(base.copy(chatProfiles = listOf(ChatProfile())), removed)
    }

    @Test fun serializationAndBackupCheckChatAssetsSeparately() {
        val photo = ReadingBackground("photo", "相片", "YWJj")
        val profile = ChatProfile(backgroundId = photo.id, backgroundAlpha = .4f, backgroundColor = "#221133",
            inputColor = "#DDCCBB", iconColor = "#223344", userBubbleColor = "#BBCCDD", characterBubbleColor = "#EEFFAA",
            userFontSize = 23f, characterFontSize = 18f, userFontId = "serif", userTextColor = "#220000", characterTextColor = "#000022")
        val saved = Settings(chatBackgrounds = listOf(photo)).withChatProfile(profile)
        assertEquals(saved, codec.decodeFromString<Settings>(codec.encodeToString(saved)))
        BackupCodec.validateSettings(saved)
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.validateSettings(saved.copy(chatBackgrounds = emptyList(), readingBackgrounds = listOf(photo))) }
        assertThrows(IllegalArgumentException::class.java) { BackupCodec.validateSettings(saved.copy(activeChatProfileId = "missing")) }
    }

    @Test fun invalidValuesAndLastProfileAreRejected() {
        val base = Settings()
        val p = ChatProfile()
        listOf(p.copy(id = ""), p.copy(name = "  "), p.copy(id = "dupe"), p.copy(characterFontSize = Float.NaN), p.copy(userFontId = "missing"), p.copy(backgroundAlpha = 1.1f), p.copy(userTextColor = "bad"), p.copy(backgroundId = "unknown")).forEach {
            assertThrows(IllegalArgumentException::class.java) { base.withChatProfile(it) }
        }
        assertThrows(IllegalArgumentException::class.java) { base.withoutChatProfile(p.id) }
        assertThrows(IllegalArgumentException::class.java) { base.activateChatProfile("absent") }
    }
}
