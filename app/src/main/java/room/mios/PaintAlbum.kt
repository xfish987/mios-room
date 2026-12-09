package room.mios

import android.graphics.BitmapFactory
import java.io.File
import java.util.UUID
import org.commonmark.node.Paragraph
import org.commonmark.node.AbstractVisitor
import org.commonmark.parser.Parser
import org.commonmark.parser.IncludeSourceSpans

internal data class PaintFrame(val line: Int, val file: File)

internal object PaintAlbum {
    private val parser = Parser.builder().includeSourceSpans(IncludeSourceSpans.BLOCKS).build()

    fun lines(text: String): Map<Int, String> {
        val source = text.lines()
        val result = sortedMapOf<Int, String>()
        parser.parse(text).accept(object : AbstractVisitor() {
            override fun visit(paragraph: Paragraph) {
                for (span in paragraph.sourceSpans) {
                    val line = source[span.lineIndex]
                    if (line.isNotBlank() && !line.trimStart().startsWith("<")) result[span.lineIndex + 1] = line
                }
            }
        })
        return result
    }

    fun history(base: File): List<PaintFrame> {
        val folder = File(base.parentFile, base.nameWithoutExtension)
        val frames = folder.listFiles().orEmpty().mapNotNull { file ->
            if (!file.isFile || file.extension != "png") return@mapNotNull null
            file.name.substringBefore('_').toIntOrNull()?.let { PaintFrame(it, file) }
        }
        return (frames + listOfNotNull(base.takeIf { it.isFile }?.let { PaintFrame(0, it) }))
            .sortedWith(compareByDescending<PaintFrame> { it.file.lastModified() }.thenByDescending { it.file.name })
    }

    @Synchronized fun active(base: File): List<PaintFrame> = history(base).groupBy { it.line }.map { (line, frames) ->
        val selected = android.util.AtomicFile(File(base.parentFile, "${base.nameWithoutExtension}/$line.active"))
        val name = runCatching { selected.openRead().bufferedReader().use { it.readLine() } }.getOrNull()
        frames.firstOrNull { it.file.name == name } ?: frames.first()
    }

    @Synchronized fun select(base: File, frame: PaintFrame) {
        val folder = File(base.parentFile, base.nameWithoutExtension).apply { mkdirs() }
        val pointer = android.util.AtomicFile(File(folder, "${frame.line}.active"))
        val stream = pointer.startWrite()
        try {
            stream.write(frame.file.name.toByteArray())
            pointer.finishWrite(stream)
        } catch (e: Exception) { pointer.failWrite(stream); throw e }
    }

    fun save(base: File, line: Int, bytes: ByteArray) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0 && bounds.outWidth.toLong() * bounds.outHeight <= 10_000_000) { "图片尺寸无效" }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: error("无法解码图片")
        val folder = File(base.parentFile, base.nameWithoutExtension).apply { mkdirs() }
        val target = File(folder, "${line}_${UUID.randomUUID()}.png")
        val temp = File.createTempFile("drawing-", ".part", folder)
        try {
            temp.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
            android.system.Os.rename(temp.path, target.path)
            select(base, PaintFrame(line, target))
        } finally { bitmap.recycle(); temp.delete() }
    }

    fun illustrated(raw: String, readable: String, frames: List<PaintFrame>): String {
        if (frames.isEmpty()) return readable
        val source = raw.lines()
        val displayed = readable.lines()
        val sameText = raw == readable
        val eligible = if (sameText) emptyMap() else lines(readable)
        val images = mutableMapOf<Int, String>()
        var tail = ""
        for (frame in frames) {
            val tag = """<img style="display:block;max-width:100%;height:auto" alt="正文插图" src="https://mio.local/paintbox/${frame.file.name}">"""
            if (frame.line == 0) { tail = "\n\n$tag"; continue }
            val index = frame.line - 1
            val original = source.getOrNull(index) ?: continue
            val position = if (sameText) index else {
                if (source.count { it == original } != 1) continue
                displayed.indices.singleOrNull { displayed[it] == original } ?: continue
            }
            if (!sameText && !eligible.containsKey(position + 1)) continue
            images[position] = tag
        }
        return displayed.mapIndexed { index, line -> line + images[index].orEmpty() }.joinToString("\n") + tail
    }
}
