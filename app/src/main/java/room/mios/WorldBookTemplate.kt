package room.mios

import kotlinx.serialization.json.JsonObject
import org.mozilla.javascript.Context
import org.mozilla.javascript.ContextFactory

/**
 * Built-in Tavern prompt-template support. Cards ship world-book entries written as EJS with lodash
 * helpers and `getvar('stat_data')`; SillyTavern evaluates them with the prompt-template extension.
 * The app embeds Rhino so those entries work without installing any external plugin.
 */
object WorldBookTemplate {
    private val localLookup = Regex("""^await\s+(?=getwi\s*\()""")
    fun renderMany(contents: List<String>, variables: JsonObject, book: List<JsonObject> = emptyList()): List<String> {
        if (contents.none { it.contains("<%") }) return contents
        val deadline = System.nanoTime() + 2_000_000_000L
        val factory = object : ContextFactory() {
            override fun observeInstructionCount(cx: Context, instructionCount: Int) {
                check(System.nanoTime() < deadline) { "世界书模板执行超时" }
            }
        }
        val context = runCatching { factory.enterContext() }.getOrNull() ?: return contents.map(::fallback)
        return try {
            context.optimizationLevel = -1
            context.languageVersion = Context.VERSION_ES6
            context.instructionObserverThreshold = 10000
            context.setClassShutter { false }
            val scope = context.initSafeStandardObjects()
            val entries = if (contents.any { "getwi" in it }) kotlinx.serialization.json.buildJsonObject {
                val seen = mutableSetOf<String>()
                for (entry in book) {
                    val name = entry.str("comment").ifBlank { entry.str("name") }
                    if (name.isNotBlank() && seen.add(name)) put(name, kotlinx.serialization.json.JsonPrimitive(entry.str("content")))
                }
            } else JsonObject(emptyMap())
            context.evaluateString(scope, "var __book = JSON.parse(" + quote(entries.toString()) + "); function getwi(book,name){return book == null && Object.prototype.hasOwnProperty.call(__book,name) ? __book[name] : '';}", "mio-book", 1, null)
            context.evaluateString(scope, prelude(variables), "mio-worldbook-prelude", 1, null)
            contents.map { content ->
                if (!content.contains("<%")) content else runCatching {
                    Context.toString(context.evaluateString(scope, compile(content), "mio-worldbook", 1, null))
                }.getOrElse { fallback(content) }
            }
        } catch (_: Throwable) {
            contents.map(::fallback)
        } finally {
            Context.exit()
        }
    }

    fun render(content: String, variables: JsonObject): String = renderMany(listOf(content), variables).single()

    /** Keep the readable prose of an entry if its template cannot run. */
    internal fun fallback(content: String): String = content.replace(Regex("<%[\\s\\S]*?%>"), "").trim()

    private fun prelude(variables: JsonObject): String = """
        var stat_data = JSON.parse(${quote(variables.toString())});
        var initialized_lorebooks = true;
        function getvar(name) {
          if (name === 'stat_data') return stat_data;
          if (name === 'initialized_lorebooks') return initialized_lorebooks;
          return stat_data ? stat_data[name] : undefined;
        }
        function setvar(name, value) {
          if (name === 'stat_data') stat_data = value;
          else if (stat_data) stat_data[name] = value;
          return value;
        }
        function __parts(path) {
          if (Object.prototype.toString.call(path) === '[object Array]') return path.slice();
          return String(path === undefined || path === null ? '' : path).replace(/\[(\w+)\]/g, '.${'$'}1').split('.').filter(function (p) { return p !== ''; });
        }
        function __get(object, path) {
          var parts = __parts(path), value = object;
          for (var i = 0; i < parts.length; i++) { if (value === null || value === undefined) return undefined; value = value[parts[i]]; }
          return value;
        }
        function __set(object, path, value) {
          var parts = __parts(path), cursor = object;
          for (var i = 0; i < parts.length - 1; i++) {
            var key = parts[i];
            if (cursor[key] === null || typeof cursor[key] !== 'object') cursor[key] = /^\d+${'$'}/.test(parts[i + 1]) ? [] : {};
            cursor = cursor[key];
          }
          cursor[parts[parts.length - 1]] = value;
          return value;
        }
        var _ = {
          get: function (object, path, fallback) { var value = __get(object, path); return value === undefined ? fallback : value; },
          has: function (object, path) { return __get(object, path) !== undefined; },
          set: function (object, path, value) { return __set(object, path, value); },
          clamp: function (value, min, max) { return Math.min(max, Math.max(min, value)); },
          isObject: function (value) { return value !== null && typeof value === 'object' && !Array.isArray(value); },
          isArray: Array.isArray,
          isEmpty: function (value) { return value === null || value === undefined || (typeof value === 'object' && Object.keys(value).length === 0); },
          random: function (min, max) { if (max === undefined) { max = min; min = 0; } return Math.floor(Math.random() * (max - min + 1)) + min; },
          sample: function (array) { return array && array.length ? array[Math.floor(Math.random() * array.length)] : undefined; },
          cloneDeep: function (value) { return JSON.parse(JSON.stringify(value)); }
        };
        function __s(value) { return value === null || value === undefined ? '' : String(value); }
        function getChatMessages() { return []; }
        function getCurrentMessageId() { return -1; }
        function triggerSlash() {}
        function eventOn() {}
        function eventEmit() {}
        var console = { log: function () {}, warn: function () {}, error: function () {} };
        var SillyTavern = { chat: [], name1: '我', name2: '' };
    """.trimIndent()

    /** Compile EJS into one sandboxed function so `const` names never leak into the next entry. */
    internal fun compile(template: String): String {
        val js = StringBuilder("(function(){\nvar __out='';\n")
        var at = 0
        while (at < template.length) {
            val start = template.indexOf("<%", at)
            if (start < 0) { appendText(js, template.substring(at)); break }
            var text = template.substring(at, start)
            val kind = template.getOrNull(start + 2)
            if (kind == '_') text = text.trimEnd()
            appendText(js, text)
            val end = template.indexOf("%>", start + 2)
            if (end < 0) { appendText(js, template.substring(start)); break }
            var code = template.substring(start + 2, end)
            var trimAfter = false
            if (code.endsWith("_") || code.endsWith("-")) { trimAfter = true; code = code.dropLast(1) }
            when {
                code.startsWith("=") || code.startsWith("-") -> js.append("__out += __s((").append(code.drop(1).trimStart().replaceFirst(localLookup, "")).append("));\n")
                code.startsWith("#") -> Unit
                else -> js.append(if (code.startsWith("_")) code.drop(1) else code).append('\n')
            }
            at = end + 2
            if (trimAfter) while (at < template.length && template[at].let { it == ' ' || it == '\t' || it == '\r' || it == '\n' }) at++
        }
        js.append("return __out;\n})()")
        return js.toString()
    }

    private fun appendText(js: StringBuilder, text: String) {
        if (text.isEmpty()) return
        js.append("__out += ").append(quote(text)).append(";\n")
    }

    private fun quote(text: String): String = buildString {
        append('\'')
        text.forEach { char ->
            when (char) {
                '\\' -> append("\\\\")
                '\'' -> append("\\'")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\u2028' -> append("\\u2028")
                '\u2029' -> append("\\u2029")
                else -> if (char.code < 32) append("\\u%04x".format(char.code)) else append(char)
            }
        }
        append('\'')
    }
}

