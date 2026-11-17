package room.mios

import org.commonmark.Extension
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.Node
import org.commonmark.parser.Parser
import org.commonmark.renderer.NodeRenderer
import org.commonmark.renderer.html.HtmlNodeRendererContext
import org.commonmark.renderer.html.HtmlRenderer
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import org.jsoup.select.NodeTraversor
import org.jsoup.select.NodeVisitor

internal enum class FenceKind { HTML, CSS, JS, CODE }

internal fun fenceKind(info: String, literal: String): FenceKind = when (info.trim().takeWhile { !it.isWhitespace() }.lowercase()) {
    "html", "htm", "html5", "xhtml", "svg" -> FenceKind.HTML
    "css", "scss", "less" -> FenceKind.CSS
    "js", "javascript", "mjs", "cjs" -> FenceKind.JS
    "" -> {
        val text = literal.trim()
        val html = text.startsWith('<') && (
            Regex("^<(?:!doctype\\b|html\\b)", RegexOption.IGNORE_CASE).containsMatchIn(text) ||
            Regex("<(?:style|script)\\b[^>]*>", RegexOption.IGNORE_CASE).containsMatchIn(text) ||
            (Regex("<[a-zA-Z][a-zA-Z0-9:-]*(?:\\s[^<>]*|/?)>").findAll(text).take(2).count() == 2 &&
                Regex("</[a-zA-Z][a-zA-Z0-9:-]*\\s*>").containsMatchIn(text)))
        if (html) FenceKind.HTML else FenceKind.CODE
    }
    else -> FenceKind.CODE
}

internal fun shouldReloadPage(loadedOnce: Boolean, previousWasLive: Boolean, live: Boolean): Boolean =
    !loadedOnce || (previousWasLive && !live)

/** Local document only: font resources are served by ReaderWebContent, network is never required. */
object ReaderDocument {
    private val extensions: List<Extension> = listOf(TablesExtension.create(), StrikethroughExtension.create())
    private val parser = Parser.builder().extensions(extensions).build()
    private val renderer = HtmlRenderer.builder().extensions(extensions).softbreak("<br>").nodeRendererFactory { context -> EmbeddedCodeRenderer(context) }.build()

