package room.mios

import kotlinx.serialization.json.*
import java.net.URI

internal data class GenerationControls(
    val name: String, val explanation: String, val temperatureMax: Float = 2f,
    val sampling: Boolean = true, val singleSampler: Boolean = false,
    val topK: Boolean = false, val completionTokens: Boolean = false,
    val temperatureAllowed: Boolean = true, val topPAllowed: Boolean = true, val minP: Double = .05,
)

internal fun Settings.generationControls(): GenerationControls {
    val host = runCatching { URI(baseUrl).host.orEmpty().lowercase() }.getOrDefault("")
    val id = model.substringAfterLast('/').lowercase()
    val channel = channels.firstOrNull { it.id == activeChannelId && it.baseUrl == baseUrl }
    val family = when (channel?.provider) {
        "deepseek" -> "deepseek"
        "custom" -> channel.parameterFamily
        else -> "auto"
    }
    fun matches(name: String, detected: Boolean) = if (family == "auto") detected else name == family
    return when {
        matches("deepseek", host == "api.deepseek.com" || id.startsWith("deepseek")) -> {
            val flash = id == "deepseek-flash"
            val allowP = if (flash) reasoningEnabled else !reasoningEnabled
            GenerationControls("DeepSeek", when {
                flash && reasoningEnabled -> "思考和正文共用回复额度。Top P 可在 0.95 到 1 之间调整。"
                flash -> "直接回答时可以调整温度。此模型的 Top P 固定为 1。"
                reasoningEnabled -> "思考和正文共用回复额度。模型自动控制采样。"
                else -> "直接回答时可以调整温度或 Top P。"
            }, temperatureAllowed = !reasoningEnabled, topPAllowed = allowP, minP = if (flash) .95 else .001)

        }
        matches("gemini", host == "generativelanguage.googleapis.com" || id.startsWith("gemini")) ->
            GenerationControls("Gemini", "温度和 Top P 控制回复变化。启用思考时，回复额度也需要容纳思考内容。",
                topK = host != "generativelanguage.googleapis.com")
        matches("claude", host == "api.anthropic.com" || id.startsWith("claude")) -> {
            val fixed = listOf("claude-opus-4-7", "claude-opus-4-8", "claude-fable").any(id::startsWith)
            val single = listOf("opus-4-1","sonnet-4-5","haiku-4-5","opus-4-5","opus-4-6","sonnet-4-6").any { id.startsWith("claude-" + it) }
            GenerationControls("Claude", when {
                fixed -> "该模型自动决定采样方式。可以调整回复长度和参考的聊天记录。"
                single -> "Top P 小于 1 时使用 Top P，设为 1 时使用温度。"
                else -> "Claude 的温度范围为 0 到 1。"
            }, 1f, sampling = !fixed, singleSampler = single, topK = !fixed && host != "api.anthropic.com")
        }
        matches("openai", host == "api.openai.com" || id.startsWith("gpt-") || Regex("o[134](-.*)?").matches(id)) -> {
            val reasoning = id.startsWith("gpt-5") || Regex("o[134](-.*)?").matches(id)
            val sampling = !reasoning || id == "gpt-5-chat-latest" || (Regex("gpt-5[.][1-4]($|-.*)").matches(id) && !id.contains("chat-latest"))
            GenerationControls("OpenAI", if (!sampling) "回复额度包含推理和正文。使用模型默认采样设置。" else "温度影响用词变化，降低 Top P 会收窄候选词范围。", sampling = sampling, completionTokens = reasoning)
        }
        else -> GenerationControls("自定义兼容渠道", "按服务商支持的范围调整采样参数。", topK = true)
    }
}

internal fun JsonObjectBuilder.putGenerationSettings(settings: Settings) {
    val controls = settings.generationControls()
    put(if (controls.completionTokens) "max_completion_tokens" else "max_tokens", settings.maxTokens)
    if (controls.name == "DeepSeek") {
        settings.deepSeek.validate()
        require(settings.maxTokens in 1..393216) { "DeepSeek 回复上限为 1 到 393216 Tokens" }
        put("thinking", buildJsonObject { put("type", if (settings.reasoningEnabled) "enabled" else "disabled") })
        if (settings.reasoningEnabled) put("reasoning_effort", settings.deepSeek.effort)
        if (settings.deepSeek.jsonOutput) put("response_format", buildJsonObject { put("type", "json_object") })
        val stop = settings.deepSeek.stops()
        if (stop.isNotEmpty()) put("stop", JsonArray(stop.map(::JsonPrimitive)))
    }
    if (!controls.sampling) return
    if (controls.temperatureAllowed && (!controls.singleSampler || settings.topP >= 1.0)) put("temperature", settings.temperature.coerceAtMost(controls.temperatureMax.toDouble()))
    if (controls.topPAllowed && (!controls.singleSampler || settings.topP < 1.0)) put("top_p", settings.topP.coerceAtLeast(controls.minP))
    val k = settings.topKByChannel[settings.activeChannelId] ?: 0
    if (controls.topK && k > 0) put("top_k", k)
}
