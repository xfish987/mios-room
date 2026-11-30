package room.mios

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/** A slash command the running card registered for its own UI. */
data class CardCommand(val name: String, val aliases: List<String>, val help: String) {
    val label: String get() = if (aliases.isEmpty()) "/$name" else "/$name · " + aliases.joinToString(", ") { "/$it" }
}

/** A system turn a card injected for the next generation. */
data class InjectedTurn(val depth: Int, val role: String, val content: String)

/**
 * The story-level card runtime.
 *
 * A card's helper scripts are story UI, not page UI: they hold engines, event listeners and
 * floating panels that must survive page flips. They also expect a SillyTavern-like parent
 * window (`window.parent.SillyTavern`, `#chat`), which a top-level reader page cannot provide.
 *
 * The host page is that parent. It carries the bridge, the public DOM marker and a same-origin
 * runner iframe. The card scripts execute once in the runner; floating UI is mounted into the
 * host page (`window.top`), exactly as it would be in SillyTavern.
 */
object CardSession {
    const val RUNNER_PATH = "/card-runner"
    const val SESSION_PATH = "/session"

    data class SessionEvent(val type: String, val messageId: Int)
    data class MessageState(val id: String, val role: String, val status: String)

    private val codec = Json { ignoreUnknownKeys = true }

    /** The bridge reports the card's own slash commands so the reader can offer them. */
    fun parseCommands(raw: String): List<CardCommand> = runCatching {
        codec.parseToJsonElement(raw).jsonArray.mapNotNull { item ->
            val row = item.jsonObject
            val name = row["name"]?.let { (it as? JsonPrimitive)?.contentOrNull }?.trim().orEmpty()
            if (name.isBlank()) return@mapNotNull null
            val aliases = row["aliases"]?.jsonArray?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
            CardCommand(name, aliases, row["help"]?.let { (it as? JsonPrimitive)?.contentOrNull }.orEmpty())
        }
    }.getOrDefault(emptyList())

    /** Pre-generation injections collected by the host bridge (`injectPrompts`). */
    fun parseInjected(raw: String): List<InjectedTurn> = runCatching {
        parseInjected(codec.parseToJsonElement(raw).jsonObject)
    }.getOrDefault(emptyList())

