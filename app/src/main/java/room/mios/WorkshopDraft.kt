package room.mios

import kotlinx.serialization.json.*

internal enum class ReplyPreference(val label: String, val instruction: String) {
    Affection("显示好感度状态", "在每次回复末尾用一行显示关系状态，例如「好感度：逐渐信任」。根据本轮互动延续或调整，平淡交流时保持原状态。"),
    MyTurn("不抢话", "只写角色自己的话和动作，把我的台词和决定留给我。"),
    InCharacter("回归人设扮演", "依据角色卡的性格、经历和说话习惯回应，用角色自己的口吻接续当前场景。"),
    Progress("加强主动性", "让角色主动提出话题、采取行动或给出线索，把下一步决定留给我。"),
    Short("回复短一点", "每次用一小段话回应，先说眼下最重要的事。"),
    Dialogue("多说话，少旁白", "主要用角色对白来回应，动作和环境只简短交代。"),
    Comfort("先听我说", "当我倾诉时，先回应我的感受，等我开口求助再给建议。")
}

internal data class WorkshopOption(val id: String, val label: String, val instruction: String)

internal fun Character.workshopOptions(): List<WorkshopOption> {
    val stored = authorDepthNote["mio_workshop_options"] as? JsonArray
    return stored?.filterIsInstance<JsonObject>()?.map { WorkshopOption(it.str("id"), it.str("label"), it.str("instruction")) }
        ?: ReplyPreference.entries.map { WorkshopOption(it.name, it.label, it.instruction) }
}

class WorkshopDraft private constructor(private val id: String, private val patch: JsonObject) {
    val summary: String get() = patch.keys.joinToString("、") { if (it == "authorNote") "作者注释" else labels.getValue(it) }

    fun applyTo(character: Character): Character {
        require(id == character.id)
        fun rows(key: String, fallback: List<JsonObject>) = patch[key]?.jsonArray?.map { it.jsonObject } ?: fallback
        val extra = patch["library"]?.jsonObject
        val extensions = character.cardData["extensions"]?.jsonObject ?: JsonObject(emptyMap())
        val data = if (extra == null) character.cardData else JsonObject(character.cardData +
            ("extensions" to JsonObject(extensions + ("mios_workshop" to extra))))
        val note = patch["authorNote"] as? JsonObject
        val cardData = if (note == null) data else data.changed("extensions" to ((data["extensions"] as? JsonObject) ?: JsonObject(emptyMap())).changed("depth_prompt" to note))
        val updated = character.copy(book = patch["book"]?.jsonObject ?: character.book,
            regexScripts = rows("regex", character.regexScripts), tavernHelperScripts = rows("scripts", character.tavernHelperScripts), cardData = cardData)
        return updated.copy(cardData = CharacterCards.cardData(updated))
    }

    companion object {
        fun reminder(card: Character, text: String) = WorkshopDraft(card.id, buildJsonObject {
            put("authorNote", card.authorDepthNote.changed("prompt" to JsonPrimitive(text.trim())))
        })
        internal fun preferences(card: Character, choices: List<String>, options: List<WorkshopOption>) = WorkshopDraft(card.id, buildJsonObject {
            put("authorNote", card.authorDepthNote.changed("mio_reply_preferences" to JsonArray(choices.map(::JsonPrimitive)),
                "mio_workshop_options" to JsonArray(options.map { option -> buildJsonObject {
                    put("id", option.id); put("label", option.label); put("instruction", option.instruction)
                } })))
        })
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
