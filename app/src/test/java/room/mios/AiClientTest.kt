package room.mios

import kotlinx.serialization.json.*
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*

class AiClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: AiClient
    @Before fun setup() {
        val cert = HeldCertificate.Builder().addSubjectAlternativeName("localhost").build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(cert).build()
        val clientTls = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        server = MockWebServer(); server.useHttps(serverTls.sslSocketFactory(), false); server.start()
        client = AiClient(OkHttpClient.Builder().sslSocketFactory(clientTls.sslSocketFactory(), clientTls.trustManager).followRedirects(false).followSslRedirects(false).build())
    }
    @After fun teardown() { server.shutdown() }
    private fun url(path: String) = server.url(path).newBuilder().host("localhost").build().toString()
    @Test fun reasoningCanBeDisabledAndIsChannelSpecific() {
        fun body(settings: Settings): String { val b = okio.Buffer(); client.chatRequest(settings, "test", listOf(ChatTurn("user", "hi"))).body!!.writeTo(b); return b.readUtf8() }
        assertTrue(body(Settings(reasoningEnabled = false)).contains("\"thinking\":{\"type\":\"disabled\"}"))
        assertTrue(body(Settings().withChannel(AiChannel(reasoningEnabled = true))).contains("\"thinking\":{\"type\":\"enabled\"}"))
        assertFalse(body(Settings(baseUrl = url("/"))).contains("thinking"))
    }
    @Test fun batchEmbeddingsValidateIndexDimensionsNormalizeAndCanOmitDimensions() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"data":[{"index":1,"embedding":[0,2]},{"index":0,"embedding":[3,0]}]}"""))
        val vectors = client.embeddings(Settings(embeddingUrl = url("/embeddings"), dimensions = 2, embeddingSendDimensions = false), "test", listOf("甲", "乙"))
        assertEquals(listOf(listOf(1f, 0f), listOf(0f, 1f)), vectors)
        assertFalse(server.takeRequest().body.readUtf8().contains("dimensions"))
        server.enqueue(MockResponse().setBody("""{"data":[{"index":0,"embedding":[0,0]}]}"""))
        assertTrue(runCatching { client.embeddings(Settings(embeddingUrl = url("/embeddings"), dimensions = 2), "test", listOf("甲")) }.isFailure)
    }
    @Test fun summaryRejectsTruncationAndAcceptsValidatedJson() = runBlocking {
        val text = """{"title":"约定","summary":"周三碰面","facts":[],"events":[]}"""
        fun reply(reason: String) = kotlinx.serialization.json.buildJsonObject { put("choices", kotlinx.serialization.json.JsonArray(listOf(kotlinx.serialization.json.buildJsonObject { put("finish_reason", kotlinx.serialization.json.JsonPrimitive(reason)); put("message", kotlinx.serialization.json.buildJsonObject { put("content", kotlinx.serialization.json.JsonPrimitive(text)) }) }))) }.toString()
        server.enqueue(MockResponse().setBody(reply("stop")))
        assertEquals("约定", client.summarize(Settings(baseUrl = url("/v1")), "test", "[1] 周三碰面").title)
        assertTrue(server.takeRequest().body.readUtf8().contains("json_object"))
        server.enqueue(MockResponse().setBody(reply("length")))
        assertTrue(runCatching { client.summarize(Settings(baseUrl = url("/v1")), "test", "原文") }.isFailure)
    }
    @Test fun deepseekAssistantPrefillUsesOfficialPrefixProtocol() {
        val request = client.chatRequest(Settings(baseUrl = "https://api.deepseek.com/v1"), "test-key", listOf(ChatTurn("user", "hello"), ChatTurn("assistant", "<story_plot><think>")))
        assertEquals("https://api.deepseek.com/beta/chat/completions", request.url.toString())
        val buffer = okio.Buffer(); request.body!!.writeTo(buffer)
        assertTrue(buffer.readUtf8().contains("\"prefix\":true"))
        val custom = client.chatRequest(Settings(baseUrl = url("/v1")), "test-key", listOf(ChatTurn("assistant", "prefix")))
        assertEquals("/v1/chat/completions", custom.url.encodedPath)
    }
    @Test fun modelsUseChannelEndpointAndAuthorizationAndDeduplicate() = runBlocking {
        server.enqueue(MockResponse().setBody("{\"data\":[{\"id\":\"model-b\"},{\"id\":\"model-a\"},{\"id\":\"model-b\"}]}"))
        assertEquals(listOf("model-a", "model-b"), client.models(url("/v1/chat/completions"), "channel-key"))
        val request = server.takeRequest()
        assertEquals("GET", request.method); assertEquals("/v1/models", request.path); assertEquals("Bearer channel-key", request.getHeader("Authorization"))
    }
    @Test fun modelsFailureDoesNotExposeResponseBody() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("private-key-material"))
        val error = runCatching { client.models(url("/v1"), "channel-secret") }.exceptionOrNull()?.message.orEmpty()
        assertTrue(error.contains("401")); assertFalse(error.contains("private-key-material")); assertFalse(error.contains("channel-secret"))
    }
    @Test fun chatRequestKeepsCardInjectionAfterLatestMessageWithDelayedPreset() = runBlocking {
        val story = Story(characterId = "c", title = "test", messages = listOf(
            Message(role = "assistant", text = "history"), Message(role = "user", text = "latest")
        ))
        val preset = Preset(entries = listOf(PromptEntry("chatHistory", marker = true),
            PromptEntry("userLastReply", marker = true), PromptEntry("extra", content = "preset", depth = 1)))
        val settings = Settings(baseUrl = url("/v1"))
        val payload = """{"prompts":[{"content":"card-injection","role":"system","depth":0}]}"""
        for (prompts in listOf(CardSession.parseInjected(payload), emptyList())) {
            val turns = PromptEngine.build(Character(), Persona(), preset, story, settings, emptyList(), prompts)
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("data: {\"choices\":[{\"delta\":{\"content\":\"ok\"}}]}\n\ndata: [DONE]\n\n"))
            client.chat(settings, "test", turns) {}
            val messages = codec.parseToJsonElement(server.takeRequest().body.readUtf8()).jsonObject.getValue("messages").jsonArray
            val expected = listOf("history", "preset", "latest") + prompts.map { it.content }
            assertEquals(expected, messages.map { it.jsonObject.getValue("content").jsonPrimitive.content })
            if (prompts.isNotEmpty()) assertEquals("system", messages.last().jsonObject.getValue("role").jsonPrimitive.content)
        }
    }

    @Test fun replyStatsUseUsageOnlyChunkAndMeasureTime() = runBlocking {
        val body = listOf("""{"choices":[{"delta":{"content":"正文"}}]}""", """{"choices":[],"usage":{"completion_tokens":27}}""", "[DONE]").joinToString("\n\n") { "data: $it" }
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(body + "\n\n"))
        var stats: ReplyStats? = null
        client.chat(Settings(baseUrl = url("/v1"), readingProfiles = listOf(ReadingProfile(showReplyTokens = true))), "test", listOf(ChatTurn("user", "hello")), onStats = { stats = it }) {}
        assertEquals(27, stats?.tokens)
        assertTrue((stats?.durationMs ?: -1L) >= 0)
        assertTrue(server.takeRequest().body.readUtf8().contains("include_usage"))
    }

    @Test fun sseAccumulatesOnlyVisibleContent() = runBlocking {
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"private\"}}]}\n\ndata: {\"choices\":[{\"delta\":{\"content\":\"你好\"}}]}\n\ndata: {\"choices\":[{\"delta\":{\"content\":\"，Mio\"}}]}\n\ndata: [DONE]\n\n"))
        val chunks = mutableListOf<String>()
        client.chat(Settings(baseUrl = url("/v1")), "test-key", listOf(ChatTurn("user", "hello"))) { chunks += it }
        assertEquals(listOf("你好", "你好，Mio"), chunks)
        assertEquals("/v1/chat/completions", server.takeRequest().path)
    }
    @Test fun sseNullErrorIsNotTreatedAsFailure() = runBlocking {
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("data: {\"choices\":[{\"delta\":{\"content\":\"半句\"}}]}\n\ndata: {\"error\":null,\"choices\":[{\"delta\":{\"content\":\"，完整\"}}]}\n\ndata: [DONE]\n\n"))
        val chunks = mutableListOf<String>()
        client.chat(Settings(baseUrl = url("/v1")), "test-key", listOf(ChatTurn("user", "hello"))) { chunks += it }
        assertEquals(listOf("半句", "半句，完整"), chunks)
    }
    @Test fun sseErrorKeepsPartialTextAndExplainsQuotaWithoutServerBody() = runBlocking {
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("data: {\"choices\":[{\"delta\":{\"content\":\"已经收到的半句\"}}]}\n\ndata: {\"error\":{\"code\":\"insufficient_quota\",\"message\":\"secret-provider-detail\"}}\n\n"))
        val chunks = mutableListOf<String>()
        val error = runCatching { client.chat(Settings(baseUrl = url("/v1")), "test-key", listOf(ChatTurn("user", "hello"))) { chunks += it } }.exceptionOrNull()?.message.orEmpty()
        assertEquals(listOf("已经收到的半句"), chunks)
        assertTrue(error.contains("额度"))
        assertTrue(error.contains("已保留"))
        assertFalse(error.contains("secret-provider-detail"))
    }
    @Test fun transientSseOverloadRetriesOnceBeforeAnyText() = runBlocking {
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("data: {\"error\":{\"code\":\"capacity_saturated\",\"retryable\":true,\"retry_after_seconds\":0}}\n\n"))
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("data: {\"choices\":[{\"delta\":{\"content\":\"重试成功\"}}]}\n\ndata: [DONE]\n\n"))
        val chunks = mutableListOf<String>()
        client.chat(Settings(baseUrl = url("/v1")), "test-key", listOf(ChatTurn("user", "hello")), storyGeneration = true) { chunks += it }
        assertEquals(listOf("重试成功"), chunks)
        assertEquals(2, server.requestCount)
    }
    private val protectedSettings get() = Settings(baseUrl = url("/v1"), model = "gemini-test", pluginStates = mapOf("twintail" to true))
    private val userTurns = listOf(ChatTurn("user", "hello"))

    private fun limitedReply() = MockResponse().setHeader("Content-Type", "text/event-stream")
        .setBody("""data: {"choices":[{"delta":{"content":"first"},"finish_reason":"length"}]}""" + "\n\ndata: [DONE]\n")

    @Test fun fragmentedPresetEchoAppearsOnlyOnce() = runBlocking {
        val chunks = listOf("开", "头", "正文").joinToString("\n\n") { """data: {"choices":[{"delta":{"content":"$it"}}]}""" }
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(chunks + "\n\ndata: [DONE]\n"))
        val updates = mutableListOf<String>()
        client.chat(protectedSettings, "test", userTurns + ChatTurn("assistant", "开头"), true) { updates += it }
        assertEquals(listOf("开头正文"), updates)
    }

    @Test fun missingFinishReasonChecksFenceInBothFormats() = runBlocking {
        for (stream in listOf(true, false)) {
            server.enqueue(if (stream) MockResponse().setHeader("Content-Type", "text/event-stream")
                .setBody("""data: {"choices":[{"delta":{"content":"~~~html"}}]}""" + "\n\ndata: [DONE]\n")
                else MockResponse().setBody("""{"choices":[{"message":{"content":"~~~html"}}]}"""))
            server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"\n~~~"}}]}"""))
            var received = ""
            client.chat(protectedSettings, "test", userTurns, true) { received = it }
            assertEquals("~~~html\n~~~", received)
        }
        assertEquals(4, server.requestCount)
    }

    @Test fun stopAndFinalCommitHaveOneWinnerPerGeneration() {
        val reply = ReplyCommit()
        assertTrue(reply.stop())
        assertFalse(reply.beginCommit())
        reply.reset()
        assertTrue(reply.beginCommit())
        assertFalse(reply.stop())
        assertFalse(reply.stopped)
    }

    @Test fun oversizedContinuationPreservesFirstReplyWithoutSecondRequest() = runBlocking {
        server.enqueue(limitedReply())
        var received = ""
        val error = runCatching { client.chat(protectedSettings.copy(contextChars = 8), "test", userTurns, true) { received = it } }.exceptionOrNull()
        assertTrue(error?.message.orEmpty().contains("上下文预算"))
        assertEquals("first", received)
        assertEquals(1, server.requestCount)
    }

    @Test fun auxiliaryRequestNeverContinuesLimitedReply() = runBlocking {
        server.enqueue(limitedReply())
        client.chat(protectedSettings, "test", userTurns) {}
        assertEquals(1, server.requestCount)
    }

    @Test fun presetAloneCannotCompleteEmptyStream() = runBlocking {
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("data: [DONE]\n"))
        val chunks = mutableListOf<String>()
        val result = runCatching { client.chat(protectedSettings, "test", userTurns + ChatTurn("assistant", "预填"), true) { chunks += it } }
        assertTrue(result.isFailure)
        assertTrue(chunks.isEmpty())
    }

    @Test fun stopBeforeContinuationKeepsRequestCountAtOne() = runBlocking {
        server.enqueue(limitedReply())
        val result = runCatching { client.chat(protectedSettings, "test", userTurns, true) { client.stop() } }
        assertTrue(result.isFailure)
        assertEquals(1, server.requestCount)
    }

    @Test fun persistentSseOverloadFailsWithRetryHint() = runBlocking {
        repeat(2) { server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("data: {\"error\":{\"type\":\"context_length_exceeded\"}}\n\n")) }
        val error = runCatching { client.chat(Settings(baseUrl = url("/v1")), "test-key", listOf(ChatTurn("user", "hello"))) {} }.exceptionOrNull()?.message.orEmpty()
        assertTrue(error.contains("上下文"))
        assertTrue(error.contains("重试"))
    }
    @Test fun redirectsAreRejectedWithoutLeakingAuthorization() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "https://example.com/steal"))
        val result = runCatching { client.chat(Settings(baseUrl = url("/")), "test-key", listOf(ChatTurn("user", "hello"))) {} }
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("302"))
        assertEquals(1, server.requestCount)
    }
    @Test fun embeddingDimensionsAreVerified() = runBlocking {
        server.enqueue(MockResponse().setBody("{\"data\":[{\"embedding\":[1,0,0]}]}"))
        val result = runCatching { client.embedding(Settings(embeddingUrl = url("/embeddings"), dimensions = 2), "test-key", "memory") }
        assertTrue(result.isFailure)
        assertEquals("向量维度与设置不一致", result.exceptionOrNull()?.message)
    }
    @Test fun errorsNeverIncludeServerBodyOrKey() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("sensitive-provider-detail"))
        val result = runCatching { client.chat(Settings(baseUrl = url("/")), "test-secret", listOf(ChatTurn("user", "hello"))) {} }
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("401"))
        assertFalse(result.exceptionOrNull()?.message.orEmpty().contains("test-secret"))
        assertFalse(result.exceptionOrNull()?.message.orEmpty().contains("sensitive-provider-detail"))
    }
    @Test fun httpStatusExplainsLikelyCauseWithoutServerBody() = runBlocking {
        suspend fun chatError(): String = runCatching { client.chat(Settings(baseUrl = url("/v1")), "test-key", listOf(ChatTurn("user", "hi"))) {} }.exceptionOrNull()?.message.orEmpty()
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"error":{"message":"Model \"claude fable 5-2\" is not supported"}}"""))
        val notFound = chatError()
        assertTrue(notFound.contains("404")); assertTrue(notFound.contains("模型")); assertFalse(notFound.contains("not supported"))
        server.enqueue(MockResponse().setResponseCode(503).setBody("upstream detail"))
        val busy = chatError()
        assertTrue(busy.contains("503")); assertTrue(busy.contains("稍后重试")); assertFalse(busy.contains("upstream detail"))
    }
    @Test fun htmlResponsePointsAtWrongBaseUrl() = runBlocking {
        server.enqueue(MockResponse().setHeader("Content-Type", "text/html; charset=utf-8").setBody("<!doctype html><html><body>site</body></html>"))
        val chat = runCatching { client.chat(Settings(baseUrl = url("/")), "test-key", listOf(ChatTurn("user", "hi"))) {} }.exceptionOrNull()?.message.orEmpty()
        assertTrue(chat.contains("网页"))
        server.enqueue(MockResponse().setHeader("Content-Type", "text/html; charset=utf-8").setBody("<html></html>"))
        val models = runCatching { client.models(url("/"), "test-key") }.exceptionOrNull()?.message.orEmpty()
        assertTrue(models.contains("网页"))
    }
}
