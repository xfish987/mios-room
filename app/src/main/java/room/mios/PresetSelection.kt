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

fun AppData.applyRememberedPreset(story: Story, selected: String = lastPresetId): Story {
    val target = presets.find { it.id == selected } ?: return story
    val previous = presets.find { it.id == story.presetId } ?: presets.first()
    val options = story.options + rememberedOptions
    val next = story.copy(presetId = target.id, options = options).withPresetMode()
    val chatChoice = rememberedOptions[target.id]?.get(MEOWSSIAH_CHAT_ID)
    val configured = if (story.mode == "chat" && target.id == BUNDLED_MEOWSSIAH_ID && chatChoice != null)
        next.copy(options = next.options + (target.id to (next.options[target.id].orEmpty() + (MEOWSSIAH_CHAT_ID to chatChoice))))
    else next
    val oldChat = PromptEngine.chatMode(previous, story)
    return configured.copy(messages = story.messages.map { message ->
        if (message.displayPresetId.isEmpty()) message.copy(displayPresetId = previous.id, displayChatMode = oldChat) else message
    })
}
