package room.mios

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.webkit.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import java.io.ByteArrayInputStream
import java.io.File
import android.view.MotionEvent
import kotlin.math.abs

private class LocalReaderWebView(context: android.content.Context) : WebView(context) {
    var ready = false
    var latestHtml = ""
    var loadedHtml = ""
    var previousText: String? = null
    var previousWasLive = false
    var restoreOffset = 0

    fun updateDocument() {
        if (!ready) return
        // Patch existing nodes so streaming never reloads the page or interrupts a drag.
        evaluateJavascript("""
            (function(){
                var doc=new DOMParser().parseFromString(${org.json.JSONObject.quote(latestHtml)},'text/html');
                function clone(node){
                    if(node.nodeName==='SCRIPT'){
                        var script=document.createElement('script');
                        Array.from(node.attributes).forEach(function(a){script.setAttribute(a.name,a.value)});
                        script.textContent=node.textContent;return script;
                    }
                    var copy=node.cloneNode(false);
                    Array.from(node.childNodes).forEach(function(n){copy.appendChild(clone(n))});return copy;
                }
                function patch(old,next){
                    if(old.isEqualNode(next))return;
                    if(old.nodeType!==next.nodeType || old.nodeName!==next.nodeName || old.nodeName==='SCRIPT'){
                        old.replaceWith(clone(next));return;
                    }
                    if(old.nodeType===3 || old.nodeType===8){old.nodeValue=next.nodeValue;return;}
                    Array.from(old.attributes||[]).forEach(function(a){if(!next.hasAttribute(a.name))old.removeAttribute(a.name)});
                    Array.from(next.attributes||[]).forEach(function(a){if(old.getAttribute(a.name)!==a.value)old.setAttribute(a.name,a.value)});
                    var current=Array.from(old.childNodes), incoming=Array.from(next.childNodes);
                    incoming.forEach(function(n,i){if(current[i])patch(current[i],n);else old.appendChild(clone(n))});
                    current.slice(incoming.length).forEach(function(n){n.remove()});
                }
                patch(document.head,doc.head);patch(document.body,doc.body);
            })();
        """.trimIndent(), null)
    }
}

// Font files are binary, file-backed resources and can be streamed just like raw resources.
@SuppressLint("ResourceType")
internal fun android.content.Context.openReaderFont(@androidx.annotation.FontRes id: Int) = resources.openRawResource(id)

