package room.mios

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit
import java.net.InetAddress

class LongMemoryRunnerTest {
    @Test fun durableQueueBackoffRetryAndQueryTimeoutFallback() = runBlocking {
        val cert = HeldCertificate.Builder().addSubjectAlternativeName("localhost").addSubjectAlternativeName("127.0.0.1").build()
        val serverTls = HandshakeCertificates.Builder().heldCertificate(cert).build()
        val clientTls = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val server = MockWebServer().apply { useHttps(serverTls.sslSocketFactory(), false); start(InetAddress.getByName("127.0.0.1"), 0) }
        val http = OkHttpClient.Builder().sslSocketFactory(clientTls.sslSocketFactory(), clientTls.trustManager).build()
        val baseUrl = server.url("/v1").newBuilder().host("127.0.0.1").build().toString()
        val embeddingUrl = server.url("/embeddings").newBuilder().host("127.0.0.1").build().toString()
        val config = Settings(baseUrl = baseUrl, model = "summary", memoryEnabled = true, embeddingUrl = embeddingUrl, dimensions = 2, memoryRetrievalTimeoutMs = 100)
        var data = AppData(characters = listOf(Character(id = "c")), stories = listOf(Story(id = "s", characterId = "c", title = "test", messages = listOf(Message(id = "m", role = "user", text = "钥匙交给Mio保管", sequence = 1)))))
        var embeddingEnabled = false
        val runner = LongMemoryRunner({ data }, { transform -> data = transform(data) }, { config }, { if (it == "embedding" && !embeddingEnabled) "" else "mock-secret" }, { false }, AiClient(http), AiClient(http))
        try {
            server.enqueue(MockResponse().setResponseCode(429).setBody("secret-provider-error"))
            runner.organize("s")
            assertEquals("error", data.memorySegments.single().status)
            assertEquals(1, data.memorySegments.single().attempts)
            assertTrue(data.memorySegments.single().nextRetry > System.currentTimeMillis())
            assertFalse(data.memorySegments.single().error.contains("secret-provider-error"))
            assertTrue(data.memories.any { it.kind == "raw" && it.valid })
            val count = server.requestCount
            runner.organize("s")
            assertEquals(count, server.requestCount)
            server.enqueue(MockResponse().setBody("""{"choices":[{"finish_reason":"stop","message":{"content":"{\"title\":\"钥匙\",\"summary\":\"钥匙由Mio保管\"}"}}]}"""))
            runner.organize("s", retry = true)
            assertEquals("complete", data.memorySegments.single().status)
            val summary = data.memories.first { it.kind == "summary" }
            data = data.copy(memories = data.memories.map { if (it.id == summary.id) it.copy(vector = listOf(1f, 0f), vectorHash = LongMemory.contentHash(it), fingerprint = config.fingerprint()) else it })
            embeddingEnabled = true
            server.enqueue(MockResponse().setBodyDelay(500, TimeUnit.MILLISECONDS).setBody("""{"data":[{"embedding":[1,0]}]}"""))
            val (recall, mode) = runner.retrieve("s", "谁保管钥匙")
            assertEquals("keyword-timeout", mode)
            assertTrue(recall.hits.any { it.content.contains("Mio") })
        } finally { runner.close(); server.shutdown() }
    }
}
