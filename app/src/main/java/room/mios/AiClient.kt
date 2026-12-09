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
    private class UsageOptionRejected : Exception()
    @Volatile private var current: Call? = null
    @Volatile private var queryCall: Call? = null
    private val stopGeneration = java.util.concurrent.atomic.AtomicLong()
    fun stop() { stopGeneration.incrementAndGet(); current?.cancel(); queryCall?.cancel() }
    suspend fun models(baseUrl: String, key: String): List<String> = withContext(Dispatchers.IO) {
        val base = baseUrl.trim().trimEnd('/').removeSuffix("/chat/completions").removeSuffix("/models")
        val validation = request("$base/models", key, buildJsonObject {})
        http.newCall(validation.newBuilder().get().build()).execute().use { response ->
            if (!response.isSuccessful) throw failure(response.code, "拉取模型失败")
            if (response.header("Content-Type").orEmpty().contains("text/html")) throw webPageInsteadOfApi()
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
    internal fun chatRequest(settings: Settings, key: String, messages: List<ChatTurn>, includeUsage: Boolean = false): Request {
        val base = settings.baseUrl.trim().trimEnd('/').removeSuffix("/chat/completions")
        val prefix = java.net.URI(base).host == "api.deepseek.com" && messages.lastOrNull()?.role == "assistant"
        val payload = buildJsonObject {
            put("model", settings.model); put("stream", true); putGenerationSettings(settings)
            if (includeUsage) put("stream_options", buildJsonObject { put("include_usage", true) })
            val turns = if (settings.deepSeek.jsonOutput && settings.generationControls().name == "DeepSeek")
                listOf(ChatTurn("system", "请以有效 JSON 对象输出回复。")) + messages else messages
            put("messages", JsonArray(turns.mapIndexed { index, turn -> buildJsonObject { put("role", turn.role); put("content", turn.content); if (prefix && index == turns.lastIndex) put("prefix", true) } }))
        }
        val endpoint = if (prefix) "https://api.deepseek.com/beta/chat/completions" else "$base/chat/completions"
        return request(endpoint, key, payload)
    }
    suspend fun chat(settings: Settings, key: String, messages: List<ChatTurn>, storyGeneration: Boolean = false, isStopped: () -> Boolean = { false }, onStats: ((ReplyStats) -> Unit)? = null, onText: suspend (String) -> Unit) = withContext(Dispatchers.IO) {
        val generation = stopGeneration.get()
        fun checkActive() = check(!isStopped() && generation == stopGeneration.get()) { "已停止生成" }
        val protect = storyGeneration && PluginManifests.enabled(settings, "twintail") &&
            (settings.model.substringAfterLast('/').startsWith("gemini-", ignoreCase = true) ||
                java.net.URI(settings.baseUrl).host.equals("generativelanguage.googleapis.com", ignoreCase = true))
        val startedAt = System.nanoTime()
        var combinedTokens: Int? = 0
        var continued = false
        var previous = ""
        var turns = messages
        var attempt = 0
        var requestUsage = onStats != null && settings.activeReadingProfile().showReplyTokens
        while (true) {
            var reportedTokens: Int? = null
            val call = http.newCall(chatRequest(settings, key, turns, requestUsage))
            current = call
            try {
                checkActive()
                var limited = false
                var received = ""
                call.execute().use { response ->
                    if (requestUsage && response.code in listOf(400, 422) &&
                        Regex("stream_options|include_usage", RegexOption.IGNORE_CASE).containsMatchIn(response.peekBody(4096).string())) {
                        throw UsageOptionRejected()
                    }
                    if (!response.isSuccessful) throw failure(response.code, "AI 请求失败")
                    if (response.header("Content-Type").orEmpty().contains("text/html")) throw webPageInsteadOfApi()
                    val source = response.body?.source() ?: error("API 返回空响应")
                    val prefix = if (continued) previous else messages.lastOrNull()?.takeIf { it.role == "assistant" }?.content.orEmpty()
                    val text = StringBuilder(prefix)
                    var hasBody = false
                    var matchingPrefix = protect && !continued && prefix.isNotEmpty()
                    var matched = 0
                    suspend fun appendContent(token: String) {
                        var body = token
                        if (matchingPrefix) {
                            var i = 0
                            while (i < token.length && matched < prefix.length && token[i] == prefix[matched]) { i++; matched++ }
                            if (matched == prefix.length) {
                                body = token.substring(i)
                                matchingPrefix = false
                            } else if (i == token.length) return
                            else {
                                body = prefix.take(matched) + token.substring(i)
                                matchingPrefix = false
                            }
                        }
                        text.append(body)
                        hasBody = hasBody || body.isNotBlank()
                        if (hasBody && body.isNotEmpty()) onText(text.toString())
                    }
                    suspend fun flushPrefix() {
                        if (matchingPrefix && matched > 0) {
                            matchingPrefix = false
                            appendContent(prefix.take(matched))
                        }
                    }
                    if (response.header("Content-Type").orEmpty().contains("text/event-stream")) {
                        var ended = false
                        while (!source.exhausted()) {
                            val line = source.readUtf8Line() ?: break
                            if (!line.startsWith("data:")) continue
                            val raw = line.removePrefix("data:").trim()
                            if (raw == "[DONE]") {
                                flushPrefix()
                                limited = limited || protect && unfinishedBlock(text)
                                ended = true
                                break
                            }
                            if (raw.isBlank()) continue
                            val root = codec.parseToJsonElement(raw).jsonObject
                            sseError(root)?.let { stream ->
                                // A transient overload before any text can be retried once without duplicating content.
                                if (storyGeneration && stream.retryable && text.length == prefix.length && attempt == 0) throw RetryStream(stream)
                                throw IllegalStateException(if (text.isNotBlank()) "${stream.reason}，已保留接收内容。" else "${stream.reason}，请重试或更换模型。")
                            }
                            (root["usage"] as? JsonObject)?.get("completion_tokens")?.jsonPrimitive?.intOrNull?.let { reportedTokens = it }
                            val choice = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject ?: continue
                            choice["delta"]?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull?.let { token ->
                                appendContent(token)
                            }
                            val finish = choice["finish_reason"]?.jsonPrimitive?.contentOrNull
                            if (protect && !finish.isNullOrBlank()) {
                                flushPrefix()
                                limited = finish == "length" || (finish == "stop" && unfinishedBlock(text))
                                check(limited || finish == "stop") { finishNotice(finish) }
                                ended = true
                            }
                        }
                        flushPrefix()
                        check(!protect || ended) { "连接提前关闭，已保留收到的正文。" }
                    } else {
                        val root = codec.parseToJsonElement(source.readUtf8()).jsonObject
                        sseError(root)?.let { stream -> throw IllegalStateException("${stream.reason}，请重试或更换模型。") }
                        (root["usage"] as? JsonObject)?.get("completion_tokens")?.jsonPrimitive?.intOrNull?.let { reportedTokens = it }
                        val choice = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                        val content = choice?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
                        if (content != null) {
                            appendContent(content)
                            flushPrefix()
                        }
                        if (protect) {
                            val reason = choice?.get("finish_reason")?.jsonPrimitive?.contentOrNull
                            limited = reason == "length" || ((reason == null || reason == "stop") && unfinishedBlock(text))
                            check(reason == null || limited || reason == "stop") { finishNotice(reason.orEmpty()) }
                        }
                        check(content != null) { "无法识别 API 回复" }
                    }
                    received = text.toString()
                    check(!continued || text.length > prefix.length) { "续写没有返回正文，已保留前段。" }
                    check(received.substring(prefix.length).isNotBlank()) { "模型没有返回正文，请检查模型或重试。" }
                }
                combinedTokens = combinedTokens?.let { prior -> reportedTokens?.let { prior + it } }
                if (limited) {
                    check(!continued) { "续写仍未完整结束，已保留收到的正文。" }
                    check(!call.isCanceled()) { "已停止生成" }
                    previous = received
                    val base = if (messages.lastOrNull()?.role == "assistant") messages.dropLast(1) else messages
                    turns = base + ChatTurn("assistant", previous) + ChatTurn("user", "从刚才中断处继续同一条回复，沿用原有格式，直接输出剩余部分。")
                    check(turns.sumOf { it.content.length.toLong() } <= settings.contextChars) { "续写超过上下文预算，已保留前段正文。" }
                    continued = true
                    continue
                }
                checkActive()
                onStats?.invoke(ReplyStats(combinedTokens, (System.nanoTime() - startedAt) / 1_000_000L))
                return@withContext
            } catch (_: UsageOptionRejected) {
                requestUsage = false
            } catch (retry: RetryStream) {
                attempt++
                kotlinx.coroutines.delay(retry.error.retryAfterMs.coerceIn(300L, 5_000L))
            } finally { if (current === call) current = null }
        }
    }
    private fun finishNotice(reason: String) = when (reason.lowercase()) {
        "content_filter", "safety", "blocklist", "prohibited_content" -> "渠道过滤了本次回复，已保留收到的正文。"
        else -> "渠道提前结束了回复，已保留收到的正文。"
    }

    private fun unfinishedBlock(text: CharSequence): Boolean {
        var fence = ""
        for (line in text.lineSequence()) {
            val trimmed = line.trimStart()
            if (trimmed.length < 3 || trimmed.first() !in "`~") continue
            val marker = trimmed.takeWhile { it == trimmed.first() }.toString()
            if (marker.length < 3) continue
            if (fence.isEmpty()) fence = marker
            else if (marker.startsWith(fence) && trimmed.drop(marker.length).isBlank()) fence = ""
        }
        return fence.isNotEmpty()
    }
    suspend fun embedding(settings: Settings, key: String, text: String, forQuery: Boolean = false): List<Float> = withContext(Dispatchers.IO) {
        val payload = buildJsonObject { put("model", settings.embeddingModel); put("input", text); if (settings.embeddingSendDimensions) put("dimensions", settings.dimensions) }
        val call = http.newBuilder().callTimeout(if (forQuery) settings.memoryRetrievalTimeoutMs else 120000, TimeUnit.MILLISECONDS).build().newCall(request(settings.embeddingUrl.trim(), key, payload))
        if (forQuery) queryCall = call
        try { call.execute().use { response ->
            check(response.isSuccessful) { "向量请求失败（HTTP ${response.code}）" }
            val root = codec.parseToJsonElement(response.body?.string() ?: error("空向量响应")).jsonObject
            val vector = root["data"]?.jsonArray?.firstOrNull()?.jsonObject?.get("embedding")?.jsonArray?.map { it.jsonPrimitive.float } ?: error("无法识别向量响应")
            require(vector.size == settings.dimensions && vector.all { it.isFinite() }) { "向量维度与设置不一致" }
            normalizeVector(vector, settings.dimensions)
        } } finally { if (queryCall === call) queryCall = null }
    }
    suspend fun embeddings(settings: Settings, key: String, texts: List<String>): List<List<Float>> = withContext(Dispatchers.IO) {
        require(texts.isNotEmpty() && texts.size <= 3)
        val payload = buildJsonObject { put("model", settings.embeddingModel); put("input", JsonArray(texts.map(::JsonPrimitive))); if (settings.embeddingSendDimensions) put("dimensions", settings.dimensions) }
        val call = http.newCall(request(settings.embeddingUrl, key, payload)); current = call
        try { call.execute().use { response ->
            check(response.isSuccessful) { "向量请求失败（HTTP ${response.code}）" }
            val values = codec.parseToJsonElement(response.body?.string() ?: error("空向量响应")).jsonObject["data"]?.jsonArray?.map { it.jsonObject }?.sortedBy { it["index"]?.jsonPrimitive?.int ?: -1 } ?: error("向量响应格式不正确")
            require(values.size == texts.size) { "向量响应条目数不一致" }
            values.mapIndexed { index, item -> require(item["index"]?.jsonPrimitive?.int == index) { "向量响应序号不一致" }; normalizeVector(item["embedding"]!!.jsonArray.map { it.jsonPrimitive.float }, settings.dimensions) }
        } } finally { if (current === call) current = null }
    }
    suspend fun summarize(settings: Settings, key: String, raw: String): MemorySummary = withContext(Dispatchers.IO) {
        val base = settings.baseUrl.trim().trimEnd('/').removeSuffix("/chat/completions")
        val prompt = MEMORY_SUMMARY_PROMPT
        val payload = buildJsonObject {
            put("model", settings.model); put("stream", false)
            val controls = settings.generationControls()
            put(if (controls.completionTokens) "max_completion_tokens" else "max_tokens", 2200)
            if (controls.sampling && (controls.temperatureAllowed || controls.name == "DeepSeek")) put("temperature", 0)
            put("response_format", buildJsonObject { put("type", "json_object") })
            if (controls.name == "DeepSeek") put("thinking", buildJsonObject { put("type", "disabled") })
            put("messages", JsonArray(listOf(buildJsonObject { put("role", "system"); put("content", prompt) }, buildJsonObject { put("role", "user"); put("content", raw) })))
        }
        val call = http.newBuilder().callTimeout(90, TimeUnit.SECONDS).build().newCall(request("$base/chat/completions", key, payload)); current = call
        try { call.execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("总结请求失败（HTTP ${response.code}）：${httpHint(response.code)}，原文已保留")
            val choice = codec.parseToJsonElement(response.body?.string() ?: error("总结响应为空")).jsonObject["choices"]?.jsonArray?.firstOrNull()?.jsonObject ?: error("总结响应格式不正确")
            require(choice["finish_reason"]?.jsonPrimitive?.content == "stop") { "总结未完整生成，原文已保留" }
            val text = choice["message"]?.jsonObject?.get("content")?.jsonPrimitive?.content?.trim() ?: error("总结正文为空")
            val json = if (text.startsWith("```")) text.substringAfter('\n').substringBeforeLast("```").trim() else text
            codec.decodeFromString<MemorySummary>(json).also(LongMemory::validate)
        } } finally { if (current === call) current = null }
    }
    private data class StreamError(val reason: String, val retryable: Boolean, val retryAfterMs: Long)
    private class RetryStream(val error: StreamError) : Exception(error.reason)
    private fun sseError(root: JsonObject): StreamError? {
        val error = root["error"] ?: return null
        // Some OpenAI-compatible relays send "error": null on healthy chunks; only a real error stops the stream.
        if (error is JsonNull) return null
        val obj = error as? JsonObject
        val detail = (obj?.str("code").orEmpty()).ifBlank { obj?.str("type").orEmpty() }.take(60)
        val retryable = obj?.bool("retryable") ?: false
        val retryAfter = ((obj?.get("retry_after_seconds") as? JsonPrimitive)?.longOrNull ?: 2L) * 1000L
        val hint = when (detail.lowercase()) {
            "insufficient_quota", "insufficient_balance", "quota_exceeded" -> "账户额度不足"
            "rate_limit_exceeded", "rate_limit", "too_many_requests" -> "请求过于频繁，请稍后重试"
            "context_length_exceeded", "invalid_request_error" -> "请求参数或上下文不被模型接受"
            "model_not_found", "model_not_available" -> "模型不存在或不可用"
            "content_filter" -> "内容被模型安全策略拦截"
            "capacity_saturated", "server_error", "service_unavailable", "overloaded" -> "模型服务繁忙，请稍后重试"
            else -> ""
        }
        val retry = retryable || detail.lowercase() in setOf("capacity_saturated", "server_error", "service_unavailable", "overloaded")
        return StreamError(if (hint.isNotBlank()) "模型返回错误：$hint" else "模型返回错误，流式响应被中止", retry, retryAfter)
    }
    private fun failure(code: Int, action: String) = IllegalStateException("$action（HTTP $code）：${httpHint(code)}")
    private fun httpHint(code: Int) = when (code) {
        401 -> "API Key 无效或已失效，请重新保存密钥。"
        403 -> "请求被拒绝，请确认密钥有访问权限，且地址以 /v1 结尾。"
        400 -> "请求参数不被该模型接受（个别新模型只接受默认温度 / Top P），请调整生成参数后重试。"
        404 -> "接口路径或模型不存在，请确认地址以 /v1 结尾，并与拉取到的模型名称完全一致。"
        429 -> "请求过于频繁或额度已用尽，请稍后重试。"
        in 500..599 -> "上游服务暂时不可用（如账号额度耗尽），请稍后重试或改用其他模型。"
        else -> "请检查地址、密钥与模型。"
    }
    private fun webPageInsteadOfApi() = IllegalStateException("接口返回的是网页而不是 API 数据，请确认 API 地址（通常以 /v1 结尾）。")
    private fun normalizeVector(vector: List<Float>, dimensions: Int): List<Float> {
        require(vector.size == dimensions && vector.all { it.isFinite() }) { "向量维度与设置不一致" }
        val norm = kotlin.math.sqrt(vector.sumOf { it.toDouble() * it })
        require(norm > 0 && norm.isFinite()) { "向量内容为空或不正确" }
        return vector.map { (it / norm).toFloat() }
    }
}
