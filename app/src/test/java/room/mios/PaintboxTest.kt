package room.mios

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class PaintboxTest {
    @Test fun providersSendTextAndReadTheirImageFormats() {
        val encoded = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jZQAAAABJRU5ErkJggg=="
        val png = Base64.getDecoder().decode(encoded)
        val archive = ByteArrayOutputStream()
        ZipOutputStream(archive).use { it.putNextEntry(ZipEntry("image.png")); it.write(png) }
        MockWebServer().use { server ->
            for (provider in PaintProvider.entries) {
                val body = Paintbox.payload(provider, provider.model, "窗边的猫", "blur")
                val response = if (provider == PaintProvider.NAI) MockResponse().setBody(Buffer().write(archive.toByteArray()))
                    else MockResponse().setBody("""{"data":[{"b64_json":"$encoded"}]}""")
                server.enqueue(response)
                val path = Paintbox.address(provider, provider.endpoint).encodedPath
                assertArrayEquals(png, Paintbox.generate(server.url(path), "test", body))
                val request = server.takeRequest()
                assertEquals("POST", request.method)
                assertEquals("Bearer test", request.getHeader("Authorization"))
                assertEquals("窗边的猫", codec.parseToJsonElement(request.body.readUtf8()).let {
                    (it as kotlinx.serialization.json.JsonObject).str(if (provider == PaintProvider.NAI) "input" else "prompt")
                })
            }
        }
        assertFalse(PluginManifests.enabled(codec.decodeFromString<Settings>("{}"), "witch-paintbox"))
    }
}
