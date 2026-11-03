package room.mios

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class AiClient(private val http: OkHttpClient = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(false).followSslRedirects(false).build()) {
    @Volatile private var current: Call? = null
    @Volatile private var queryCall: Call? = null
    fun stop() { current?.cancel(); queryCall?.cancel() }
    suspend fun models(baseUrl: String, key: String): List<String> = withContext(Dispatchers.IO) {
        val base = baseUrl.trim().trimEnd('/').removeSuffix("/chat/completions").removeSuffix("/models")
        val validation = request("$base/models", key, buildJsonObject {})
        http.newCall(validation.newBuilder().get().build()).execute().use { response ->
            check(response.isSuccessful) { "拉取模型失败（HTTP ${response.code}）" }
            val root = codec.parseToJsonElement(response.body?.string() ?: error("模型列表为空")).jsonObject
            val models = root["data"]?.jsonArray?.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.contentOrNull }?.filter { it.isNotBlank() }?.distinct()?.sorted() ?: error("无法识别模型列表")
            require(models.isNotEmpty()) { "此渠道没有可用模型，可手动填写模型名称" }
            models
        }
    }
    private fun request(url: String, key: String, payload: JsonObject): Request {
        require(url.startsWith("https://") && java.net.URI(url).host != null && java.net.URI(url).userInfo == null) { "请填写有效的 HTTPS API 地址" }
        require(key.isNotBlank()) { "请先在设置中保存 API Key" }
        return Request.Builder().url(url).header("Authorization", "Bearer $key").post(payload.toString().toRequestBody("application/json".toMediaType())).build()
    }
    internal fun chatRequest(settings: Settings, key: String, messages: List<ChatTurn>): Request {
        val base = settings.baseUrl.trim().trimEnd('/').removeSuffix("/chat/completions")
        val prefix = java.net.URI(base).host == "api.deepseek.com" && messages.lastOrNull()?.role == "assistant"
        val payload = buildJsonObject {
            put("model", settings.model); put("stream", true); put("temperature", settings.temperature); put("top_p", settings.topP); put("max_tokens", settings.maxTokens)
            put("messages", JsonArray(messages.mapIndexed { index, turn -> buildJsonObject { put("role", turn.role); put("content", turn.content); if (prefix && index == messages.lastIndex) put("prefix", true) } }))
        }
        val endpoint = if (prefix) "https://api.deepseek.com/beta/chat/completions" else "$base/chat/completions"
        return request(endpoint, key, payload)
    }
    suspend fun chat(settings: Settings, key: String, messages: List<ChatTurn>, onText: suspend (String) -> Unit) = withContext(Dispatchers.IO) {
        val call = http.newCall(chatRequest(settings, key, messages))
        current = call
        try {
            call.execute().use { response ->
                check(response.isSuccessful) { "AI 请求失败（HTTP ${response.code}），请检查地址、密钥与模型。" }
                val source = response.body?.source() ?: error("API 返回空响应")
                val text = StringBuilder(messages.lastOrNull()?.takeIf { it.role == "assistant" }?.content.orEmpty())
                if (response.header("Content-Type").orEmpty().contains("text/event-stream")) {
                    while (!source.exhausted()) {
                        val line = source.readUtf8Line() ?: break
                        if (!line.startsWith("data:")) continue
                        val raw = line.removePrefix("data:").trim()
                        if (raw == "[DONE]") break
                        if (raw.isBlank()) continue
                        val root = codec.parseToJsonElement(raw).jsonObject
                        check(root["error"] == null) { "模型返回错误，已保留接收内容。" }
                        val token = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("delta")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull ?: continue
                        text.append(token); onText(text.toString())
                    }
                } else {
                    val root = codec.parseToJsonElement(source.readUtf8()).jsonObject
                    text.append(root["choices"]?.jsonArray?.firstOrNull()?.jsonObject?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull ?: error("无法识别 API 回复"))
                    onText(text.toString())
                }
                check(text.isNotBlank()) { "模型没有返回正文，请检查模型或重试。" }
            }
        } finally { if (current === call) current = null }
    }
    suspend fun embedding(settings: Settings, key: String, text: String, forQuery: Boolean = false): List<Float> = withContext(Dispatchers.IO) {
        val payload = buildJsonObject { put("model", settings.embeddingModel); put("input", text); put("dimensions", settings.dimensions) }
        val call = http.newBuilder().callTimeout(if (forQuery) 15 else 120, TimeUnit.SECONDS).build().newCall(request(settings.embeddingUrl.trim(), key, payload))
        if (forQuery) queryCall = call
        try { call.execute().use { response ->
            check(response.isSuccessful) { "向量请求失败（HTTP ${response.code}）" }
            val root = codec.parseToJsonElement(response.body?.string() ?: error("空向量响应")).jsonObject
            val vector = root["data"]?.jsonArray?.firstOrNull()?.jsonObject?.get("embedding")?.jsonArray?.map { it.jsonPrimitive.float } ?: error("无法识别向量响应")
            require(vector.size == settings.dimensions && vector.all { it.isFinite() }) { "向量维度与设置不一致" }
            vector
        } } finally { if (queryCall === call) queryCall = null }
    }
}