    fun parseInjected(payload: JsonObject): List<InjectedTurn> = runCatching {
        payload["prompts"]?.jsonArray.orEmpty().mapNotNull { item ->
            val row = item.jsonObject
            val content = row["content"]?.let { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
            if (content.isBlank() || row["position"]?.let { (it as? JsonPrimitive)?.contentOrNull } == "none") return@mapNotNull null
            val role = row["role"]?.let { (it as? JsonPrimitive)?.contentOrNull }?.takeIf { it in setOf("system", "user", "assistant") } ?: "system"
            val depth = row["depth"]?.let { (it as? JsonPrimitive)?.intOrNull } ?: 0
            InjectedTurn(depth.coerceAtLeast(0), role, content)
        }
    }.getOrDefault(emptyList())

    fun states(messages: List<Message>) = messages.map { MessageState(it.id, it.role, it.status) }

    /**
     * Collects one generation's injections from the mounted card runtime.
     *
     * The request itself cannot run card hooks synchronously: it asks the host page to fire
     * `GENERATION_AFTER_COMMANDS`, the bridge answers through `MioHost.injected`, and the wait is
     * bounded so a broken card script can never block the app's own send button.
     */
    class GenerationInjections {
        private val pending = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.CompletableDeferred<List<InjectedTurn>>>()

        suspend fun collect(start: ((String) -> Unit)?): List<InjectedTurn> {
            if (start == null) return emptyList()
            val id = java.util.UUID.randomUUID().toString()
            val slot = kotlinx.coroutines.CompletableDeferred<List<InjectedTurn>>()
            pending[id] = slot
            return try {
                start(id)
                kotlinx.coroutines.withTimeoutOrNull(INJECTION_TIMEOUT_MS) { slot.await() }.orEmpty()
            } finally {
                pending.remove(id)
            }
        }

        fun deliver(id: String, prompts: List<InjectedTurn>) {
            pending.remove(id)?.complete(prompts)
        }

        private companion object { const val INJECTION_TIMEOUT_MS = 2_500L }
    }

    /**
     * Messages announce themselves once. A new user message is `sent`; a new assistant message
     * that is already complete is `received`; a placeholder that finishes streaming is also
     * `received`. Regenerations remove and re-add messages, so events are matched by id.
     */
    fun events(previous: List<MessageState>, current: List<Message>): List<SessionEvent> {
        val before = previous.associateBy { it.id }
        val out = mutableListOf<SessionEvent>()
        current.forEachIndexed { index, message ->
            val old = before[message.id]
            when {
                old == null && message.role == "user" -> out += SessionEvent("sent", index)
                old == null && message.role == "assistant" && message.status != "running" -> out += SessionEvent("received", index)
                old != null && message.role == "assistant" && old.status == "running" && message.status != "running" -> out += SessionEvent("received", index)
            }
        }
        return out
    }

    fun eventsJson(events: List<SessionEvent>): String = buildJsonArray {
        events.forEach { event -> add(buildJsonObject {
            put("type", JsonPrimitive(event.type))
            put("messageId", JsonPrimitive(event.messageId))
        }) }
    }.toString()

    fun hostHtml(bridgeJson: String, shim: String, allowRemote: Boolean, profile: ReadingProfile = ReadingProfile()): String {
        val bridge = "window.__MIO__=" + bridgeJson.replace("<", "\\u003c") + ";\n" + shim
        val body = """
            <button id="mio-session-close" type="button" style="position:fixed;left:10px;top:10px;z-index:2147483647;min-width:48px;min-height:48px;border:0;border-radius:24px;padding:0 16px;background:rgba(40,32,48,.82);color:#fff;font:14px/48px sans-serif;box-shadow:0 4px 14px rgba(0,0,0,.25)">收起卡片</button>
            <button id="mio-workshop-save" hidden type="button" style="position:fixed;left:120px;top:10px;z-index:2147483647;min-height:48px;padding:0 16px;border-radius:24px">保存工坊草稿</button>
            <textarea id="character_json_data" hidden></textarea>
            <iframe id="mio-card-runner" title="卡片运行时" src="$RUNNER_PATH" style="position:fixed;left:0;top:0;width:100%;height:100%;border:0;opacity:0;pointer-events:none;z-index:-1"></iframe>
            <script>
            (function(){
              document.getElementById('mio-workshop-save').addEventListener('click', window.__mioPreviewWorkshop);
              var closeButton = document.getElementById('mio-session-close');
              if (closeButton) closeButton.addEventListener('click', function(){ try { if (window.MioHost && typeof window.MioHost.close === 'function') window.MioHost.close(); } catch (e) {} });
              function repairViewportBoxes(){
                var height = window.innerHeight || document.documentElement.clientHeight;
                if (!height || !document.body) return;
                Array.prototype.forEach.call(document.body.children, function(node){
                  if (node.tagName === 'SCRIPT' || node.tagName === 'STYLE' || node.tagName === 'IFRAME') return;
                  var style = getComputedStyle(node), rect = node.getBoundingClientRect();
                  if (style.position === 'fixed' && rect.height < 8 && (style.top === '0px' || style.inset === '0px')) {
                    // Some WebViews report viewport-height units as 0 in a Compose-hosted page.
                    node.style.height = height + 'px';
                  }
                });
              }
              function visibleUi(){
                var nodes = document.body ? Array.prototype.slice.call(document.body.querySelectorAll('div,section,aside,canvas,button,a,iframe')) : [];
                return nodes.some(function(node){
                  if ((node.tagName === 'IFRAME' && node.id === 'mio-card-runner') || node.id === 'chat' || node.id === 'mio-session-close') return false;
                  if (node.closest('#chat')) return false;
                  var style = getComputedStyle(node), rect = node.getBoundingClientRect();
                  return style.display !== 'none' && style.visibility !== 'hidden' && Number(style.opacity || 1) > 0 && rect.width > 24 && rect.height > 24;
                });
              }
              var last = null;
              function report(){
                repairViewportBoxes();
                var now = visibleUi();
                if (now === last) return;
                last = now;
                try { if (window.MioHost && typeof window.MioHost.floating === 'function') window.MioHost.floating(now); } catch (e) {}
              }
              try { new MutationObserver(report).observe(document.documentElement, { childList: true, subtree: true, attributes: true }); } catch (e) {}
              setInterval(report, 1200);
              window.__mioReportUi = report;
            })();
            </script>
        """.trimIndent()
        val frames = if (allowRemote) "'self' https: data: blob:" else "'self'"
        return ReaderDocument.html("", profile, bridge, allowRemote, frameSources = frames, bodyHtml = body)
    }

    fun runnerHtml(shim: String, scripts: List<String>, allowRemote: Boolean, profile: ReadingProfile = ReadingProfile()): String {
        // The child bridge proxies Tavern Helper globals to the host. Give it the host's data
        // first, then let it install the shared accessors.
        val child = "try{window.__MIO__=window.parent.__MIO__||{};}catch(e){window.__MIO__={};}\n" + shim
        return ReaderDocument.html("", profile, child, allowRemote, moduleScripts = scripts)
    }
}
