package room.mios

import kotlinx.serialization.json.*

/**
 * Card scripts announce status through `toastr`. Because every page is its own WebView, a page
 * the reader flips back to starts from a blank JS context and announces the same line again.
 * This ledger remembers what a story already announced, so the bridge can skip the repeat.
 */
object ToastLedger {
    const val WINDOW_MS = 90_000L
    private const val SEPARATOR = '\u0000'
    private val seen = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private fun key(storyId: String, text: String) = storyId + SEPARATOR + text

    fun recent(storyId: String, now: Long = System.currentTimeMillis()): List<String> {
        val prefix = storyId + SEPARATOR
        val live = mutableListOf<String>()
        for ((entry, stamp) in seen) {
            if (now - stamp > WINDOW_MS) seen.remove(entry)
            else if (entry.startsWith(prefix)) live += entry.substringAfter(SEPARATOR)
        }
        return live
    }

    fun record(storyId: String, text: String, now: Long = System.currentTimeMillis()) {
        if (text.isNotBlank()) seen[key(storyId, text)] = now
    }

    fun clear() = seen.clear()
}

/**
 * Data handed to a card's embedded HTML panel. Panels expect the Tavern Helper shapes
 * (`getChatMessages`, `Mvu.getMvuData`, `getCurrentMessageId`), not the app's models.
 */
object TavernBridge {
    const val PREVIEW_LIMIT = 4_000

    fun json(story: Story, message: Message, character: Character, persona: Persona?, settings: Settings = Settings()): String {
        val variables = if (PluginManifests.enabled(settings, "mvu")) MvuVariables.resolved(story) else JsonObject(emptyMap())
        val index = story.messages.indexOfFirst { it.id == message.id }.coerceAtLeast(0)
        val messages = story.messages.mapIndexed { position, item ->
            buildJsonObject {
                put("message_id", position)
                put("role", item.role)
                put("name", if (item.role == "user") persona?.name ?: "我" else character.name)
                put("message", item.text.take(PREVIEW_LIMIT))
                put("time", item.time)
                put("data", buildJsonObject { put("stat_data", variables) })
            }
        }
        return buildJsonObject {
            put("plugins", buildJsonObject { PluginManifests.builtIns.forEach { put(it.id, PluginManifests.enabled(settings, it.id)) } })
            put("model", settings.model)
            put("characterData", buildJsonObject { put("id", character.id); put("name", character.name); put("description", character.description) })
            put("worldbook", character.book)
            put("storyId", story.id)
            put("messageId", message.id)
            put("messageIndex", index)
            put("character", character.name)
            put("user", persona?.name ?: "我")
            put("chatMode", story.mode == "chat")
            put("variables", variables)
            put("messages", JsonArray(messages))
            put("swipes", JsonArray((listOf(character.greeting) + character.alternateGreetings).map(::JsonPrimitive)))
            put("recentToasts", JsonArray(ToastLedger.recent(story.id).map(::JsonPrimitive)))
        }.toString()
    }
}
