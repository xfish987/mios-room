package room.mios

import kotlinx.serialization.json.*

internal typealias OpeningGenerator = suspend (Character, Int, String, Boolean) -> String
internal val writingLabels = mapOf("description" to "角色描述", "personality" to "性格", "scenario" to "故事背景")

internal fun Character.writingField(key: String): String = when (key) {
    "description" -> description
    "personality" -> personality
    "scenario" -> scenario
    else -> {
        val i = key.substringAfter(':').toInt()
        when {
            key.startsWith("bubble:") -> chatOpening()[i].content
            i == 0 -> greeting
            else -> alternateGreetings[i - 1]
        }
    }
}

internal fun Character.withWritingField(key: String, text: String): Character = when (key) {
    "description" -> copy(description = text)
    "personality" -> copy(personality = text)
    "scenario" -> copy(scenario = text)
    else -> {
        val i = key.substringAfter(':').toInt()
        when {
            key.startsWith("bubble:") -> copy(openingBubbles = chatOpening().toMutableList().apply { set(i, get(i).copy(content = text)) })
            i == 0 -> copy(greeting = text)
            else -> copy(alternateGreetings = alternateGreetings.toMutableList().apply { set(i - 1, text) })
        }
    }
}

internal fun Character.removeWritingDraft(group: String, index: Int) = copy(writingDrafts = buildMap {
    for ((key, draft) in writingDrafts) {
        val i = key.removePrefix("$group:").toIntOrNull()
        when {
            i == null || i < index -> put(key, draft)
            i > index -> put("$group:${i - 1}", draft)
        }
    }
})

internal enum class ReplaceScope(val label: String) { CARD("角色卡"), BOOK("世界书"), REGEX("正则"), ALL("全卡") }

internal fun Set<ReplaceScope>.toggleScope(scope: ReplaceScope): Set<ReplaceScope> = when {
    scope in this -> this - scope
    scope == ReplaceScope.ALL -> setOf(scope)
    else -> this - ReplaceScope.ALL + scope
}

internal fun Character.replaceCardText(find: String, replacement: String, scopes: Set<ReplaceScope> = setOf(ReplaceScope.ALL)): Character {
    require(find.isNotEmpty())
    fun sub(s: String) = s.replace(find, replacement)
    fun fields(obj: JsonObject, vararg keys: String) = JsonObject(obj.mapValues { (key, value) ->
        when {
            key !in keys -> value
            value is JsonPrimitive && value.isString -> JsonPrimitive(sub(value.content))
            value is JsonArray -> JsonArray(value.map { if (it is JsonPrimitive && it.isString) JsonPrimitive(sub(it.content)) else it })
            else -> value
        }
    })
    fun entry(item: JsonElement) = if (item is JsonObject) fields(item, "name","comment","content","keys","key","secondary_keys","keysecondary") else item
    fun updatedBook(): JsonObject {
        val entries = when (val raw = book["entries"]) {
            is JsonArray -> JsonArray(raw.map(::entry))
            is JsonObject -> JsonObject(raw.mapValues { entry(it.value) })
            else -> raw
        }
        var updatedBook = fields(book, "name", "description")
        if (entries != null) updatedBook = updatedBook.changed("entries" to entries)
        return updatedBook
    }
    fun selected(scope: ReplaceScope) = scope in scopes || ReplaceScope.ALL in scopes
    val scoped = copy(
        book = if (selected(ReplaceScope.BOOK)) updatedBook() else book,
        regexScripts = if (selected(ReplaceScope.REGEX)) regexScripts.map { fields(it, "scriptName", "findRegex", "replaceString", "trimStrings") } else regexScripts
    )
    if (!selected(ReplaceScope.CARD)) return scoped
    val ext = cardData["extensions"] as? JsonObject
    val note = ext?.get("depth_prompt") as? JsonObject
    val data = if (ext != null && note != null) cardData.changed("extensions" to ext.changed("depth_prompt" to fields(note, "prompt"))) else cardData
    return scoped.copy(name = sub(name), description = sub(description), personality = sub(personality), scenario = sub(scenario),
        greeting = sub(greeting), alternateGreetings = alternateGreetings.map(::sub), examples = sub(examples),
        chatBackground = sub(chatBackground), openingBubbles = openingBubbles?.map { it.copy(content = sub(it.content)) },
        systemPrompt = sub(systemPrompt), postHistoryInstructions = sub(postHistoryInstructions), outputFormat = sub(outputFormat),
        creatorNotes = sub(creatorNotes), creator = sub(creator), characterVersion = sub(characterVersion), tags = tags.map(::sub),
        cardData = data, writingDrafts = writingDrafts.mapValues { sub(it.value) })
}
