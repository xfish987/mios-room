package room.mios

import kotlinx.serialization.json.*
import java.util.regex.Pattern

private val displayToken = Regex("""\{\{\s*(user|char|persona|personality|scenario|description)\s*\}\}""", RegexOption.IGNORE_CASE)
internal fun displayNames(text: String, character: Character, persona: Persona?): String = displayToken.replace(text) {
    when (it.groupValues[1].lowercase()) {
        "user" -> persona?.name ?: "我"
        "char" -> character.name
        "persona" -> persona?.description.orEmpty()
        "personality" -> character.personality
        "scenario" -> character.scenario
        else -> character.description
    }
}

class TavernMacros(private val values: Map<String, String>, private val variables: MutableMap<String, String> = mutableMapOf()) {
    fun expand(input: String, level: Int = 0): String {
        require(level < 30) { "宏嵌套过深" }
        val out = StringBuilder(); var at = 0
        while (at < input.length) {
            val start = input.indexOf("{{", at)
            if (start < 0) { out.append(input.substring(at)); break }
            out.append(input.substring(at, start)); var end = start + 2; var depth = 1
            while (end < input.length - 1 && depth > 0) {
                when (input.substring(end, end + 2)) { "{{" -> { depth++; end += 2 }; "}}" -> { depth--; if (depth > 0) end += 2 }; else -> end++ }
            }
            if (depth != 0) { out.append(input.substring(start)); break }
            val raw = input.substring(start + 2, end).trim()
            val args = raw.split("::", limit = 3)
            val command = args[0].trim().lowercase()
            val replacement = when {
                command.startsWith("//") -> ""
                command in listOf("setvar", "addvar", "setglobalvar", "addglobalvar") && args.size >= 2 -> {
                    val key = args[1].trim(); val value = expand(args.getOrElse(2) { "" }, level + 1)
                    variables[key] = if (command.startsWith("add")) variables[key].orEmpty() + value else value; ""
                }
                command in listOf("getvar", "getglobalvar") -> variables[args.getOrElse(1) { "" }.trim()].orEmpty()
                command == "random" || command == "pick" -> raw.substringAfter("::", "").split("::").randomOrNull().orEmpty()
                command == "trim" -> ""
                command == "压缩相邻消息" -> ""
                command == "newline" -> "\n"
                values.containsKey(command) -> values[command].orEmpty()
                else -> "{{" + raw + "}}"
            }
            out.append(replacement); at = end + 2
        }
        return out.toString()
    }
}

object TavernRegex {
    private val patterns = object : LinkedHashMap<String, Pair<Pattern, Boolean>>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Pattern, Boolean>>?) = size > 128
    }
    fun pattern(rule: JsonObject): Pair<Pattern, Boolean> {
        val source = rule.str("findRegex")
        synchronized(patterns) { patterns[source]?.let { return it } }
        require(source.isNotBlank()) { "正则不能为空" }
        val end = if (source.startsWith('/')) source.lastIndexOf('/') else -1
        val flags = if (end > 0) source.substring(end + 1) else ""
        require(flags.all { it in "gimsu" }) { "不支持的正则标记：$flags" }
        val body = if (end > 0) source.substring(1, end) else source
        val options = (if ('i' in flags) Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE else 0) or (if ('m' in flags) Pattern.MULTILINE else 0) or (if ('s' in flags) Pattern.DOTALL else 0)
        val compiled = Pattern.compile(body, options) to ('g' in flags)
        synchronized(patterns) { patterns[source] = compiled }
        return compiled
    }
    fun error(rule: JsonObject): String? = runCatching { pattern(rule) }.exceptionOrNull()?.let { "正则无法编译，请修改表达式" }
    fun apply(text: String, scripts: List<JsonObject>, placement: Int, display: Boolean, depth: Int = 0, edited: Boolean = false, macros: TavernMacros? = null): String {
        var result = text
        for (original in scripts) {
            val placements = when (val p = original["placement"]) { is JsonArray -> p.mapNotNull { (it as? JsonPrimitive)?.intOrNull }; is JsonPrimitive -> listOfNotNull(p.intOrNull); else -> emptyList() }
            if (original.bool("disabled") || placement !in placements || (edited && !original.bool("runOnEdit"))) continue
            val markdown = original.bool("markdownOnly"); val prompt = original.bool("promptOnly")
            if ((markdown || prompt) && if (display) !markdown else !prompt) continue
            val min = (original["minDepth"] as? JsonPrimitive)?.intOrNull
            val max = (original["maxDepth"] as? JsonPrimitive)?.intOrNull
            if ((min != null && depth < min) || (max != null && depth > max)) continue
            var rule = original
            if (rule.num("substituteRegex") > 0 && macros != null) {
                val pattern = Regex("\\{\\{(?:char|user)\\}\\}").replace(rule.str("findRegex")) { m -> val v = macros.expand(m.value); if (rule.num("substituteRegex") == 2) Pattern.quote(v) else v }
                rule = rule.changed("findRegex" to JsonPrimitive(pattern))
            }
            val (pattern, global) = try { pattern(rule) } catch (_: Exception) { continue }
            val matcher = pattern.matcher(result); val out = StringBuilder(); var at = 0
            while (matcher.find()) {
                out.append(result.substring(at, matcher.start()))
                fun trim(value: String): String { var v = value; val trims = rule["trimStrings"]; val strings = if (trims is JsonArray) trims.map { it.jsonPrimitive.content } else rule.str("trimStrings").split('\n'); strings.filter { it.isNotEmpty() }.forEach { v = v.replace(it, "") }; return v }
                val template = rule.str("replaceString")
                val replaced = Regex("\\$\\$|\\$&|\\$[0-9]{1,2}|\\{\\{match\\}\\}").replace(template) { match -> when (match.value) { "$$" -> "$"; "$&", "{{match}}" -> trim(matcher.group()); else -> match.value.drop(1).toIntOrNull()?.takeIf { it <= matcher.groupCount() }?.let { trim(matcher.group(it).orEmpty()) } ?: match.value } }
                out.append(macros?.expand(replaced) ?: replaced); at = matcher.end()
                if (!global) break
            }
            out.append(result.substring(at)); result = out.toString()
        }
        return result
    }
    fun nativeText(text: String): String = text.replace(Regex("```(?:html)?\\s*", RegexOption.IGNORE_CASE), "").replace(Regex("<(script|style)[^>]*>[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE), "").replace(Regex("<[^>]+>"), " ").replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").replace(Regex("[ \\t]{2,}"), " ").trim()
}

