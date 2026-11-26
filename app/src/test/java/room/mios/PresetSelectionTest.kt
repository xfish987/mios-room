package room.mios

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class PresetSelectionTest {
    private val custom = Preset(id = "custom", name = "自定义")
    private val data = AppData(presets = listOf(custom, Preset(id = BUNDLED_RONG_ID), Preset(id = BUNDLED_MEOWSSIAH_ID)))
    private fun story(presetId: String, mode: String = "chat") = Story(characterId = "c", title = "测试", presetId = presetId, mode = mode)

    @Test fun validDefaultAppliesToBothModes() {
        val configured = data.copy(defaultPresetId = custom.id)
        assertEquals(custom.id, configured.newStoryPresetId("chat"))
        assertEquals(custom.id, configured.newStoryPresetId("book"))
    }

    @Test fun blankOrDeletedDefaultUsesModeFallback() {
        listOf("", "deleted").forEach { id ->
            val configured = data.copy(defaultPresetId = id)
            assertEquals(BUNDLED_MEOWSSIAH_ID, configured.newStoryPresetId("chat"))
            assertEquals(BUNDLED_RONG_ID, configured.newStoryPresetId("book"))
        }
    }

    @Test fun readingTemplateWinsOverDefaultAndInvalidTemplateFallsBack() {
        val configured = data.copy(defaultPresetId = custom.id)
        assertEquals(BUNDLED_RONG_ID, configured.bookStoryPresetId(story(BUNDLED_RONG_ID, "book")))
        assertEquals(custom.id, configured.bookStoryPresetId(story("deleted", "book")))
        assertEquals(BUNDLED_RONG_ID, configured.bookStoryPresetId(story(BUNDLED_MEOWSSIAH_ID).copy(bookPresetId = BUNDLED_RONG_ID)))
        assertEquals(custom.id, data.copy(defaultPresetId = BUNDLED_RONG_ID).bookStoryPresetId(story(custom.id)))
    }

    @Test fun validChatChoicesAndTheirOptionsSurviveReopening() {
        listOf(custom.id, BUNDLED_RONG_ID).forEach { id ->
            val original = story(id).copy(options = mapOf(id to mapOf("option" to false)))
            assertEquals(original, data.syncedStoryMode(original))
        }
    }

    @Test fun legacyBlankAndUnknownChatPresetsMigrateWithoutChangingHistory() {
        listOf(LEGACY_CHAT_PRESET_ID, "", "deleted").forEach { id ->
            val original = story(id).copy(messages = listOf(Message(role = "user", text = "你好")))
            val next = data.syncedStoryMode(original)
            assertEquals(BUNDLED_MEOWSSIAH_ID, next.presetId)
            assertEquals(true, next.options[BUNDLED_MEOWSSIAH_ID]?.get(MEOWSSIAH_CHAT_ID))
            assertEquals(original.messages, next.messages)
            assertEquals(next, data.syncedStoryMode(next))
        }
    }

    @Test fun unavailableMeowssiahDoesNotAssignAnUnknownPreset() {
        val original = story("deleted")
        assertEquals(original, data.copy(presets = listOf(custom)).syncedStoryMode(original))
    }

    @Test fun modeOverridesOnlyAffectMeowssiah() {
        val options = mapOf(custom.id to mapOf("option" to true), BUNDLED_MEOWSSIAH_ID to mapOf("style" to true))
        val chat = story(BUNDLED_MEOWSSIAH_ID).copy(options = options).withPresetMode()
        assertEquals(true, chat.options[BUNDLED_MEOWSSIAH_ID]?.get(MEOWSSIAH_CHAT_ID))
        val reading = chat.copy(mode = "book").withPresetMode()
        assertEquals(false, reading.options[BUNDLED_MEOWSSIAH_ID]?.get(MEOWSSIAH_CHAT_ID))
        assertEquals(true, reading.options[BUNDLED_MEOWSSIAH_ID]?.get("style"))
        assertEquals(options[custom.id], reading.options[custom.id])
        assertEquals(options, options.withChatMode(custom.id))
        assertEquals(options, story(custom.id).copy(options = options).withPresetMode().options)
    }

    @Test fun defaultPresetSerializesAndOldBackupsHaveAnEmptyDefault() {
        assertEquals("", Json.decodeFromString<AppData>("{}").defaultPresetId)
        val configured = data.copy(defaultPresetId = custom.id)
        assertEquals(configured, Json.decodeFromString<AppData>(Json.encodeToString(configured)))
    }
}
