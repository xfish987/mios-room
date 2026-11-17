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
    var previousWasLive = false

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
private fun android.content.Context.openReaderFont(@androidx.annotation.FontRes id: Int) = resources.openRawResource(id)

@SuppressLint("SetJavaScriptEnabled")
@Composable internal fun ReaderWebContent(text: String, profile: ReadingProfile, fonts: List<ReadingFont>, modifier: Modifier = Modifier, onLongPress: () -> Unit = {}, onFlip: (Int) -> Unit = {}, scopeId: String = "preview", onReadingTap: () -> Unit = {}, live: Boolean = false) {
    val html = remember(text, profile) { ReaderDocument.html(text, profile) }
    val longPress by rememberUpdatedState(onLongPress)
    val flip by rememberUpdatedState(onFlip)
    val readingTap by rememberUpdatedState(onReadingTap)
    val currentFonts by rememberUpdatedState(fonts)
    val currentProfile by rememberUpdatedState(profile)
    AndroidView(modifier = modifier, factory = { context ->
        LocalReaderWebView(context).apply {
            setBackgroundColor(AndroidColor.TRANSPARENT)
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            isNestedScrollingEnabled = true
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                blockNetworkLoads = true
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
            webChromeClient = object : WebChromeClient() {
                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean = true
                override fun onPermissionRequest(request: PermissionRequest) { request.deny() }
            }
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String?) {
                    (view as? LocalReaderWebView)?.apply { ready = true; if (latestHtml != loadedHtml) updateDocument() }
                }
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest): Boolean = request.url.toString().substringBefore('#') != view?.url?.substringBefore('#')
                override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest): WebResourceResponse? {
                    if (request.url.scheme in setOf("data", "blob")) return null
                    val path = request.url.path
                    if (request.url.scheme == "https" && request.url.host == "mio.local") {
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
                        if (stream != null) return WebResourceResponse("font/otf", null, stream)
                    }
                    return WebResourceResponse("text/plain", "utf-8", 403, "Local only", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                }
            }
            setDownloadListener { _, _, _, _, _ -> }
            var longPressed = false
            setOnLongClickListener { longPressed = true; longPress(); true }
            var startX = 0f; var startY = 0f; var interactive = false; var dragged = false
            val slop = android.view.ViewConfiguration.get(context).scaledTouchSlop
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = event.x; startY = event.y; interactive = false; longPressed = false; dragged = false
                        view.parent?.requestDisallowInterceptTouchEvent(true)
                        val density = context.resources.displayMetrics.density
                        evaluateJavascript("(function(){var e=document.elementFromPoint(${event.x / density},${event.y / density});return !!e && (!!e.closest('input,textarea,select,button,a,[data-no-page-swipe]') || getComputedStyle(e).touchAction==='none');})()") { interactive = it == "true" }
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
                        if (!interactive && !dragged && !longPressed && event.eventTime - event.downTime < android.view.ViewConfiguration.getLongPressTimeout() && startX in (view.width * .2f)..(view.width * .8f)) {
                            readingTap()
                        }
                    }
                    MotionEvent.ACTION_CANCEL -> view.parent?.requestDisallowInterceptTouchEvent(false)
                }
                false
            }
        }
    }, update = { view ->
        val reload = shouldReloadPage(view.latestHtml.isNotEmpty(), view.previousWasLive, live)
        view.previousWasLive = live
        if (view.tag != html || reload) {
            view.tag = html
            view.latestHtml = html
            if (reload) {
                view.ready = false
                view.loadedHtml = html
                val origin = scopeId.lowercase().filter { it.isLetterOrDigit() && it.code < 128 }.take(48).ifBlank { "preview" }
                view.loadDataWithBaseURL("https://$origin.mio.local/page", html, "text/html", "utf-8", null)
            } else view.updateDocument()
        }
    }, onRelease = { view -> view.stopLoading(); view.destroy() })
}