    fun html(text: String, profile: ReadingProfile): String {
        val document = Jsoup.parse(renderer.render(parser.parse(text)))
        document.outputSettings().prettyPrint(false)
        val nodes = mutableListOf<TextNode>()
        NodeTraversor.traverse(object : NodeVisitor {
            override fun head(node: org.jsoup.nodes.Node, depth: Int) { if (node is TextNode) nodes += node }
            override fun tail(node: org.jsoup.nodes.Node, depth: Int) = Unit
        }, document.body())
        var dialogue = false
        nodes.forEach { node ->
            val parent = node.parent() as? Element ?: return@forEach
            if ((listOf(parent) + parent.parents()).any { it.normalName() in setOf("pre", "code", "script", "style", "textarea") }) return@forEach
            val parts = mutableListOf<org.jsoup.nodes.Node>()
            var run = StringBuilder()
            var runDialogue = dialogue
            fun flush() { if (run.isNotEmpty()) { parts += if (runDialogue) Element("span").addClass("room-dialogue").text(run.toString()) else TextNode(run.toString()); run = StringBuilder() } }
            node.wholeText.forEach { char ->
                if (char == '“' && !dialogue) { flush(); dialogue = true; runDialogue = true }
                run.append(char)
                if (char == '”' && dialogue) { flush(); dialogue = false; runDialogue = false }
            }
            flush()
            parts.forEach { node.before(it) }; node.remove()
        }
        document.head().prependElement("meta").attr("name", "viewport").attr("content", "width=device-width, initial-scale=1, maximum-scale=1")
        document.head().prependElement("meta").attr("charset", "utf-8")
        document.head().prependElement("meta").attr("http-equiv", "Content-Security-Policy").attr("content", "default-src 'none'; script-src 'unsafe-inline' 'unsafe-eval' data: blob: https://mio.local; style-src 'unsafe-inline' https://mio.local; img-src data: blob: https://mio.local; font-src data: https://mio.local; media-src data: blob:; connect-src data: blob:; worker-src data: blob:; frame-src 'none'; object-src 'none'; form-action 'none'; base-uri 'none'")
        val family = if (profile.fontId == "sans") "sans-serif" else "'RoomReader',serif"
        val fontCss = if (profile.fontId == "serif") """
            @font-face{font-family:RoomReader;src:url('https://mio.local/font/extralight');font-weight:100 200;}
            @font-face{font-family:RoomReader;src:url('https://mio.local/font/light');font-weight:300;}
            @font-face{font-family:RoomReader;src:url('https://mio.local/font/regular');font-weight:400;}
            @font-face{font-family:RoomReader;src:url('https://mio.local/font/medium');font-weight:500;}
            @font-face{font-family:RoomReader;src:url('https://mio.local/font/semibold');font-weight:600;}
            @font-face{font-family:RoomReader;src:url('https://mio.local/font/bold');font-weight:700;}
            @font-face{font-family:RoomReader;src:url('https://mio.local/font/heavy');font-weight:800 900;}
        """ else if (profile.fontId != "sans") "@font-face{font-family:RoomReader;src:url('https://mio.local/font/custom');font-weight:100 900;}" else ""
        document.head().prependElement("style").attr("id", "room-reading-style").appendText("""
            $fontCss
            ${baseTypography(profile, family)}
            .room-dialogue{color:${profile.dialogueColor};font-weight:${profile.dialogueWeight};}
            em,i{color:${profile.italicColor};font-weight:${profile.italicWeight};}
            strong,b{color:${profile.boldColor};font-weight:${profile.boldWeight};}
            h1,h2,h3,h4,h5,h6{line-height:1.5;margin:1em 0 .65em;text-indent:0;font-weight:${profile.boldWeight};}
            h1{font-size:1.65em;} h2{font-size:1.45em;} h3{font-size:1.25em;} h4{font-size:1.1em;} h5,h6{font-size:1em;}
            h1 em,h2 em,h3 em,h4 em,h5 em,h6 em{font-style:italic;}
            img,video,canvas,svg{max-width:100%;} img{height:auto;}
            pre{white-space:pre-wrap;background:rgba(237,231,241,.65);padding:12px;border-radius:12px;text-indent:0;}
            code{font-family:monospace;font-size:.9em;} blockquote{margin:12px 0;padding-left:12px;border-left:2px solid #B39AC7;}
            table{border-collapse:collapse;width:100%;} td,th{border:1px solid #D8CCDF;padding:6px;}
            a{color:#765579;} hr{border:0;border-top:1px solid #D8CCDF;} input,button,select,textarea{font:inherit;max-width:100%;}
        """.trimIndent())
        document.head().prependElement("script").append("Object.defineProperty(window,'RTCPeerConnection',{value:undefined,writable:false,configurable:false});Object.defineProperty(window,'webkitRTCPeerConnection',{value:undefined,writable:false,configurable:false});")
        // Keep reading typography after all model styles, including those merged into the body.
        document.body().appendElement("style").attr("id", "room-reading-guard").appendText(baseTypography(profile, family))
        return document.outerHtml()
    }

    private fun baseTypography(profile: ReadingProfile, family: String): String = """
        html,body{background:transparent;color:${profile.textColor};margin:0;padding:0;overflow-wrap:anywhere;}
        body{font-family:$family;font-size:${profile.fontSize}px;line-height:${profile.lineHeight};letter-spacing:${profile.letterSpacing}px;font-weight:${profile.fontWeight};padding-bottom:16px;}
        p{margin:0 0 ${profile.paragraphSpacing}px;text-indent:${profile.firstLineIndent}em;}
    """.trimIndent()

    private class EmbeddedCodeRenderer(private val context: HtmlNodeRendererContext) : NodeRenderer {
        override fun getNodeTypes(): Set<Class<out Node>> = setOf(FencedCodeBlock::class.java)
        override fun render(node: Node) {
            val block = node as FencedCodeBlock
            when (fenceKind(block.info, block.literal)) {
                FenceKind.HTML -> context.writer.raw(block.literal)
                FenceKind.JS -> context.writer.raw("<script>${Regex("</script", RegexOption.IGNORE_CASE).replace(block.literal) { "<\\/script" }}</script>")
                FenceKind.CSS -> context.writer.raw("<style>${block.literal}</style>")
                FenceKind.CODE -> { context.writer.tag("pre"); context.writer.tag("code"); context.writer.text(block.literal); context.writer.tag("/code"); context.writer.tag("/pre") }
            }
        }
    }
}