object WorldInfo {
    private fun extensions(entry: JsonObject) = entry["extensions"] as? JsonObject ?: JsonObject(emptyMap())
    fun position(entry: JsonObject): String = when (val pos = extensions(entry).str("position", entry.str("position", "before_char"))) {
        "0" -> "before_char"
        "1" -> "after_char"
        "4" -> "at_depth"
        else -> pos
    }
    fun depth(entry: JsonObject) = extensions(entry).num("depth", entry.num("depth", 4)).coerceAtLeast(0)
    fun role(entry: JsonObject) = when (extensions(entry).str("role", entry.str("role"))) {
        "1", "user" -> "user"
        "2", "assistant" -> "assistant"
        else -> "system"
    }
    fun withPlacement(entry: JsonObject, position: String, depth: Int, role: String): JsonObject {
        val code = when (position) { "after_char" -> 1; "at_depth" -> 4; else -> 0 }
        val roleCode = listOf("system", "user", "assistant").indexOf(role)
        return entry.changed("position" to JsonPrimitive(if (code == 1) "after_char" else "before_char"),
            "extensions" to extensions(entry).changed("position" to JsonPrimitive(code),
                "depth" to JsonPrimitive(depth), "role" to JsonPrimitive(roleCode)))
    }
    fun entries(book: JsonObject) = when (val entries = book["entries"]) { is JsonArray -> entries.map { it.jsonObject }; is JsonObject -> entries.values.map { it.jsonObject }; else -> emptyList() }
    fun activated(c: Character, story: Story) = activated(c.book, story)
    fun activated(book: JsonObject, story: Story): List<JsonObject> {
        val entries = entries(book).filter { it.bool("enabled", !it.bool("disable")) }.sortedBy { it.num("insertion_order", it.num("order", 100)) }
        val depth = book.num("scan_depth", 2).coerceIn(1, 100)
        var haystack = story.messages.takeLast(depth).joinToString("\n") { it.text }
        val selected = linkedMapOf<Int, JsonObject>()
        repeat(if (book.bool("recursive_scanning")) entries.size.coerceAtMost(20) else 1) {
            entries.forEachIndexed { index, e ->
                if (index in selected) return@forEachIndexed
                val ext = e["extensions"] as? JsonObject ?: JsonObject(emptyMap())
                fun matches(key: String): Boolean = if (e.bool("use_regex")) runCatching { TavernRegex.pattern(buildJsonObject { put("findRegex", key) }).first.matcher(haystack).find() }.getOrDefault(false) else haystack.contains(key, ignoreCase = !e.bool("case_sensitive", ext.bool("case_sensitive")))
                val keys = e.strings("keys").ifEmpty { e.strings("key") }
                val second = e.strings("secondary_keys").ifEmpty { e.strings("keysecondary") }
                val primary = keys.any(::matches)
                val secondary = second.count(::matches)
                val selective = !e.bool("selective") || second.isEmpty() || when (ext.num("selectiveLogic", e.num("selectiveLogic"))) { 1 -> secondary < second.size; 2 -> secondary == 0; 3 -> secondary == second.size; else -> secondary > 0 }
                if (e.bool("constant") || (primary && selective)) selected[index] = e
            }
            haystack += "\n" + selected.values.joinToString("\n") { it.str("content") }
        }
        var size = 0
        return selected.values.filter { size += it.str("content").length; size <= book.num("token_budget", 2048).coerceAtLeast(1) * 4 }
    }
}
