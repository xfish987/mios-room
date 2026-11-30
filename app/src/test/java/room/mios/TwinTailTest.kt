package room.mios

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.MediaType.Companion.toMediaType
import org.junit.Assert.*
import org.junit.Test

class TwinTailTest {
    @Test fun normalStopRepairsOpenFenceAndFilterPreservesPartialText() = runBlocking {
        for (reason in listOf("stop", "content_filter")) {
            var calls = 0
            val http = OkHttpClient.Builder().addInterceptor { chain ->
                calls++
                check(calls <= 2)
                val content = if (calls == 1) "~~~html" else "\n~~~"
                val response = kotlinx.serialization.json.buildJsonObject {
                    put("content", kotlinx.serialization.json.JsonPrimitive(content))
                }
                val body = """{"choices":[{"message":$response,"finish_reason":"$reason"}]}"""
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(body.toResponseBody("application/json".toMediaType())).build()
            }.build()
            val settings = Settings(model = "gemini-test", baseUrl = "https://example.invalid", pluginStates = mapOf("twintail" to true))
            var received = ""
            val outcome = runCatching { AiClient(http).chat(settings, "test", listOf(ChatTurn("user", "test")), storyGeneration = true) { received = it } }
            if (reason == "stop") {
                outcome.getOrThrow()
                assertEquals("~~~html\n~~~", received)
            } else {
                assertTrue(outcome.exceptionOrNull()?.message.orEmpty().contains("过滤"))
                assertEquals(1, calls)
                assertEquals("~~~html", received)
            }
        }
    }

    @Test fun onlyEnabledGeminiContinuesLimitedReply() = runBlocking {
        for ((model, enabled) in listOf("gemini-test" to true, "gemini-test" to false, "other" to true)) {
            var calls = 0
            val http = OkHttpClient.Builder().addInterceptor { chain ->
                calls++
                check(calls <= 2)
                val reason = if (calls == 1) "length" else "stop"
                val data = """data: {"choices":[{"delta":{"content":"$calls"},"finish_reason":"$reason"}]}"""
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .header("Content-Type", "text/event-stream")
                    .body((data + "\n\ndata: [DONE]\n").toResponseBody("text/event-stream".toMediaType())).build()
            }.build()
            var received = ""
            val config = Settings(model = model, baseUrl = "https://example.invalid", pluginStates = mapOf("twintail" to enabled))
            AiClient(http).chat(config, "test", listOf(ChatTurn("user", "测试")), storyGeneration = true) { received = it }
            assertEquals(if (enabled && model == "gemini-test") "12" else "1", received)
        }
    }
}
