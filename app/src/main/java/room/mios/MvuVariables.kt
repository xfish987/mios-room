package room.mios

import kotlinx.serialization.json.*

/**
 * Minimal MVU (Magical Variable Update) reader: cards persist their state as JSON Patch operations
 * inside `<UpdateVariable><JSONPatch>[...]</JSONPatch></UpdateVariable>`. The UI panels read the
 * aggregated `stat_data`, so the app keeps the same shape without executing remote Tavern Helper code.
 */
object MvuVariables {
    private val updateBlock = Regex("<(?:update|updatevariable)>([\\s\\S]*?)</(?:update|updatevariable)>", RegexOption.IGNORE_CASE)
    private val patchBlock = Regex("<JSONPatch>([\\s\\S]*?)</JSONPatch>", RegexOption.IGNORE_CASE)

    fun patches(text: String): List<JsonArray> = updateBlock.findAll(text).mapNotNull { block ->
        val body = patchBlock.find(block.groupValues[1])?.groupValues?.get(1) ?: block.groupValues[1]
        parseArray(body)
    }.toList()

    /** Apply every update block in one message, in order. Invalid blocks are skipped. */
    fun merge(current: JsonObject, text: String): JsonObject = patches(text).fold(current) { data, patch -> apply(data, patch) }

    /** The variables shown to a card panel: persisted edits win; otherwise rebuild from the history once. */
    fun resolved(story: Story): JsonObject {
        if (story.variables.isNotEmpty()) return story.variables
        return story.messages.filter { it.role == "assistant" }.fold(JsonObject(emptyMap())) { data, message -> merge(data, message.text) }
    }

    fun apply(root: JsonObject, patch: JsonArray): JsonObject {
        var data: JsonElement = root
        patch.forEach { element ->
            val op = (element as? JsonObject) ?: return@forEach
            val path = op.str("path")
            val tokens = tokens(path)
            data = when (op.str("op").lowercase()) {
                "replace", "add", "insert" -> setAt(data, tokens, op["value"] ?: JsonNull, append = op.str("op").equals("insert", true))
                "remove" -> removeAt(data, tokens)
                "move" -> {
                    val from = tokens(op.str("from"))
                    val value = getAt(data, from) ?: return@forEach
                    setAt(removeAt(data, from), tokens, value, append = false)
                }
                "delta" -> {
                    val old = (getAt(data, tokens) as? JsonPrimitive)?.let { if (it.isString) null else it.contentOrNull?.toDoubleOrNull() } ?: 0.0
                    val delta = (op["value"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull() ?: 0.0
                    val sum = old + delta
                    setAt(data, tokens, JsonPrimitive(if (sum % 1.0 == 0.0) sum.toLong() else sum), append = false)
                }
                else -> data
            }
        }
        return data as? JsonObject ?: root
    }

    private fun parseArray(raw: String): JsonArray? {
        val text = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        return runCatching { codec.parseToJsonElement(text).jsonArray }.getOrNull()
            ?: Regex("\\[[\\s\\S]*]").find(text)?.value?.let { runCatching { codec.parseToJsonElement(it).jsonArray }.getOrNull() }
    }

    private fun tokens(path: String): List<String> = path.trim().split('/').drop(1).map { it.replace("~1", "/").replace("~0", "~") }

    private fun getAt(element: JsonElement, tokens: List<String>): JsonElement? {
        var current: JsonElement = element
        tokens.forEach { token ->
            current = when (val value = current) {
                is JsonObject -> value[token] ?: return null
                is JsonArray -> value.getOrNull(token.toIntOrNull() ?: return null) ?: return null
                else -> return null
            }
        }
        return current
    }

    private fun setAt(element: JsonElement, tokens: List<String>, value: JsonElement, append: Boolean): JsonElement {
        if (tokens.isEmpty()) return value
        val token = tokens.first()
        val rest = tokens.drop(1)
        return when (val current = element) {
            is JsonArray -> {
                val list = current.toMutableList()
                if (token == "-") list.add(if (rest.isEmpty()) value else setAt(JsonObject(emptyMap()), rest, value, append))
                else {
                    val index = token.toIntOrNull() ?: return current
                    val at = index.coerceIn(0, list.size)
                    val child = list.getOrNull(at) ?: JsonObject(emptyMap())
                    val next = if (rest.isEmpty()) value else setAt(child, rest, value, append)
                    if (at == list.size) list.add(next) else list[at] = next
                }
                JsonArray(list)
            }
            is JsonObject -> {
                val wantsArray = rest.isNotEmpty() && (rest.first() == "-" || rest.first().toIntOrNull() != null)
                val child = current[token] ?: if (wantsArray) JsonArray(emptyList()) else JsonObject(emptyMap())
                JsonObject(current.toMutableMap().apply { put(token, if (rest.isEmpty()) value else setAt(child, rest, value, append)) })
            }
            else -> {
                val wantsArray = rest.isNotEmpty() && (rest.first() == "-" || rest.first().toIntOrNull() != null)
                val child = if (wantsArray) JsonArray(emptyList()) else JsonObject(emptyMap())
                JsonObject(mapOf(token to if (rest.isEmpty()) value else setAt(child, rest, value, append)))
            }
        }
    }

    private fun removeAt(element: JsonElement, tokens: List<String>): JsonElement {
        if (tokens.isEmpty()) return JsonNull
        val token = tokens.first()
        val rest = tokens.drop(1)
        return when (val current = element) {
            is JsonObject -> if (rest.isEmpty()) JsonObject(current.filterKeys { it != token }) else current[token]?.let { child -> JsonObject(current.toMutableMap().apply { put(token, removeAt(child, rest)) }) } ?: current
            is JsonArray -> {
                val index = token.toIntOrNull() ?: return current
                if (index !in current.indices) return current
                val list = current.toMutableList()
                if (rest.isEmpty()) list.removeAt(index) else list[index] = removeAt(list[index], rest)
                JsonArray(list)
            }
            else -> current
        }
    }
}
