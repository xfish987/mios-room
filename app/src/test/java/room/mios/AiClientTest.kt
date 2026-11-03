package room.mios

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
    @Test fun sseAccumulatesOnlyVisibleContent() = runBlocking {
        server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody("data: {\"choices\":[{\"delta\":{\"reasoning_content\":\"private\"}}]}\n\ndata: {\"choices\":[{\"delta\":{\"content\":\"你好\"}}]}\n\ndata: {\"choices\":[{\"delta\":{\"content\":\"，Mio\"}}]}\n\ndata: [DONE]\n\n"))
        val chunks = mutableListOf<String>()
        client.chat(Settings(baseUrl = url("/v1")), "test-key", listOf(ChatTurn("user", "hello"))) { chunks += it }
        assertEquals(listOf("你好", "你好，Mio"), chunks)
        assertEquals("/v1/chat/completions", server.takeRequest().path)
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
}
