package room.mios

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.Base64

class PersonalDataTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun backupRestorePreservesImagesFontDraftWorldBookAndLocalCredentials() = runBlocking {
        val store = LocalStore(context)
        store.initialize()
        val original = store.data.first(); val oldSettings = store.settings.first()
        val testKey = "local-test-only-not-a-real-credential"
        store.setSecret("qa-backup", testKey)
        val fontName = "qa-backup.font"
        val fontFile = File(context.filesDir, "reading-fonts/$fontName").apply { parentFile?.mkdirs() }
        context.resources.openRawResource(R.font.source_han_serif_regular).use { fontFile.writeBytes(it.readBytes()) }
        try {
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val charImage = instrumentation.context.assets.open("reader-character.jpeg").use { Base64.getEncoder().encodeToString(it.readBytes()) }
            val userImage = instrumentation.context.assets.open("reader-user.jpeg").use { Base64.getEncoder().encodeToString(it.readBytes()) }
            val character = Character(id = "qa-backup-character", name = "备份测试角色", avatarPng = charImage, book = kotlinx.serialization.json.buildJsonObject { put("name", kotlinx.serialization.json.JsonPrimitive("独立世界书")) })
            val persona = Persona(id = "qa-backup-persona", name = "我", avatarPng = userImage)
            val story = Story(id = "qa-backup-story", characterId = character.id, title = "备份验收", personaId = persona.id, draft = "未发送草稿", messages = listOf(Message(id = "qa-backup-msg", role = "user", text = "周三去旧书店。", sequence = 1)))
            val value = LongMemory.archive(original.copy(characters = original.characters + character, personas = original.personas + persona, stories = original.stories + story, avatarLibrary = original.avatarLibrary + listOf(charImage, userImage)), story.id, Settings(), true)
            val retired = story.copy(id = "qa-retired")
            val archived = LongMemory.favorite(value.copy(stories = value.stories + retired), retired.id, retired.messages.single(), "旧书店").withoutConversation(retired.id)
            store.update { archived }
            val config = oldSettings.copy(pluginStates = mapOf("twintail" to true, "prompt-template" to false), readingFonts = oldSettings.readingFonts + ReadingFont("qa-backup-font", "测试宋体", fontName), homeHero = HomeHeroPreferences(title = "我的横幅", background = charImage))
            store.saveSettings(config)
            val archive = File(context.cacheDir, "qa-backup.zip")
            val origin = PortableBackup.readerOrigin(story.messages.single().id)
            val panel = mapOf(origin to mapOf("panel" to "仙界"))
            PortableBackup.restore(context, panel)
            archive.outputStream().use { store.exportBackup(it, "test-password") }
            PortableBackup.restore(context, mapOf(origin to emptyMap()))
            val decoded = archive.inputStream().use { BackupArchive.read(it, context.cacheDir) }
            store.update { AppData() }; store.saveSettings(Settings())
            assertTrue(PortableBackup.open(requireNotNull(decoded.privateFile).readBytes(), "test-password").secrets.isEmpty())
            store.setSecret("qa-backup", "replacement")
            store.setSecret("paintbox_qa", testKey)
            fontFile.delete()
            try { store.restoreBackup(decoded, "test-password") } finally { decoded.close(); archive.delete() }
            val restored = store.data.first(); val restoredConfig = store.settings.first()
            assertEquals(value.characters, restored.characters)
            assertEquals(value.personas, restored.personas)
            assertEquals(value.stories, restored.stories)
            assertEquals(archived.memories, restored.memories)
            assertEquals(archived.memoryArchives, restored.memoryArchives)
            assertEquals(archived.presets, restored.presets)
            assertEquals(config.copy(readingFonts = restoredConfig.readingFonts), restoredConfig)
            assertEquals(value.memorySegments, restored.memorySegments)
            assertEquals(value.avatarLibrary, restored.avatarLibrary)
            assertEquals(config.homeHero, restoredConfig.homeHero)
            val restoredFont = restoredConfig.readingFonts.single { it.id == "qa-backup-font" }
            assertNotEquals(fontName, restoredFont.fileName)
            assertTrue(File(context.filesDir, "reading-fonts/${restoredFont.fileName}").exists())
            assertNotNull(android.graphics.Typeface.createFromFile(File(context.filesDir, "reading-fonts/${restoredFont.fileName}")))
            assertEquals("replacement", store.secret("qa-backup"))
            assertEquals(testKey, store.secret("paintbox_qa"))
            assertEquals(panel[origin], PortableBackup.snapshot(context, setOf(origin))[origin])
            val oldJson = kotlinx.serialization.json.Json.encodeToString(AppData.serializer(), original)
            val legacy = BackupArchive.read(oldJson.byteInputStream(), context.cacheDir)
            try { store.restoreBackup(legacy) } finally { legacy.close() }
            assertEquals(restoredConfig, store.settings.first())
        } finally {
            store.settings.first().readingFonts.filter { it.id == "qa-backup-font" }.forEach { File(context.filesDir, "reading-fonts/${it.fileName}").delete() }
            store.update { original }; store.saveSettings(oldSettings); store.setSecret("qa-backup", ""); store.setSecret("paintbox_qa", ""); fontFile.delete()
        }
    }
}
