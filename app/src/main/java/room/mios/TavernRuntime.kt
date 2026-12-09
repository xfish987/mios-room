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
    private val reasoningBlock = Regex("""(<think>)(.*?)(</think>)""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val captureToken = Regex("""\$(?:[0-9]+|<[^>]+>)|\{\{match\}\}""", RegexOption.IGNORE_CASE)

    private val patterns = object : LinkedHashMap<String, Pair<Pattern, Boolean>>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Pattern, Boolean>>?) = size > 128
    }
    fun pattern(rule: JsonObject): Pair<Pattern, Boolean> {
        val source = rule.str("findRegex")
        synchronized(patterns) { patterns[source]?.let { return it } }
        require(source.isNotBlank()) { "正则不能为空" }
        val end = if (source.startsWith('/')) source.lastIndexOf('/') else -1
        val flags = if (end > 0) source.substring(end + 1) else ""
        require(flags.all { it in "dgimsuy" }) { "不支持的正则标记：$flags" }
        val body = if (end > 0) source.substring(1, end) else source
        val options = (if ('i' in flags) Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE else 0) or (if ('m' in flags) Pattern.MULTILINE else 0) or (if ('s' in flags) Pattern.DOTALL else 0)
        val compiled = Pattern.compile(body, options) to ('g' in flags)
        synchronized(patterns) { patterns[source] = compiled }
        return compiled
    }
    fun error(rule: JsonObject): String? = runCatching { pattern(rule) }.exceptionOrNull()?.let { "正则无法编译，请修改表达式" }
    fun apply(text: String, scripts: List<JsonObject>, placement: Int, display: Boolean, depth: Int? = 0, edited: Boolean = false, macros: TavernMacros? = null): String {
        var result = if (placement == 2 && scripts.any { rule ->
            val locations = rule["placement"]
            (locations as? JsonArray)?.any { (it as? JsonPrimitive)?.intOrNull == 6 } == true || (locations as? JsonPrimitive)?.intOrNull == 6
        }) reasoningBlock.replace(text) { block ->
            block.groupValues[1] + apply(block.groupValues[2], scripts, 6, display, depth, edited, macros) + block.groupValues[3]
        } else text
        for (original in scripts) {
            val placements = when (val p = original["placement"]) { is JsonArray -> p.mapNotNull { (it as? JsonPrimitive)?.intOrNull }; is JsonPrimitive -> listOfNotNull(p.intOrNull); else -> emptyList() }
            if (original.bool("disabled") || placement !in placements) continue
            val markdown = original.bool("markdownOnly"); val prompt = original.bool("promptOnly")
            if (edited && !markdown && !prompt && !original.bool("runOnEdit")) continue
            if ((markdown || prompt) && if (display) !markdown else !prompt) continue
            val min = (original["minDepth"] as? JsonPrimitive)?.intOrNull
            val max = (original["maxDepth"] as? JsonPrimitive)?.intOrNull
            if (depth != null && ((min != null && depth < min) || (max != null && max >= 0 && depth > max))) continue
            var rule = original
            if (rule.num("substituteRegex") > 0 && macros != null) {
                val pattern = Regex("\\{\\{(?:char|user)\\}\\}").replace(rule.str("findRegex")) { m -> val v = macros.expand(m.value); if (rule.num("substituteRegex") == 2) Pattern.quote(v) else v }
                rule = rule.changed("findRegex" to JsonPrimitive(pattern))
            }
            val (pattern, global) = try { pattern(rule) } catch (_: Exception) { continue }
            val matcher = pattern.matcher(result); val out = StringBuilder(); var at = 0
            val source = rule.str("findRegex")
            val sticky = source.startsWith('/') && 'y' in source.substringAfterLast('/')
            val trims = (if (rule["trimStrings"] is JsonArray) rule.strings("trimStrings") else rule.str("trimStrings").lines())
                .map { macros?.expand(it) ?: it }.filter(String::isNotEmpty)
            var nextStart = 0
            while (matcher.find()) {
                if (sticky && matcher.start() != nextStart) break
                nextStart = matcher.end() + if (matcher.start() == matcher.end()) 1 else 0
                out.append(result.substring(at, matcher.start()))
                val replaced = captureToken.replace(rule.str("replaceString")) { token ->
                    val capture = when {
                        token.value.equals("{{match}}", ignoreCase = true) -> matcher.group()
                        token.value.startsWith("$<") -> runCatching { matcher.group(token.value.substring(2, token.value.lastIndex)) }.getOrNull()
                        else -> token.value.drop(1).toIntOrNull()?.takeIf { it in 0..matcher.groupCount() }?.let { matcher.group(it) }
                    }
                    trims.fold(capture.orEmpty()) { value, trim -> value.replace(trim, "") }
                }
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
    private fun setting(book: JsonObject, key: String, alias: String, fallback: Int): Int {
        val ext = extensions(book)
        return book.num(key, book.num(alias, ext.num(key, ext.num(alias, fallback))))
    }
    fun hasScanDepth(book: JsonObject) = setting(book, "scan_depth", "scanDepth", -1) >= 0
    fun hasTokenBudget(book: JsonObject) = setting(book, "token_budget", "tokenBudget", -1) >= 0
    fun clearSetting(book: JsonObject, key: String, alias: String): JsonObject {
        val cleaned = JsonObject(book - key - alias)
        val ext = book["extensions"] as? JsonObject ?: return cleaned
        return cleaned.changed("extensions" to JsonObject(ext - key - alias))
    }
    private fun activeEntries(book: JsonObject) = entries(book).filter { it.bool("enabled", !it.bool("disable")) }

    fun scanDepth(book: JsonObject): Int {
        if (book.bool("mio_manual_world_settings") && book.num("mio_manual_depth", -1) >= 0) return book.num("mio_manual_depth")
        val configured = setting(book, "scan_depth", "scanDepth", -1)
        if (configured >= 0) return configured
        val keyedCount = activeEntries(book).count { !it.bool("constant") }
        return (4 + kotlin.math.log2(keyedCount + 1.0).toInt()).coerceAtMost(16)
    }

    fun tokenBudget(book: JsonObject): Int {
        if (book.bool("mio_manual_world_settings") && book.num("mio_manual_budget", -1) >= 0) return book.num("mio_manual_budget")
        val configured = setting(book, "token_budget", "tokenBudget", -1)
        if (configured >= 0) return configured
        return activeEntries(book).sumOf { PromptEngine.estimateTokens(it.str("content")) }
    }
    fun recursive(book: JsonObject) = if (book.bool("mio_manual_world_settings") && "mio_manual_recursive" in book) book.bool("mio_manual_recursive") else book.bool("recursive_scanning", book.bool("recursiveScanning", extensions(book).bool("recursive_scanning", extensions(book).bool("recursiveScanning"))))
    fun order(entry: JsonObject) = entry.num("insertion_order", entry.num("order", 100))
    fun position(entry: JsonObject): String = when (val pos = extensions(entry).str("position", entry.str("position", "before_char"))) {
        "0" -> "before_char"
        "1" -> "after_char"
        "2" -> "before_author_note"
        "3" -> "after_author_note"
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
        val code = when (position) { "after_char" -> 1; "before_author_note" -> 2; "after_author_note" -> 3; "at_depth" -> 4; else -> 0 }
        val roleCode = listOf("system", "user", "assistant").indexOf(role)
        return entry.changed("position" to JsonPrimitive(if (code == 1) "after_char" else "before_char"),
            "extensions" to extensions(entry).changed("position" to JsonPrimitive(code),
                "depth" to JsonPrimitive(depth), "role" to JsonPrimitive(roleCode)))
    }
    fun entries(book: JsonObject) = when (val entries = book["entries"]) { is JsonArray -> entries.map { it.jsonObject }; is JsonObject -> entries.values.map { it.jsonObject }; else -> emptyList() }
    fun activated(c: Character, story: Story) = activated(c.book, story)
    fun activated(book: JsonObject, story: Story): List<JsonObject> {
        val entries = entries(book).filter { it.bool("enabled", !it.bool("disable")) }.sortedBy(::order)
        val history = mutableMapOf<Int, String>()
        val bookDepth = scanDepth(book)
        var recursiveText = ""
        val selected = linkedMapOf<Int, JsonObject>()
        repeat(if (recursive(book)) entries.size.coerceAtMost(20) else 1) {
            entries.forEachIndexed { index, e ->
                if (index in selected) return@forEachIndexed
                val ext = e["extensions"] as? JsonObject ?: JsonObject(emptyMap())
                val depth = setting(e, "scan_depth", "scanDepth", bookDepth).coerceAtLeast(0)
                val haystack = history.getOrPut(depth) { story.messages.takeLast(depth).joinToString("\n") { it.text } } + recursiveText
                fun matches(key: String): Boolean = if (e.bool("use_regex")) runCatching { TavernRegex.pattern(buildJsonObject { put("findRegex", key) }).first.matcher(haystack).find() }.getOrDefault(false) else haystack.contains(key, ignoreCase = !e.bool("case_sensitive", ext.bool("case_sensitive")))
                val keys = e.strings("keys").ifEmpty { e.strings("key") }
                val second = e.strings("secondary_keys").ifEmpty { e.strings("keysecondary") }
                val primary = keys.any(::matches)
                val secondary = second.count(::matches)
                val selective = !e.bool("selective") || second.isEmpty() || when (ext.num("selectiveLogic", e.num("selectiveLogic"))) { 1 -> secondary < second.size; 2 -> secondary == 0; 3 -> secondary == second.size; else -> secondary > 0 }
                if (e.bool("constant") || (primary && selective)) selected[index] = e
            }
            recursiveText = "\n" + selected.values.joinToString("\n") { it.str("content") }
        }
        var remaining = tokenBudget(book)
        return selected.values.sortedBy(::order).filter { entry ->
            val cost = PromptEngine.estimateTokens(entry.str("content"))
            (cost <= remaining).also { fits -> if (fits) remaining -= cost }
        }
    }
}