@SuppressLint("SetJavaScriptEnabled")
@Composable internal fun ReaderWebContent(text: String, profile: ReadingProfile, fonts: List<ReadingFont>, modifier: Modifier = Modifier, onLongPress: (String) -> Unit = {}, onFlip: (Int) -> Unit = {}, scopeId: String = "preview", onReadingTap: () -> Unit = {}, live: Boolean = false, bridgeJson: String = "", allowRemote: Boolean = false, moduleScripts: List<String> = emptyList(), onBridgeSend: ((String) -> Unit)? = null, onBridgeDraft: ((String) -> Unit)? = null, onBridgeVariables: ((String) -> Unit)? = null, onBridgeToast: ((String) -> Unit)? = null, onBridgeSlash: ((String) -> Unit)? = null, onGreeting: ((Int) -> Unit)? = null, cardUi: Boolean = true, illustrations: List<PaintFrame> = emptyList()) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val shim = remember(context) { runCatching { context.assets.open("tavern-bridge.js").bufferedReader().use { it.readText() } }.getOrDefault("") }
    val bridge = remember(bridgeJson, shim) {
        if (bridgeJson.isBlank() || shim.isBlank()) "" else "window.__MIO__=" + bridgeJson.replace("<", "\\u003c") + ";\n" + shim
    }
    val localImages by rememberUpdatedState(illustrations.associate { it.file.name to it.file })
    val html = remember(text, profile, bridge, allowRemote, moduleScripts, cardUi) {
        ReaderDocument.html(text, profile, bridge, allowRemote, moduleScripts, cardUi = cardUi)
    }
    val remoteAllowed by rememberUpdatedState(allowRemote)
    val longPress by rememberUpdatedState(onLongPress)
    val flip by rememberUpdatedState(onFlip)
    val readingTap by rememberUpdatedState(onReadingTap)
    val currentFonts by rememberUpdatedState(fonts)
    val currentProfile by rememberUpdatedState(profile)
    val bridgeSend by rememberUpdatedState(onBridgeSend)
    val bridgeDraft by rememberUpdatedState(onBridgeDraft)
    val bridgeVariables by rememberUpdatedState(onBridgeVariables)
    val bridgeToast by rememberUpdatedState(onBridgeToast)
    val greeting by rememberUpdatedState(onGreeting)
    val bridgeSlash by rememberUpdatedState(onBridgeSlash)
    AndroidView(modifier = modifier, factory = { context ->
        LocalReaderWebView(context).apply {
            // A wrapping WebView lets Chromium measure CSS viewport heights against zero.
            layoutParams = android.view.ViewGroup.LayoutParams(-1, -1)
            setBackgroundColor(AndroidColor.TRANSPARENT)
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            isNestedScrollingEnabled = true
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
                @android.webkit.JavascriptInterface fun send(value: String?) { val text = value.orEmpty(); if (text.length in 1..200_000) post { bridgeSend?.invoke(text) } }
                @android.webkit.JavascriptInterface fun draft(value: String?) { val text = value.orEmpty(); if (text.length <= 200_000) post { bridgeDraft?.invoke(text) } }
                @android.webkit.JavascriptInterface fun regenerate() { post { bridgeSend?.invoke("") } }
                @android.webkit.JavascriptInterface fun writeVariables(value: String?) { val json = value.orEmpty(); if (json.length in 2..4_000_000) post { bridgeVariables?.invoke(json) } }
                @android.webkit.JavascriptInterface fun toast(value: String?) { val text = value.orEmpty().take(300); post { bridgeToast?.invoke(text) } }
                @android.webkit.JavascriptInterface fun selectGreeting(index: Int) { post { greeting?.invoke(index) } }
                @android.webkit.JavascriptInterface fun slash(value: String?) { val text = value.orEmpty(); if (text.length in 2..100_000) post { bridgeSlash?.invoke(text) } }
            }, "MioHost")
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean = true
                override fun onPermissionRequest(request: PermissionRequest) { request.deny() }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String?) {
                    (view as? LocalReaderWebView)?.apply { ready = true; if (restoreOffset > 0) { val offset = restoreOffset; restoreOffset = 0; postVisualStateCallback(0L, object : WebView.VisualStateCallback() { override fun onComplete(requestId: Long) { scrollTo(0, offset) } }) }; if (latestHtml != loadedHtml) updateDocument() }
                }
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest): Boolean = request.url.toString().substringBefore('#') != view?.url?.substringBefore('#')
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest): WebResourceResponse? {
                    if (request.url.scheme in setOf("data", "blob")) return null
                    val path = request.url.path.orEmpty()
                    if (request.url.scheme == "https" && request.url.host == "mio.local") {
                        if (path.startsWith("/paintbox/")) {
                            localImages[path.removePrefix("/paintbox/")]?.let { file ->
                                runCatching { file.inputStream() }.getOrNull()?.let { return WebResourceResponse("image/png", null, it) }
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
                            if (bytes != null) return WebResourceResponse(mime, null, java.io.ByteArrayInputStream(bytes)).apply { responseHeaders = mapOf("Access-Control-Allow-Origin" to "*") }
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
                            "/font/custom" -> currentFonts.firstOrNull { it.id == currentProfile.fontId }?.let { font ->
                                val root = File(context.filesDir, "reading-fonts").canonicalFile
                                val file = File(root, font.fileName).canonicalFile
                                if (file.parentFile == root && file.isFile) file.inputStream() else null
                            }
                            else -> null
                        } }.getOrNull()
                        if (stream != null) return WebResourceResponse("font/otf", null, stream).apply { responseHeaders = mapOf("Access-Control-Allow-Origin" to "*") }
                    }
                    if (remoteAllowed && request.url.scheme == "https" && request.url.host != "mio.local") return null
                    return WebResourceResponse("text/plain", "utf-8", 403, "Local only", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                }
            }
            setDownloadListener { _, _, _, _, _ -> }
            var longPressed = false
            setOnLongClickListener {
                longPressed = true
                evaluateJavascript("document.body.innerText") { json ->
                    longPress(runCatching { org.json.JSONTokener(json).nextValue() as? String }.getOrNull().orEmpty())
                }
                true
            }
            var startX = 0f; var startY = 0f; var interactive = true; var dragged = false
            var pendingTap = false
            var gesture = 0L
            var hitKnown = false
            val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
            setOnClickListener { readingTap() }
            androidx.core.view.ViewCompat.replaceAccessibilityAction(this,
                androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_CLICK,
                "显示或隐藏阅读工具") { view, _ -> view.performClick() }
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        // A page can carry a card panel and still be swiped: ask the DOM what is under
                        // the finger instead of treating every bridged page as fully interactive, which
                        // used to disable page turning for every story that had a bridge.
                        val thisGesture = ++gesture
                        hitKnown = false; pendingTap = false
                        startX = event.x; startY = event.y; interactive = true; longPressed = false; dragged = false
                        view.parent?.requestDisallowInterceptTouchEvent(true)
                        val density = context.resources.displayMetrics.density
                        evaluateJavascript("(function(){var e=document.elementFromPoint(${event.x / density},${event.y / density});return !!e && (!!e.closest('input,textarea,select,button,a,[onclick],[role=\"button\"],[data-no-page-swipe]') || getComputedStyle(e).touchAction==='none' || getComputedStyle(e).cursor==='pointer');})()") { hit ->
                            if (thisGesture == gesture) {
                                interactive = hit != "false"
                                hitKnown = true
                                if (pendingTap && !interactive) view.performClick()
                                pendingTap = false
                            }
                        }
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (abs(event.x - startX) > slop || abs(event.y - startY) > slop) dragged = true
                    }
                    MotionEvent.ACTION_UP -> {
                        view.parent?.requestDisallowInterceptTouchEvent(false)
                        val dx = event.x - startX; val dy = event.y - startY
                        if (!interactive && abs(dx) > 48 * context.resources.displayMetrics.density && abs(dx) > abs(dy) * 1.3f) {
                            val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
                            onTouchEvent(cancel); cancel.recycle()
                            flip(if (dx < 0) 1 else -1)
                            return@setOnTouchListener true
                        }
                        if (!dragged && !longPressed && event.eventTime - event.downTime < android.view.ViewConfiguration.getLongPressTimeout() && startX in (view.width * .2f)..(view.width * .8f)) {
                            if (!hitKnown) pendingTap = true else if (!interactive) view.performClick()
                        }
                    }
                    MotionEvent.ACTION_CANCEL -> { gesture++; pendingTap = false; view.parent?.requestDisallowInterceptTouchEvent(false) }
                }
                false
            }
        }
    }, update = { view ->
        val permissionsChanged = view.settings.blockNetworkLoads == allowRemote
        view.settings.blockNetworkLoads = !allowRemote
        // Plain prose can finish in the existing DOM. Card scripts need a real page-load event.
        val scriptDocument = text.contains("<script", ignoreCase = true) ||
            Regex("(?im)^\\s*```(?:js|javascript|mjs|cjs)\\s*$").containsMatchIn(text)
        val finishing = view.previousWasLive && !live
        val newDocument = !live && !finishing && view.previousText != text
        view.previousText = text
        val reload = newDocument || permissionsChanged || shouldReloadPage(view.latestHtml.isNotEmpty(), view.previousWasLive && scriptDocument, live)
        if (reload && view.previousWasLive && !live) view.restoreOffset = view.scrollY
        view.previousWasLive = live
        if (view.tag != html || reload) {
            view.tag = html
            view.latestHtml = html
            if (reload) {
                view.ready = false
                view.loadedHtml = html
                view.loadDataWithBaseURL("${PortableBackup.readerOrigin(scopeId)}/page", html, "text/html", "utf-8", null)
            } else view.updateDocument()
        }
    }, onRelease = { view -> view.stopLoading(); view.destroy() })
}
