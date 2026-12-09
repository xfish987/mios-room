package room.mios

import org.commonmark.node.HtmlBlock
import org.commonmark.parser.block.*
import org.jsoup.parser.Tag

// A standalone card tag occupies one line. Its children still use the normal Markdown parser.
internal class CardWrapperTag(line: String) : AbstractBlockParser() {
    private val tag = HtmlBlock().apply { literal = line }
    override fun getBlock() = tag
    override fun tryContinue(state: ParserState): BlockContinue? = BlockContinue.none()

    companion object : BlockParserFactory {
        private val wrapper = Regex("""</?([A-Za-z][A-Za-z0-9_-]*)>[ \t]*""")
        override fun tryStart(state: ParserState, matched: MatchedBlockParser): BlockStart? {
            val line = state.line.content
            val start = state.nextNonSpaceIndex
            if (state.indent >= 4 || line.getOrNull(start) != '<') return BlockStart.none()
            val match = wrapper.matchEntire(line.subSequence(start, line.length)) ?: return BlockStart.none()
            if (Tag.isKnownTag(match.groupValues[1].lowercase())) return BlockStart.none()
            return BlockStart.of(CardWrapperTag(match.value)).atIndex(line.length)
        }
    }
}
