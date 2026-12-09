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

/** Local typography and an opt-in HTTPS policy for card resources and ES modules. */
object ReaderDocument {
    private val extensions: List<Extension> = listOf(TablesExtension.create(), StrikethroughExtension.builder().requireTwoTildes(true).build())
    private val proseItalic = object : org.commonmark.parser.beta.InlineContentParserFactory {
        override fun getTriggerCharacters() = setOf('*')
        override fun create() = org.commonmark.parser.beta.InlineContentParser { state ->
            val scan = state.scanner()
            val start = scan.position()
            scan.next()
            val content = scan.position()
            while (scan.hasNext() && scan.peek() !in "*\n\\`[]<>_~") scan.next()
            val literal = scan.getSource(content, scan.position()).content
            if (literal.isNotBlank() && !literal.first().isWhitespace() &&
                literal.last() in "。！？；，：……”」" && scan.next('*') &&
                scan.peekCodePoint() in 0x3400..0x9fff) {
                val em = org.commonmark.node.Emphasis("*")
                em.appendChild(org.commonmark.node.Text(literal))
                org.commonmark.parser.beta.ParsedInline.of(em, scan.position())
            } else {
                scan.setPosition(start)
                org.commonmark.parser.beta.ParsedInline.none()
            }
        }
    }
    private fun parserBuilder() = Parser.builder().extensions(extensions).customInlineContentParserFactory(proseItalic)
    private val parser = parserBuilder().build()
    private val wrapperParser = parserBuilder().customBlockParserFactory(CardWrapperTag).build()
    private val renderer = HtmlRenderer.builder().extensions(extensions).softbreak("<br>").nodeRendererFactory { context -> EmbeddedCodeRenderer(context) }.build()

    private val sceneStamp = Regex("""\[(\d{4})\|(\d{1,2})\|(\d{1,2})\|([一二三四五六日天])\|(\d{1,2}:\d{2})\|([^|\]\r\n]+)\]""")

    private fun renderSceneTimes(body: Element) {
        for (tag in body.select("time")) {
            if (tag.attributesSize() != 0 || tag.childrenSize() != 0 ||
                tag.parents().any { it.normalName() in setOf("pre", "code", "details", "aside", "template") }) continue
            val match = sceneStamp.matchEntire(tag.text().trim()) ?: continue
            val (year, month, day, weekday, clock, place) = match.destructured
            tag.addClass("room-scene-time").empty()
            tag.appendElement("span").text("${year}年${month}月${day}日（周${weekday}） $clock")
            tag.appendElement("span").text(place)
        }
    }

