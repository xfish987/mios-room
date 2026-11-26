package room.mios

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject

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

    fun states(messages: List<Message>) = messages.map { MessageState(it.id, it.role, it.status) }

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
            <iframe id="mio-card-runner" title="卡片运行时" src="$RUNNER_PATH" style="position:fixed;left:0;top:0;width:100%;height:100%;border:0;opacity:0;pointer-events:none;z-index:-1"></iframe>
            <script>
            (function(){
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
