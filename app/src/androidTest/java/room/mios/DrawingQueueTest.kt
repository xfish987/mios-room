package room.mios

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.buildJsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class DrawingQueueTest {
    @Test fun failedItemDoesNotBlockLaterLinesAndHistoryCanBeRestored() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.cacheDir, newId()).apply { mkdirs() }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        try {
            val base = File(dir, "test.png")
            val image = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
            val bytes = java.io.ByteArrayOutputStream().apply { image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, this) }.toByteArray()
            var count = 0
            val queue = DrawingQueue(scope, { "test" }) { _, _, _ ->
                if (++count == 2) error("fixture failure")
                bytes
            }
            val batch = listOf(1, 2, 3, 1).map { line ->
                DrawingTask(base, line, "第 $line 行", "https://test.invalid/".toHttpUrl(), "test", buildJsonObject {})
            }
            withContext(Dispatchers.Main) { queue.add(batch) }
            val finished = withTimeout(10000) { queue.tasks.first { it.size == 4 && it.none { t -> t.state in listOf("等待中","绘制中") } } }
            assertEquals(listOf("已完成","绘图失败","已完成","已完成"), finished.map { it.state })
            val history = PaintAlbum.history(base)
            assertEquals(3, history.size)
            val old = history.first { it.line == 1 && it !in PaintAlbum.active(base) }
            PaintAlbum.select(base, old)
            val frames = PaintAlbum.active(base)
            assertTrue(old in frames)
            val source = "第一行\n第二行\n第三行"
            val doc = org.jsoup.Jsoup.parse(ReaderDocument.html(PaintAlbum.illustrated(source, source, frames), ReadingProfile()))
            assertEquals(2, doc.select("p img").size)
            assertEquals("第一行", (doc.selectFirst("p img")!!.previousSibling() as org.jsoup.nodes.TextNode).text())
        } finally {
            scope.cancel()
            dir.deleteRecursively()
        }
    }
}
