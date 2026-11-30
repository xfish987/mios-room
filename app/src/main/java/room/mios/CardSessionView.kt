package room.mios

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.webkit.*
import kotlinx.serialization.json.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream
import java.io.File

internal class CardSessionWebView(context: android.content.Context) : WebView(context) {
    var ready = false
    var latestHtml = ""
    var hostHtml = ""
    var runnerHtml = ""
    var pendingUpdate: Pair<String, String>? = null
    var lastUpdateJson = ""
    var lastEventsJson = ""

    fun applyUpdate(updateJson: String, eventsJson: String): Boolean {
        if (!ready) { pendingUpdate = updateJson to eventsJson; return false }
        evaluateJavascript("window.__mioUpdate($updateJson, $eventsJson)", null)
        return true
    }

    /**
     * The collapsed runtime stays mounted (so its JS context and engines survive page flips) but
     * must not eat touches meant for the reader's own controls. A disabled view still consumes
     * clicks, so refuse the event before the WebView can claim it and let Compose hit-test.
     */
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean =
        isEnabled && super.dispatchTouchEvent(event)
}

/**
 * One story-level runtime per open story. It stays mounted while the reader flips pages, so
 * engines and event listeners are not rebuilt per page. The view is pushed off-screen by the
 * caller when collapsed; expanding it shows the card's own floating UI over the reader.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable internal fun CardSessionHost(
    bridgeJson: String,
    scripts: List<String>,
    allowRemote: Boolean,
    updateJson: String,
    eventsJson: String,
    worldbookJson: String = "{}",
    interactive: Boolean = false,
    modifier: Modifier = Modifier,
    onFloating: (Boolean) -> Unit = {},
    onToast: (String) -> Unit = {},
    onCommands: (List<CardCommand>) -> Unit = {},
    onWorkshopDraft: (String) -> Unit = {},
    onInjected: (String, List<InjectedTurn>) -> Unit = { _, _ -> },
    onBridgeSend: ((String) -> Unit)? = null,
    onBridgeDraft: ((String) -> Unit)? = null,
    onBridgeVariables: ((String) -> Unit)? = null,
    onEventsConsumed: () -> Unit = {},
    onClose: () -> Unit = {},
    onReady: (CardSessionWebView) -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val shim = remember(context) { runCatching { context.assets.open("tavern-bridge.js").bufferedReader().use { it.readText() } }.getOrDefault("") }
    val hostHtml = remember(bridgeJson, shim, allowRemote) { CardSession.hostHtml(bridgeJson, shim, allowRemote) }
    val runner = remember(shim, scripts, allowRemote) { CardSession.runnerHtml(shim, scripts, allowRemote) }
    val floating by rememberUpdatedState(onFloating)
    val toast by rememberUpdatedState(onToast)
    val commands by rememberUpdatedState(onCommands)
    val workshopDraft by rememberUpdatedState(onWorkshopDraft)
    val injected by rememberUpdatedState(onInjected)
    val send by rememberUpdatedState(onBridgeSend)
    val draft by rememberUpdatedState(onBridgeDraft)
    val variables by rememberUpdatedState(onBridgeVariables)
    val consumed by rememberUpdatedState(onEventsConsumed)
    val close by rememberUpdatedState(onClose)
    val readyCallback by rememberUpdatedState(onReady)
    AndroidView(modifier = modifier, factory = { context ->
        CardSessionWebView(context).apply {
            setBackgroundColor(AndroidColor.TRANSPARENT)
            isEnabled = interactive
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                blockNetworkLoads = !allowRemote
                allowFileAccess = false
                allowContentAccess = false
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                setSupportZoom(false)
                textZoom = 100
                defaultTextEncodingName = "utf-8"
                safeBrowsingEnabled = false
            }
            addJavascriptInterface(object {
                @android.webkit.JavascriptInterface fun send(value: String?) { val text = value.orEmpty(); if (text.length in 1..200_000) post { send?.invoke(text) } }
                @android.webkit.JavascriptInterface fun draft(value: String?) { val text = value.orEmpty(); if (text.length <= 200_000) post { draft?.invoke(text) } }
                @android.webkit.JavascriptInterface fun regenerate() { post { send?.invoke("") } }
                @android.webkit.JavascriptInterface fun writeVariables(value: String?) { val json = value.orEmpty(); if (json.length in 2..4_000_000) post { variables?.invoke(json) } }
                @android.webkit.JavascriptInterface fun toast(value: String?) { val text = value.orEmpty().take(300); post { toast?.invoke(text) } }
                @android.webkit.JavascriptInterface fun commands(value: String?) {
                    val json = value.orEmpty(); if (json.length > 200_000) return
                    val parsed = CardSession.parseCommands(json)
                    post { commands?.invoke(parsed) }
                }
                @android.webkit.JavascriptInterface fun previewWorkshop(raw: String?) {
                    if (raw != null && raw.length in 2..8_000_000) post { workshopDraft(raw) }
                }
                @android.webkit.JavascriptInterface fun injected(value: String?) {
                    val json = value.orEmpty(); if (json.length > 2_000_000) return
                    val payload = runCatching { codec.parseToJsonElement(json).jsonObject }.getOrNull() ?: return
                    val id = (payload["requestId"] as? JsonPrimitive)?.content ?: return
                    val parsed = CardSession.parseInjected(payload)
                    post { injected?.invoke(id, parsed) }
                }
                @android.webkit.JavascriptInterface fun floating(value: Boolean) {
                    if ((context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) android.util.Log.d("CardSession", "floating=$value")
                    post { floating?.invoke(value) }
                }
                @android.webkit.JavascriptInterface fun close() { post { close?.invoke() } }
                @android.webkit.JavascriptInterface fun scripts(value: String?) { /* In-memory script edits stay in this session. */ }
            }, "MioHost")
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                    if ((context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) android.util.Log.d("CardSession", "${consoleMessage?.message()} @${consoleMessage?.lineNumber()}")
                    return true
                }
                override fun onPermissionRequest(request: PermissionRequest) { request.deny() }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String?) {
                    (view as? CardSessionWebView)?.apply {
                        ready = true
                        pendingUpdate?.let { (json, events) -> pendingUpdate = null; applyUpdate(json, events) }
                        postDelayed({ if (ready) evaluateJavascript("window.__mioReportUi&&window.__mioReportUi()", null) }, 2500)
                        postDelayed({ if (ready) evaluateJavascript("window.__mioReportUi&&window.__mioReportUi()", null) }, 7000)
                    }
                    readyCallback(this@apply)
                }
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest): Boolean =
                    request.url.toString().substringBefore('#') != view?.url?.substringBefore('#')
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest): WebResourceResponse? {
                    if (request.url.scheme in setOf("data", "blob")) return null
                    val path = request.url.path.orEmpty()
                    if ((context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0 && request.url.host == "mio.local") android.util.Log.d("CardSession", "local request ${request.url}")
                    if (request.url.scheme == "https" && request.url.host == "mio.local") {
                        if (path == CardSession.SESSION_PATH) {
                            val bytes = hostHtml.toByteArray(Charsets.UTF_8)
                            return WebResourceResponse("text/html", "utf-8", ByteArrayInputStream(bytes)).apply {
                                responseHeaders = mapOf("Cache-Control" to "no-store")
                            }
                        }
                        if (path == "/version") {
                            val bytes = """{"version":"1.13.0","pkgVersion":"1.13.0"}""".toByteArray(Charsets.UTF_8)
                            return WebResourceResponse("application/json", "utf-8", ByteArrayInputStream(bytes)).apply {
                                responseHeaders = mapOf("Access-Control-Allow-Origin" to "*", "Cache-Control" to "no-store")
                            }
                        }
                        if (path == "/api/worldinfo/get") {
                            val bytes = worldbookJson.toByteArray(Charsets.UTF_8)
                            return WebResourceResponse("application/json", "utf-8", ByteArrayInputStream(bytes)).apply {
                                responseHeaders = mapOf("Access-Control-Allow-Origin" to "*", "Cache-Control" to "no-store")
                            }
                        }
                        if (path == CardSession.RUNNER_PATH) {
                            val bytes = runnerHtml.toByteArray(Charsets.UTF_8)
                            return WebResourceResponse("text/html", "utf-8", ByteArrayInputStream(bytes)).apply {
                                responseHeaders = mapOf("Access-Control-Allow-Origin" to "*", "Cache-Control" to "no-store")
                            }
                        }
                        if (path.startsWith("/assets/")) {
                            val name = path.removePrefix("/assets/").trimStart('/')
                            val mime = when (name.substringAfterLast('.', "").lowercase()) {
                                "css" -> "text/css"
                                "js" -> "application/javascript"
                                "woff2" -> "font/woff2"
                                "woff" -> "font/woff"
                                "ttf" -> "font/ttf"
                                "png" -> "image/png"
                                "jpg", "jpeg" -> "image/jpeg"
                                "svg" -> "image/svg+xml"
                                else -> "application/octet-stream"
                            }
                            val bytes = runCatching { context.assets.open(name).use { it.readBytes() } }.getOrNull()
                            if (bytes != null) return WebResourceResponse(mime, null, ByteArrayInputStream(bytes)).apply { responseHeaders = mapOf("Access-Control-Allow-Origin" to "*") }
                            return WebResourceResponse("text/plain", "utf-8", 404, "Not found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                        }
                        val stream = runCatching { when (path) {
                            "/font/regular" -> context.openReaderFont(R.font.source_han_serif_regular)
                            "/font/bold" -> context.openReaderFont(R.font.source_han_serif_bold)
                            "/font/light" -> context.openReaderFont(R.font.source_han_serif_light)
                            "/font/extralight" -> context.openReaderFont(R.font.source_han_serif_extralight)
                            "/font/medium" -> context.openReaderFont(R.font.source_han_serif_medium)
                            "/font/semibold" -> context.openReaderFont(R.font.source_han_serif_semibold)
                            "/font/heavy" -> context.openReaderFont(R.font.source_han_serif_heavy)
                            else -> null
                        } }.getOrNull()
                        if (stream != null) return WebResourceResponse("font/otf", null, stream).apply { responseHeaders = mapOf("Access-Control-Allow-Origin" to "*") }
                    }
                    if (allowRemote && request.url.scheme == "https" && request.url.host != "mio.local") return null
                    return WebResourceResponse("text/plain", "utf-8", 403, "Local only", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                }
            }
            setDownloadListener { _, _, _, _, _ -> }
            tag = hostHtml
            latestHtml = hostHtml
            this.hostHtml = hostHtml
            runnerHtml = runner
            loadUrl("https://mio.local${CardSession.SESSION_PATH}")
        }
    }, update = { view ->
        view.isEnabled = interactive
        view.runnerHtml = runner
        val permissionsChanged = view.settings.blockNetworkLoads == allowRemote
        view.settings.blockNetworkLoads = !allowRemote
        if (permissionsChanged) {
            view.ready = false
            view.tag = hostHtml
            view.latestHtml = hostHtml
            view.hostHtml = hostHtml
            view.loadUrl("https://mio.local${CardSession.SESSION_PATH}")
        } else if (view.tag != hostHtml) {
            // A changed card/settings payload needs a fresh JS context; the caller keys the view
            // for script changes, so this is only a safety net.
            view.tag = hostHtml
            view.ready = false
            view.latestHtml = hostHtml
            view.hostHtml = hostHtml
            view.loadUrl("https://mio.local${CardSession.SESSION_PATH}")
        } else {
            val hasEvents = eventsJson != "[]"
            if (hasEvents && (view.lastEventsJson != eventsJson || view.lastUpdateJson != updateJson)) {
                view.lastUpdateJson = updateJson
                view.lastEventsJson = eventsJson
                if (view.applyUpdate(updateJson, eventsJson)) view.post { consumed() }
            } else if (!hasEvents && view.lastUpdateJson != updateJson) {
                view.lastUpdateJson = updateJson
                view.lastEventsJson = eventsJson
                view.applyUpdate(updateJson, eventsJson)
            }
        }
    }, onRelease = { view -> view.stopLoading(); view.destroy() })
}
