package room.mios

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Opt-in only: ephemeral credentials supplied to private app storage, never APK assets. */
class LiveMemoryApiTest {
    @Test fun explicitLiveChatSummaryEmbeddingAndHybridRecall() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val credentials = File(context.filesDir, "qa-live-credentials.json")
        assumeTrue("No local credentials: live API test skipped", credentials.exists())
        val values = codec.parseToJsonElement(credentials.readText()).jsonObject
        credentials.delete()
        val chatKey = values.getValue("chat").jsonPrimitive.content
        val embeddingKey = values.getValue("embedding").jsonPrimitive.content
        val api = AiClient()
        try {
            val models = api.models("https://api.deepseek.com", chatKey)
            val model = models.firstOrNull { it == "deepseek-flash" } ?: models.firstOrNull { it.contains("flash") } ?: models.first()
            val config = Settings(model = model, maxTokens = 256, memoryEnabled = true, dimensions = 512, memoryRetrievalTimeoutMs = 1500)
            var text = ""
            api.chat(config, chatKey, listOf(ChatTurn("user", "只回复：连接成功。"))) { text = it }
            assertTrue(text.isNotBlank())
            val message = Message(id = "live-source-1", role = "user", text = "我叫小兰，对花生过敏。我把铜钥匙交给Mio保管，约好周三在旧书店见面。", sequence = 1)
            var data = LongMemory.archive(AppData(characters = listOf(Character(id = "live-char", name = "Mio")), stories = listOf(Story(id = "live-story", characterId = "live-char", title = "接口验收", messages = listOf(message), memoryEnabled = true))), "live-story", config, true)
            val result = api.summarize(config, chatKey, data.memorySegments.single().rawText)
            data = LongMemory.applySummary(data, data.memorySegments.single().id, result)
            assertEquals("complete", data.memorySegments.single().status)
            assertTrue(data.memories.any { it.kind == "fact" && it.verifiedEvidence })
            val runner = LongMemoryRunner({ data }, { transform -> data = transform(data) }, { config }, { if (it == "embedding") embeddingKey else chatKey }, { false })
            try {
                runner.rebuildIndex("live-story")
                assertTrue(data.memories.filter { it.kind != "chapter" }.all { it.vector.size == 512 })
                val (recall, mode) = runner.retrieve("live-story", "钥匙现在由谁保管？")
                assertTrue(recall.hits.isNotEmpty())
                assertTrue(mode in setOf("hybrid", "keyword-timeout"))
                assertTrue(recall.memories.any { it.content.contains("钥匙") })
                val (cached, _) = runner.retrieve("live-story", "钥匙现在由谁保管？")
                assertTrue(cached.hits.isNotEmpty())
            } finally { runner.close() }
        } finally { api.stop(); credentials.delete() }
    }
}
