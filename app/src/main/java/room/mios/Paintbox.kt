package room.mios

import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.InputStream
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

internal enum class PaintProvider(val title: String, val endpoint: String, val model: String) {
    GPT("GPT 图像", "https://api.openai.com/v1/images/generations", "gpt-image-1"),
    NAI("NovelAI", "https://image.novelai.net/ai/generate-image", "nai-diffusion-5-full")
}

internal object Paintbox {
    private val http = OkHttpClient.Builder().followRedirects(false).retryOnConnectionFailure(false)
        .callTimeout(5, TimeUnit.MINUTES).readTimeout(5, TimeUnit.MINUTES).build()

    fun address(provider: PaintProvider, input: String): HttpUrl {
        val url = input.trim().toHttpUrl()
        require(url.isHttps && url.username.isEmpty() && url.password.isEmpty() && url.fragment == null && url.query == null) { "请输入 HTTPS 接口地址" }
        val path = url.encodedPath.trimEnd('/')
        val suffix = if (provider == PaintProvider.NAI) "/ai/generate-image" else "/images/generations"
        val base = path.ifEmpty { if (provider == PaintProvider.GPT) "/v1" else "" }
        return url.newBuilder().encodedPath(if (base.endsWith(suffix)) base else base + suffix).build()
    }

    fun payload(provider: PaintProvider, model: String, prompt: String, negative: String) = buildJsonObject {
        require(prompt.isNotBlank() && model.isNotBlank()) { "请填写模型和提示词" }
        put("model", model.trim())
        if (provider == PaintProvider.GPT) {
            put("prompt", prompt); put("n", 1); put("size", "1024x1536"); put("quality", "auto"); put("output_format", "png")
        } else {
            val v5 = model.startsWith("nai-diffusion-5")
            val medium = model.trim() == "nai-diffusion-5-full-medium"
            val undesired = if (medium) "lowres, artistic error, film grain, scan artifacts, worst quality, bad quality, jpeg artifacts, very displeasing, chromatic aberration, dithering, halftone, screentone, multiple views, logo, too many watermarks, negative space, blank page" else negative
            put("input", prompt); put("action", "generate")
            putJsonObject("parameters") {
                put("params_version", if (v5) 4 else 3); put("width", 832); put("height", 1216)
                put("steps", if (medium) 14 else 28); put("scale", 5); put("sampler", "k_euler_ancestral"); put("noise_schedule", "karras")
                put("seed", kotlin.random.Random.nextLong(1L shl 32)); put("n_samples", 1)
                put("negative_prompt", undesired); put("qualityToggle", false); put("image_format", "png")
                put("cfg_rescale", 0); put("dynamic_thresholding", false); put("uncond_scale", 1)
                if (v5) put("straight_alpha", true)
                if (v5 || model.startsWith("nai-diffusion-4")) {
                    for ((field, caption) in listOf("v4_prompt" to prompt, "v4_negative_prompt" to undesired)) {
                        putJsonObject(field) {
                            putJsonObject("caption") { put("base_caption", caption); putJsonArray("char_captions") {} }
                            if (field == "v4_prompt") { put("use_coords", false); put("use_order", true) }
                            else put("legacy_uc", false)
                        }
                    }
                    put("use_coords", false); putJsonArray("characterPrompts") {}
                }
            }
        }
    }

    private fun InputStream.limited(): ByteArray {
        val buffer = ByteArray(8192)
        val out = java.io.ByteArrayOutputStream()
        while (true) {
            val n = read(buffer)
            if (n < 0) break
            require(out.size() + n <= 32 * 1024 * 1024) { "图片响应超过 32 MB" }
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    private fun fetch(request: Request): ByteArray = http.newCall(request).execute().use {
        check(it.isSuccessful) { "图像服务返回 HTTP ${it.code}" }
        it.body?.byteStream()?.limited() ?: error("图像响应为空")
    }

    fun generate(url: HttpUrl, key: String, body: JsonObject): ByteArray {
        val request = Request.Builder().url(url).header("Authorization", "Bearer $key")
            .post(body.toString().toRequestBody("application/json".toMediaType())).build()
        return image(fetch(request))
    }

    internal fun image(bytes: ByteArray): ByteArray {
        if (bytes.take(2) == listOf(80.toByte(), 75.toByte())) {
            ZipInputStream(bytes.inputStream()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: error("压缩包中没有图片")
                    if (!entry.isDirectory && entry.name.substringAfterLast('.').lowercase() in setOf("png", "webp", "jpg", "jpeg")) return zip.limited()
                }
            }
        }
        if (bytes.firstOrNull()?.toInt()?.and(255) in setOf(137, 255, 82)) return bytes
        val item = codec.parseToJsonElement(bytes.decodeToString()).jsonObject["data"]?.jsonArray?.firstOrNull()?.jsonObject ?: error("未收到图片")
        val value = item.str("b64_json").ifBlank { item.str("url") }
        if (value.startsWith("https://")) return fetch(Request.Builder().url(value).build())
        return Base64.getMimeDecoder().decode(value.substringAfter("base64,"))
    }
}
