package room.mios

import kotlinx.serialization.json.*

/**
 * Card scripts announce status through `toastr`. Because every page is its own WebView, a page
 * the reader flips back to starts from a blank JS context and announces the same line again.
 * This ledger remembers what a story already announced.
 *
 * A book session also gets an entry token: one open of the reader counts as one entry, so a
 * runtime remount inside that entry still only announces the load line once, while the next
 * visit is allowed to announce it again.
 */
object ToastLedger {
    const val WINDOW_MS = 90_000L
    const val ENTRY_WINDOW_MS = 6 * 60 * 60 * 1000L
    private const val SEPARATOR = '\u0000'
    private data class Stamp(val at: Long, val entry: String)
    private val seen = java.util.concurrent.ConcurrentHashMap<String, Stamp>()
    @Volatile var currentEntry: String = ""
    private fun key(storyId: String, entry: String, text: String) = storyId + SEPARATOR + entry + SEPARATOR + text

    fun beginEntry(storyId: String): String {
        val token = storyId + "-" + java.util.UUID.randomUUID().toString().take(8)
        currentEntry = token
        return token
    }

    fun endEntry(token: String) {
        clearEntry(token)
        if (currentEntry == token) currentEntry = ""
    }

    fun recent(storyId: String, entry: String = currentEntry, now: Long = System.currentTimeMillis()): List<String> {
        val prefix = storyId + SEPARATOR + entry + SEPARATOR
        val window = if (entry.isBlank()) WINDOW_MS else ENTRY_WINDOW_MS
        val live = mutableListOf<String>()
        for ((key, stamp) in seen) {
            if (now - stamp.at > window) seen.remove(key)
            else if (key.startsWith(prefix)) live += key.substringAfterLast(SEPARATOR)
        }
        return live
    }

    fun record(storyId: String, text: String, entry: String = currentEntry, now: Long = System.currentTimeMillis()) {
        if (text.isNotBlank()) seen[key(storyId, entry, text)] = Stamp(now, entry)
    }

    fun clearEntry(entry: String) {
        if (entry.isBlank()) return
        seen.keys.removeIf { it.split(SEPARATOR).getOrNull(1) == entry }
    }

    fun clear() { seen.clear(); currentEntry = "" }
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
        return document(story, message, character, persona, settings, variables, index, includeScripts = false)
    }

    /**
     * One payload per open story drives the session-level card runtime. It carries the enabled
     * script tree too, so panels can inspect or edit the Zod schema without a per-page copy.
     */
    fun sessionJson(story: Story, character: Character, persona: Persona?, settings: Settings, messageIndex: Int, includeScripts: Boolean = true): String {
        val variables = if (PluginManifests.enabled(settings, "mvu")) MvuVariables.resolved(story) else JsonObject(emptyMap())
        val index = messageIndex.coerceIn(0, (story.messages.size - 1).coerceAtLeast(0))
        val message = story.messages.getOrNull(index) ?: Message(role = "assistant", text = "")
        return document(story, message, character, persona, settings, variables, index, includeScripts = includeScripts)
    }

    /** ST's `/api/worldinfo/get` shape: entries keyed by uid, not the card's array. */
    fun worldbookJson(character: Character): String {
        val raw = character.book["entries"]
        val entries = when (raw) {
            is JsonArray -> raw.mapIndexed { index, item -> index.toString() to item }
            is JsonObject -> raw.entries.map { (key, item) -> key to item }
            else -> emptyList()
        }
        val rows = entries.mapNotNull { (key, value) ->
            (value as? JsonObject)?.let { key to it }
        }
        fun validUid(text: String?) = text?.toIntOrNull()?.takeIf { it >= 0 && it.toString() == text }
        fun preferredUid(key: String, entry: JsonObject) =
            validUid((entry["uid"] as? JsonPrimitive)?.content) ?: validUid((entry["id"] as? JsonPrimitive)?.content) ?: validUid(key)
        val reserved = rows.mapNotNull { (key, entry) ->
            preferredUid(key, entry)
        }.toSet()
        val used = mutableSetOf<Int>()
        var next = 0
        return buildJsonObject {
            put("name", "当前世界书")
            put("entries", buildJsonObject {
                rows.forEach { (key, entry) ->
                    val preferred = preferredUid(key, entry)
                    val uid = if (preferred != null && used.add(preferred)) preferred else {
                        while (next in reserved || next in used) next++
                        used.add(next)
                        next++
                    }
                    put(uid.toString(), buildJsonObject {
                        entry.forEach { (field, value) -> put(field, value) }
                        put("uid", uid)
                        if (entry["disable"] == null) (entry["enabled"] as? JsonPrimitive)?.booleanOrNull?.let { put("disable", !it) }
                        if (entry["displayIndex"] == null) put("displayIndex", (entry["extensions"] as? JsonObject)?.get("display_index") ?: JsonPrimitive(uid))
                    })
                }
            })
        }.toString()
    }
    private fun document(story: Story, message: Message, character: Character, persona: Persona?, settings: Settings, variables: JsonObject, index: Int, includeScripts: Boolean): String {
        val first = story.messages.firstOrNull()
        val openings = (listOf(character.greeting) + character.alternateGreetings).mapIndexed { i, original ->
            when {
                first?.edited == true && i == (first.greetingIndex ?: 0) -> first.text
                else -> first?.greetingEdits?.get(i) ?: original
            }
        }
        val messages = story.messages.mapIndexed { position, item ->
            buildJsonObject {
                put("message_id", position)
                put("role", item.role)
                put("name", if (item.role == "user") persona?.name ?: "我" else character.name)
                put("message", item.text.take(PREVIEW_LIMIT))
                if (item.variants.isNotEmpty()) {
                    put("swipes", JsonArray(item.variants.mapIndexed { i, text ->
                        JsonPrimitive((if (i == item.variantIndex) item.text else text).take(PREVIEW_LIMIT))
                    }))
                    put("swipe_id", item.variantIndex)
                } else if (position == 0 && story.mode != "chat" && item.role == "assistant") {
                    put("swipe_id", item.greetingIndex ?: openings.indexOf(item.text).coerceAtLeast(0))
                }
                put("time", item.time)
                put("data", buildJsonObject { put("stat_data", variables) })
            }
        }
        return buildJsonObject {
            put("regexRules", JsonArray(PluginManifests.regexScripts(character, settings)))
            put("plugins", buildJsonObject { PluginManifests.builtIns.forEach { put(it.id, PluginManifests.enabled(settings, it.id, story)) } })
            put("model", settings.model)
            put("characterData", buildJsonObject {
                put("id", character.id); put("name", character.name); put("description", character.description)
                put("personality", character.personality); put("scenario", character.scenario)
                put("first_mes", character.greeting); put("mes_example", character.examples)
                put("avatar", character.id); put("data", CharacterCards.cardData(character))
            })
            put("worldbook", character.book)
            put("storyId", story.id)
            put("messageId", message.id)
            put("messageIndex", index)
            put("character", character.name)
            put("user", persona?.name ?: "我")
            put("chatMode", story.mode == "chat")
            put("variables", variables)
            put("messages", JsonArray(messages))
            put("swipes", JsonArray(openings.map(::JsonPrimitive)))
            put("recentToasts", JsonArray(ToastLedger.recent(story.id, ToastLedger.currentEntry).map(::JsonPrimitive)))
            if (includeScripts) put("tavernScripts", JsonArray(PluginManifests.cardScriptTrees(character, settings)))
        }.toString()
    }
}
