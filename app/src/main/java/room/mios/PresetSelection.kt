package room.mios

fun AppData.validDefaultPresetId(): String? = defaultPresetId.takeIf { id ->
    id.isNotBlank() && presets.any { it.id == id }
}

fun AppData.newStoryPresetId(mode: String, template: Story? = null): String =
    if (mode == "chat") validDefaultPresetId() ?: chatStoryPresetId() ?: bookStoryPresetId(template)
    else bookStoryPresetId(template)

/** Only Meowssiah owns the chat-format override; all other preset options remain intact. */
fun Story.withPresetMode(): Story = copy(options = when {
    mode != "chat" -> options.withoutChatMode()
    presetId == BUNDLED_MEOWSSIAH_ID -> options.withChatMode(presetId)
    else -> options
})

fun AppData.syncedStoryMode(story: Story): Story {
    val needsMigration = story.presetId == LEGACY_CHAT_PRESET_ID ||
        story.presetId.isBlank() || presets.none { it.id == story.presetId }
    val migrated = if (story.mode == "chat" && needsMigration && chatStoryPresetId() != null) {
        story.copy(
            presetId = BUNDLED_MEOWSSIAH_ID,
            bookPresetId = story.bookPresetId.ifBlank { BUNDLED_RONG_ID }.let {
                if (it == BUNDLED_MEOWSSIAH_ID || it == LEGACY_CHAT_PRESET_ID) BUNDLED_RONG_ID else it
            },
        )
    } else if (story.mode != "chat" && story.presetId == LEGACY_CHAT_PRESET_ID) {
        story.copy(presetId = BUNDLED_RONG_ID)
    } else story
    return migrated.withPresetMode()
}