    fun html(text: String, profile: ReadingProfile, bridgeScript: String = "", allowRemote: Boolean = false, moduleScripts: List<String> = emptyList(), frameSources: String = "'none'", bodyHtml: String = "", cardUi: Boolean = true): String {
        val localStyles = """https://cdnjs.cloudflare.com/ajax/libs/font-awesome/[\d.]+/css/all\.min\.css""".toRegex()
        val source = localStyles.replace(text, "https://mio.local/assets/fontawesome/css/all.min.css")
        val root = (if (cardUi) wrapperParser else parser).parse(source)
        // In story prose a source newline starts a paragraph. Leave nested Markdown intact.
        val paragraphs = generateSequence(root.firstChild) { it.next }.filterIsInstance<org.commonmark.node.Paragraph>().toList()
        for (paragraph in paragraphs) {
            var current = paragraph
            val children = generateSequence(paragraph.firstChild) { it.next }.toList()
            for (child in children) {
                if (child is org.commonmark.node.SoftLineBreak) {
                    child.unlink()
                    val next = org.commonmark.node.Paragraph()
                    current.insertAfter(next)
                    current = next
                } else if (current !== paragraph) current.appendChild(child)
            }
        }
        val document = Jsoup.parse(renderer.render(root))
        for (summary in document.select("summary")) {
            val title = summary.childNodes().singleOrNull() as? TextNode ?: continue
            val raw = title.wholeText
            if (raw.startsWith("**") && raw.endsWith("**")) {
                val para = parser.parse(raw).firstChild as? org.commonmark.node.Paragraph ?: continue
                val bold = para.firstChild as? org.commonmark.node.StrongEmphasis ?: continue
                val label = bold.firstChild as? org.commonmark.node.Text ?: continue
                if (bold.next == null && label.next == null) title.replaceWith(Element("strong").text(label.literal))
            }
        }
        if (cardUi) renderSceneTimes(document.body())
        for (heading in document.select("h2")) {
            val prefix = heading.childNodes().firstOrNull() as? TextNode ?: continue
            if (prefix.wholeText.trim() == "#" && heading.childNodeSize() == 2 &&
                heading.childNode(1).nodeName() == "em") prefix.remove()
        }
        val cardHeadScripts = document.head().select("script").toList()
        cardHeadScripts.forEach { it.remove() }
        document.outputSettings().prettyPrint(false)
        // A card panel brings its own document, body rules and interactive regions. Reader typography
        // may style the surrounding prose, but it must not rewrite panel text or override its body.
        val uiTags = setOf("div", "section", "main", "article", "aside", "header", "footer", "nav", "canvas", "svg", "details", "table", "form", "video", "iframe")
        val uiRegion = uiTags.joinToString(", ")
        val embeddedUi = document.select(uiRegion).isNotEmpty() && document.select("style, script, link[rel=stylesheet]").isNotEmpty()
        run {
            val nodes = mutableListOf<TextNode>()
            NodeTraversor.traverse(object : NodeVisitor {
                override fun head(node: org.jsoup.nodes.Node, depth: Int) { if (node is TextNode) nodes += node }
                override fun tail(node: org.jsoup.nodes.Node, depth: Int) = Unit
            }, document.body())
            var closingQuote: Char? = null
            nodes.forEach { node ->
                val parent = node.parent() as? Element ?: return@forEach
                val ancestors = listOf(parent) + parent.parents()
                if (ancestors.any { it.normalName() in setOf("pre", "code", "script", "style", "textarea") || it.normalName() in uiTags }) return@forEach
                val parts = mutableListOf<org.jsoup.nodes.Node>()
                var run = StringBuilder()
                var runDialogue = closingQuote != null
                fun flush() { if (run.isNotEmpty()) { parts += if (runDialogue) Element("span").addClass("room-dialogue").text(run.toString()) else TextNode(run.toString()); run = StringBuilder() } }
                node.wholeText.forEach { char ->
                    val closes = char == closingQuote
                    if (closingQuote == null && char in "“「\"") {
                        flush()
                        closingQuote = when (char) { '“' -> '”'; '「' -> '」'; else -> char }
                        runDialogue = true
                    }
                    run.append(char)
                    if (closes) { flush(); closingQuote = null; runDialogue = false }
                }
                flush()
                parts.forEach { node.before(it) }; node.remove()
            }
        }
        document.head().prependElement("meta").attr("name", "viewport").attr("content", "width=device-width, initial-scale=1, maximum-scale=1")
        document.head().prependElement("meta").attr("charset", "utf-8")
        val remote = if (allowRemote) " https:" else ""
        document.head().prependElement("meta").attr("http-equiv", "Content-Security-Policy").attr("content", "default-src 'none'; script-src 'unsafe-inline' 'unsafe-eval' data: blob: https://mio.local$remote; style-src 'unsafe-inline' https://mio.local$remote; img-src data: blob: https://mio.local$remote; font-src data: https://mio.local$remote; media-src data: blob:$remote; connect-src data: blob:$remote; worker-src data: blob:$remote; frame-src $frameSources; object-src 'none'; form-action 'none'; base-uri 'none'")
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
        val typography = baseTypography(profile, family) + """
            time.room-scene-time{display:grid;gap:.3em;margin:.8em 0;padding:.65em .85em;border-inline-start:3px solid #b6a3be;background:rgba(237,231,241,.75);border-radius:.35em;text-indent:0;font-size:.9em;line-height:1.45;overflow-wrap:anywhere;}
            .room-dialogue{color:${profile.dialogueColor};font-weight:${profile.dialogueWeight};}
            em,i{color:${profile.italicColor};font-weight:${profile.italicWeight};}
            strong,b{color:${profile.boldColor};font-weight:${profile.boldWeight};}
            em strong,strong em{font-style:italic;font-weight:${profile.boldWeight};text-decoration:none;}
            h1,h2,h3,h4,h5,h6{line-height:1.5;margin:1em 0 .65em;text-indent:0;font-weight:${profile.boldWeight};}
            h1{font-size:1.65em;} h2{font-size:1.45em;} h3{font-size:1.25em;} h4{font-size:1.1em;} h5,h6{font-size:1em;}
            h1 em,h2 em,h3 em,h4 em,h5 em,h6 em{font-style:italic;}
            img,video,canvas,svg{max-width:100%;} img{height:auto;}
            pre{white-space:pre-wrap;background:rgba(237,231,241,.65);padding:12px;border-radius:12px;text-indent:0;}
            code{font-family:monospace;font-size:.9em;} blockquote{margin:12px 0;padding-left:12px;border-left:2px solid #B39AC7;}
            table{border-collapse:collapse;width:100%;} td,th{border:1px solid #D8CCDF;padding:6px;}
            a{color:#765579;} hr{border:0;border-top:1px solid #D8CCDF;} input,button,select,textarea{font:inherit;max-width:100%;}
        """
        document.head().prependElement("style").attr("id", "room-reading-style").appendText("$fontCss\n$typography")
        document.head().prependElement("script").append("Object.defineProperty(window,'RTCPeerConnection',{value:undefined,writable:false,configurable:false});Object.defineProperty(window,'webkitRTCPeerConnection',{value:undefined,writable:false,configurable:false});")
        if (bridgeScript.isNotBlank()) {
            document.head().appendElement("script").attr("id", "mio-tavern-bridge").append(Regex("</script", RegexOption.IGNORE_CASE).replace(bridgeScript) { "<\\/script" })
        }
        if (allowRemote && moduleScripts.isNotEmpty()) {
            // Card scripts and their imported modules expect the same globals a SillyTavern
            // extension environment provides. They are loaded locally by the WebView cache/CDN.
            listOf(
                "https://cdn.jsdelivr.net/npm/jquery@3.7.1/dist/jquery.min.js",
                "https://cdn.jsdelivr.net/npm/js-yaml@4.1.0/dist/js-yaml.min.js",
                "https://cdn.jsdelivr.net/npm/vue@3.5.13/dist/vue.global.prod.js",
                "https://cdn.jsdelivr.net/npm/zod@3.23.8/lib/index.umd.js",
            ).forEach { url -> document.head().appendElement("script").attr("src", url) }
            document.head().appendElement("script").append("window.YAML=window.YAML||window.jsyaml;")
            document.head().appendElement("script").append(
                "window.z=window.z||window.Zod;(function(z){if(!z)return;" +
                    "if(z.looseObject===undefined)z.looseObject=function(shape){return z.object(shape).passthrough()};" +
                    "if(z.ZodObject&&!z.ZodObject.prototype.loose)z.ZodObject.prototype.loose=function(){return this.passthrough()};" +
                    "if(z.ZodType&&!z.ZodType.prototype.prefault)z.ZodType.prototype.prefault=function(v){return this.default(v)};" +
                    "})(window.z);"
            )
        }
        if (allowRemote && moduleScripts.isNotEmpty()) {
            document.head().appendElement("script").attr("type", "module").append(
                "import * as m from 'https://cdn.jsdelivr.net/npm/zod@4.1.12/+esm';" +
                    "const api=m.z||(m.default&&m.default.z)||m;window.z=Object.assign({},api,{z:api,default:m});"
            )
        }
        moduleScripts.forEach { script ->
            document.head().appendElement("script").attr("type", "module").attr("data-mio-plugin", "card")
                .append(Regex("</script", RegexOption.IGNORE_CASE).replace(script) { "<\\/script" })
        }
        cardHeadScripts.forEach { document.head().appendChild(it) }
        // Keep reading typography after all model styles, including those merged into the body.
        if (!embeddedUi) document.body().appendElement("style").attr("id", "room-reading-guard").appendText(baseTypography(profile, family))
        if (embeddedUi && document.body().children().any { it.normalName() == "p" && it.text().isNotBlank() }) {
            document.body().appendElement("style").append("""
                html body { font-family:$family !important; }
                body > p { font-family:$family !important; color:${profile.textColor} !important; }
            """.trimIndent())
        }
        if (bodyHtml.isNotBlank()) document.body().append(bodyHtml)
        return "<!doctype html>\n" + document.outerHtml()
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
