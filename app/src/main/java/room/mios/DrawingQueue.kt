package room.mios

import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.JsonObject
import okhttp3.HttpUrl

internal data class DrawingTask(
    val base: File, val line: Int, val title: String, val url: HttpUrl, val credential: String, val body: JsonObject,
    val id: String = newId(), val state: String = "等待中"
)

internal class DrawingQueue(private val scope: CoroutineScope, private val secret: suspend (String) -> String,
    private val generate: (HttpUrl, String, JsonObject) -> ByteArray = Paintbox::generate) {
    val tasks = MutableStateFlow<List<DrawingTask>>(emptyList())
    private var worker: Job? = null

    fun add(batch: List<DrawingTask>) {
        tasks.value = tasks.value + batch
        if (worker?.isActive == true) return
        worker = scope.launch {
            while (true) {
                val next = tasks.value.firstOrNull { it.state == "等待中" } ?: break
                update(next, "绘制中")
                try {
                    val token = secret(next.credential)
                    check(token.isNotBlank())
                    withContext(Dispatchers.IO) {
                        PaintAlbum.save(next.base, next.line, generate(next.url, token, next.body))
                    }
                    paintRevision.longValue++
                    update(next, "已完成")
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    val reason = e.message?.takeIf { it.matches(Regex("图像服务返回 HTTP [0-9]{3}")) }
                    update(next, reason ?: "绘图失败")
                }
            }
        }
    }

    fun remove(task: DrawingTask) {
        tasks.value = tasks.value.filterNot { it.id == task.id && it.state != "绘制中" }
    }

    fun stopWaiting() { tasks.value = tasks.value.filterNot { it.state == "等待中" } }

    private fun update(task: DrawingTask, state: String) {
        tasks.value = tasks.value.map { if (it.id == task.id) it.copy(state = state) else it }
    }
}
