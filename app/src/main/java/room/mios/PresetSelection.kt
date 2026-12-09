package room.mios

fun AppData.effectivePersonaId(storyId: String = ""): String =
    personas.firstOrNull { it.id == personaBindings[storyId] }?.id
        ?: personas.firstOrNull { it.id == activePersonaId }?.id ?: personas.first().id

fun AppData.newStoryPresetId(mode: String, template: Story? = null): String =
    if (mode == "chat") BUNDLED_MEOWSSIAH_ID
    else lastPresetId.takeIf { id -> presets.any { it.id == id } } ?: bookStoryPresetId(template)

/** Only Meowssiah owns the chat-format override; all other preset options remain intact. */
fun Story.withPresetMode(): Story = copy(options = when {
    mode != "chat" -> options.withoutChatMode()
    presetId == BUNDLED_MEOWSSIAH_ID -> options.withChatMode(presetId)
    else -> options
})

fun AppData.syncedStoryMode(story: Story): Story {
    val migrated = if (story.mode == "chat" && chatStoryPresetId() != null) {
        val previous = presets.find { it.id == story.presetId }
        story.copy(
            messages = if (previous == null || PromptEngine.chatMode(previous, story) ||
                (previous.id == BUNDLED_MEOWSSIAH_ID && PromptEngine.chatModeEntry(previous) == null)) story.messages else story.messages.map {
                if (it.displayPresetId.isEmpty()) it.copy(displayPresetId = previous.id, displayChatMode = PromptEngine.chatMode(previous, story)) else it
            },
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

fun AppData.applyRememberedPreset(story: Story, selected: String = presetBindings[story.id]?.takeIf { id -> presets.any { it.id == id } } ?: lastPresetId): Story {
    if (story.mode == "chat") {
        val locked = syncedStoryMode(story)
        return locked.copy(options = locked.options + rememberedOptions).withPresetMode()
    }
    val target = presets.find { it.id == selected } ?: return story
    val previous = presets.find { it.id == story.presetId } ?: presets.first()
    val options = story.options + rememberedOptions
    val next = story.copy(presetId = target.id, options = options).withPresetMode()
    val oldChat = PromptEngine.chatMode(previous, story)
    return next.copy(messages = story.messages.map { message ->
        if (message.displayPresetId.isEmpty()) message.copy(displayPresetId = previous.id, displayChatMode = oldChat) else message
    })
}
