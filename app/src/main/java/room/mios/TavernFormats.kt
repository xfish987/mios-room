package room.mios

import kotlinx.serialization.json.*
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.Base64
import java.util.zip.CRC32

fun JsonObject.str(key: String, fallback: String = "") = (get(key) as? JsonPrimitive)?.contentOrNull ?: fallback
fun JsonObject.bool(key: String, fallback: Boolean = false) = (get(key) as? JsonPrimitive)?.booleanOrNull ?: fallback
fun JsonObject.num(key: String, fallback: Int = 0) = (get(key) as? JsonPrimitive)?.intOrNull ?: fallback
fun JsonObject.strings(key: String) = (get(key) as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList()
fun JsonObject.changed(vararg values: Pair<String, JsonElement>) = JsonObject(toMutableMap().apply { putAll(values) })

object CharacterCards {
    fun read(bytes: ByteArray): Character {
        require(bytes.size <= 20_000_000) { "角色卡超过 20 MB" }
        val png = bytes.take(8).toByteArray().contentEquals(signature)
        val root = codec.parseToJsonElement(if (png) extract(bytes) else bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")).jsonObject
        require(root.str("spec") in listOf("", "chara_card_v2", "chara_card_v3")) { "不支持的角色卡规格" }
        val d = (root["data"] as? JsonObject) ?: root
        require(d.str("name").isNotBlank()) { "角色卡缺少 name" }
        return Character(name = d.str("name"), description = d.str("description"), personality = d.str("personality"), scenario = d.str("scenario"), greeting = d.str("first_mes"), examples = d.str("mes_example"),
            systemPrompt = d.str("system_prompt"), postHistoryInstructions = d.str("post_history_instructions"), creatorNotes = d.str("creator_notes"), creator = d.str("creator"), characterVersion = d.str("character_version"), tags = d.strings("tags"), alternateGreetings = d.strings("alternate_greetings"), book = d["character_book"] as? JsonObject ?: JsonObject(emptyMap()),
            regexScripts = ((d["extensions"] as? JsonObject)?.get("regex_scripts") as? JsonArray)?.map { val r = it.jsonObject; if (r.str("id").isBlank()) r.changed("id" to JsonPrimitive(newId())) else r } ?: emptyList(),
            tavernHelperScripts = (((d["extensions"] as? JsonObject)?.get("tavern_helper") as? JsonObject)?.get("scripts") as? JsonArray)?.filterIsInstance<JsonObject>() ?: emptyList(),
            outputFormat = (d["extensions"] as? JsonObject)?.str("output_format").orEmpty(),
            cardData = d, avatarPng = if (png) Base64.getEncoder().encodeToString(stripCardChunks(bytes)) else (d["extensions"] as? JsonObject)?.str("mio_cover_base64").orEmpty(),
            openingBubbles = ((d["extensions"] as? JsonObject)?.get("mio_opening_bubbles") as? JsonArray)?.let { codec.decodeFromJsonElement<List<ChatTurn>>(it) }?.filter { it.role in listOf("assistant", "user") },
            chatBackground = (d["extensions"] as? JsonObject)?.str("mio_chat_background").orEmpty(),
            chatCharacter = (d["extensions"] as? JsonObject)?.bool("mio_chat_character") ?: false)
    }
    fun cardData(c: Character): JsonObject {
        val extensions = (c.cardData["extensions"] as? JsonObject ?: JsonObject(emptyMap())).changed("mio_opening_bubbles" to codec.encodeToJsonElement(c.openingBubbles), "regex_scripts" to JsonArray(c.regexScripts), "output_format" to JsonPrimitive(c.outputFormat), "mio_chat_background" to JsonPrimitive(c.chatBackground), "mio_chat_character" to JsonPrimitive(c.chatCharacter))
        val helper = ((c.cardData["extensions"] as? JsonObject)?.get("tavern_helper") as? JsonObject ?: JsonObject(emptyMap())).changed("scripts" to JsonArray(c.tavernHelperScripts))
        val data = c.cardData.changed("name" to JsonPrimitive(c.name), "description" to JsonPrimitive(c.description), "personality" to JsonPrimitive(c.personality), "scenario" to JsonPrimitive(c.scenario), "first_mes" to JsonPrimitive(c.greeting), "mes_example" to JsonPrimitive(c.examples), "system_prompt" to JsonPrimitive(c.systemPrompt), "post_history_instructions" to JsonPrimitive(c.postHistoryInstructions), "creator_notes" to JsonPrimitive(c.creatorNotes), "creator" to JsonPrimitive(c.creator), "character_version" to JsonPrimitive(c.characterVersion), "tags" to JsonArray(c.tags.map(::JsonPrimitive)), "alternate_greetings" to JsonArray(c.alternateGreetings.map(::JsonPrimitive)), "character_book" to c.book, "extensions" to extensions.changed("tavern_helper" to helper))
        return data
    }
    fun json(c: Character, includeCover: Boolean = true): String {
        val original = cardData(c)
        val extensions = original.getValue("extensions").jsonObject.toMutableMap()
        extensions.remove("mio_cover_base64")
        if (includeCover && c.avatarPng.isNotEmpty()) extensions["mio_cover_base64"] = JsonPrimitive(c.avatarPng)
        val data = original.changed("extensions" to JsonObject(extensions))
        return buildJsonObject { put("spec", "chara_card_v3"); put("spec_version", "3.0"); put("data", data) }.toString()
    }
    private val signature = byteArrayOf(-119,80,78,71,13,10,26,10)
    private fun chunks(bytes: ByteArray): List<Pair<String, ByteArray>> {
        require(bytes.take(8).toByteArray().contentEquals(signature)) { "无效 PNG" }
        var at = 8
        val result = mutableListOf<Pair<String, ByteArray>>()
        while (at + 12 <= bytes.size) {
            val size = ByteBuffer.wrap(bytes, at, 4).int
            require(size >= 0 && size.toLong() + at + 12 <= bytes.size) { "PNG 数据损坏" }
            val type = bytes.copyOfRange(at + 4, at + 8).toString(Charsets.ISO_8859_1)
            val payload = bytes.copyOfRange(at + 8, at + 8 + size)
            val crc = CRC32().apply { update(type.toByteArray(Charsets.ISO_8859_1)); update(payload) }.value.toInt()
            require(crc == ByteBuffer.wrap(bytes, at + 8 + size, 4).int) { "PNG 校验失败" }
            result += type to payload; at += size + 12
            if (type == "IEND") break
        }
        require(result.firstOrNull()?.first == "IHDR" && result.lastOrNull()?.first == "IEND") { "不完整 PNG" }
        return result
    }
    private fun extract(bytes: ByteArray): String {
        val text = chunks(bytes).filter { it.first == "tEXt" }.associate { val zero = it.second.indexOf(0); require(zero > 0); it.second.copyOfRange(0, zero).toString(Charsets.ISO_8859_1) to it.second.copyOfRange(zero + 1, it.second.size).toString(Charsets.ISO_8859_1) }
        return Base64.getDecoder().decode(text["ccv3"] ?: text["chara"] ?: error("PNG 未包含 ccv3 / chara 角色卡")).toString(Charsets.UTF_8)
    }
    private fun chunk(type: String, bytes: ByteArray): ByteArray {
        val name = type.toByteArray(Charsets.ISO_8859_1)
        val crc = CRC32().apply { update(name); update(bytes) }.value.toInt()
        return ByteBuffer.allocate(bytes.size + 12).putInt(bytes.size).put(name).put(bytes).putInt(crc).array()
    }
    private fun isCard(type: String, bytes: ByteArray) = type == "tEXt" && (bytes.toString(Charsets.ISO_8859_1).startsWith("chara\u0000") || bytes.toString(Charsets.ISO_8859_1).startsWith("ccv3\u0000"))
    fun stripCardChunks(bytes: ByteArray): ByteArray = ByteArrayOutputStream().apply { write(signature); chunks(bytes).filterNot { isCard(it.first, it.second) }.forEach { write(chunk(it.first, it.second)) } }.toByteArray()
    fun png(c: Character, fallback: ByteArray): ByteArray {
        val base = if (c.avatarPng.isBlank()) fallback else Base64.getDecoder().decode(c.avatarPng)
        val root = codec.parseToJsonElement(json(c, includeCover = false)).jsonObject
        val v2 = root.changed("spec" to JsonPrimitive("chara_card_v2"), "spec_version" to JsonPrimitive("2.0"))
        return ByteArrayOutputStream().apply {
            write(signature)
            chunks(base).filterNot { isCard(it.first, it.second) }.forEach { (type, data) ->
                if (type == "IEND") {
                    write(chunk("tEXt", ("chara\u0000" + Base64.getEncoder().encodeToString(v2.toString().toByteArray(Charsets.UTF_8))).toByteArray(Charsets.ISO_8859_1)))
                    write(chunk("tEXt", ("ccv3\u0000" + Base64.getEncoder().encodeToString(root.toString().toByteArray(Charsets.UTF_8))).toByteArray(Charsets.ISO_8859_1)))
                }
                write(chunk(type, data))
            }
        }.toByteArray()
    }
}

object TavernPresets {
    const val MAX_CHARS = 32_000_000

    fun portable(preset: Preset, choices: Map<String, Boolean>): String {
        val entries = preset.entries.map { entry ->
            if (PromptEngine.isOption(entry)) entry.copy(enabled = choices[entry.id] ?: entry.enabled) else entry
        }
        return codec.encodeToString(Preset.serializer(), preset.copy(entries = entries)).also {
            require(it.length <= MAX_CHARS) { "预设文件过大" }
        }
    }

    fun read(raw: String, name: String = "导入的预设"): Preset {
        require(raw.length <= MAX_CHARS) { "预设文件过大" }
        val root = codec.parseToJsonElement(raw.removePrefix("\uFEFF")).jsonObject
        if (root["entries"] != null) return codec.decodeFromString<Preset>(raw)
        val prompts = root["prompts"]?.jsonArray ?: error("未找到 prompts")
        require(prompts.size <= 1000)
        val entries = prompts.map { item -> val p = item.jsonObject
            PromptEntry(id = p.str("identifier").ifBlank { newId() }, name = p.str("name", "提示词"), content = p.str("content"), role = p.str("role", "system"), enabled = p.bool("enabled", true), marker = p.bool("marker"), optionName = p.str("optionName"), group = p.str("optionGroup"), exclusive = p.bool("optionExclusive"), depth = if (p.num("injection_position") == 1) p.num("injection_depth", 4) else -1, order = p.num("injection_order", 100), extra = p)
        }
        require(entries.map { it.id }.distinct().size == entries.size) { "重复提示词 ID" }
        val groups = root["prompt_order"] as? JsonArray
        val order = (groups?.firstOrNull { it.jsonObject.num("character_id") == 100001 } ?: groups?.firstOrNull())?.jsonObject?.get("order") as? JsonArray
        val byId = entries.associateBy { it.id }
        var sorted = if (order == null) entries else order.mapNotNull { o -> byId[o.jsonObject.str("identifier")]?.copy(enabled = o.jsonObject.bool("enabled", true)) } + entries.filter { e -> order.none { it.jsonObject.str("identifier") == e.id } }.map { it.copy(enabled = false) }
        require(sorted.map { it.id }.distinct().size == sorted.size)
        var group = ""; var exclusive = false
        sorted = sorted.map { e ->
            if (e.name.contains("===")) { group = e.name.replace("=", "").trim(); exclusive = group.contains("选一") || group.contains("選一") || group.contains("人称") || group.contains("人稱") || group.contains("角色设定") || group.contains("字数"); e }
            else if (e.extra.bool("optionHidden")) e.copy(optionName = "", exclusive = false)
            else if (!e.marker && group.isNotBlank() && !group.contains("固定") && e.content.isNotBlank()) e.copy(optionName = e.optionName.ifBlank { e.name }, group = e.group.ifBlank { group }, exclusive = e.exclusive || (exclusive && !e.content.contains("{{addvar::")))
            else e
        }
        val assignments = sorted.filter { it.optionName.isNotBlank() }.mapNotNull { e -> Regex("\\{\\{setvar::([^:{}]+)::").find(e.content)?.groupValues?.get(1)?.let { e.id to it } }.toMap()
        sorted = sorted.map { e ->
            val variable = assignments[e.id]
            if (variable != null && !e.content.contains("{{addvar::") && sorted.count { other -> other.group == e.group && assignments[other.id] == variable } > 1) {
                val peers = sorted.filter { it.group == e.group && assignments[it.id] == variable }
                val suffix = if (sorted.filter { it.group == e.group }.mapNotNull { assignments[it.id] }.distinct().size > 1) " · " + when (variable) { "rong_var_qianghua" -> "抢话"; "rong_var_zhuanshu" -> "转述"; "rong_var_thinking_mode", "rong_var_thinking_flag" -> "思考"; else -> peers.first().name } else ""
                e.copy(group = e.group + suffix, exclusive = true)
            }
            else e
        }
        val regex = (root["extensions"] as? JsonObject)?.get("regex_scripts") as? JsonArray
        return Preset(name = root.str("name", name), entries = sorted, regexScripts = regex?.map { val r = it.jsonObject; if (r.str("id").isBlank()) r.changed("id" to JsonPrimitive(newId())) else r } ?: emptyList(), source = root)
    }
    fun json(p: Preset): String {
        val prompts = p.entries.map { e -> e.extra.changed("identifier" to JsonPrimitive(e.id), "name" to JsonPrimitive(e.name), "content" to JsonPrimitive(e.content), "role" to JsonPrimitive(e.role), "enabled" to JsonPrimitive(e.enabled), "marker" to JsonPrimitive(e.marker), "injection_position" to JsonPrimitive(if (e.depth >= 0) 1 else 0), "injection_depth" to JsonPrimitive(e.depth.coerceAtLeast(0)), "injection_order" to JsonPrimitive(e.order), "optionName" to JsonPrimitive(e.optionName), "optionGroup" to JsonPrimitive(e.group), "optionExclusive" to JsonPrimitive(e.exclusive)) }
        val order = buildJsonObject { put("character_id", 100001); put("order", JsonArray(p.entries.map { buildJsonObject { put("identifier", it.id); put("enabled", it.enabled) } })) }
        val extensions = (p.source["extensions"] as? JsonObject ?: JsonObject(emptyMap())).changed("regex_scripts" to JsonArray(p.regexScripts))
        return p.source.changed("name" to JsonPrimitive(p.name), "prompts" to JsonArray(prompts), "prompt_order" to JsonArray(listOf(order)), "extensions" to extensions).toString()
    }
}
