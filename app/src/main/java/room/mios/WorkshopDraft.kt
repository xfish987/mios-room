package room.mios

import kotlinx.serialization.json.*

class WorkshopDraft private constructor(private val id: String, private val patch: JsonObject) {
    val summary: String get() = patch.keys.joinToString("、") { labels.getValue(it) }

    fun applyTo(character: Character): Character {
        require(id == character.id)
        fun rows(key: String, fallback: List<JsonObject>) = patch[key]?.jsonArray?.map { it.jsonObject } ?: fallback
        val extra = patch["library"]?.jsonObject
        val extensions = character.cardData["extensions"]?.jsonObject ?: JsonObject(emptyMap())
        val data = if (extra == null) character.cardData else JsonObject(character.cardData +
            ("extensions" to JsonObject(extensions + ("mios_workshop" to extra))))
        val updated = character.copy(book = patch["book"]?.jsonObject ?: character.book,
            regexScripts = rows("regex", character.regexScripts), tavernHelperScripts = rows("scripts", character.tavernHelperScripts), cardData = data)
        return updated.copy(cardData = CharacterCards.cardData(updated))
    }

    companion object {
        private val labels = mapOf("book" to "主世界书", "regex" to "角色正则", "scripts" to "角色脚本", "library" to "附加世界书与绑定")
        fun scripts(id: String, rows: List<JsonObject>) = WorkshopDraft(id, buildJsonObject { put("scripts", JsonArray(rows)) })

        fun parse(raw: String, expected: String): WorkshopDraft {
            val json = codec.parseToJsonElement(raw).jsonObject
            require(json.getValue("characterId").jsonPrimitive.content == expected)
            val patch = json.getValue("patch").jsonObject
            require(patch.isNotEmpty() && labels.keys.containsAll(patch.keys))
            for (key in listOf("regex", "scripts")) patch[key]?.let { require(it.jsonArray.all { row -> row is JsonObject }) }
            patch["book"]?.let { require(it.jsonObject["entries"] is JsonObject || it.jsonObject["entries"] is JsonArray) }
            patch["library"]?.jsonObject?.let { library ->
                val books = library.getValue("books").jsonObject
                require(books.values.all { it.jsonObject["entries"] is JsonObject })
                require(library.getValue("additional").jsonArray.all { it.jsonPrimitive.content in books })
            }
            return WorkshopDraft(expected, patch)
        }
    }
}
