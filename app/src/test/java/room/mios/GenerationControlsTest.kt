package room.mios

import kotlinx.serialization.json.*
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class GenerationControlsTest {
    private val base = Settings(baseUrl = "https://proxy.invalid/v1", activeChannelId = "proxy",
        maxTokens = 4096, temperature = 1.6, topP = .8, topKByChannel = mapOf("proxy" to 40))
    private fun body(settings: Settings): JsonObject {
        val bytes = Buffer()
        AiClient().chatRequest(settings, "test", listOf(ChatTurn("user", "你好"))).body!!.writeTo(bytes)
        return codec.parseToJsonElement(bytes.readUtf8()).jsonObject
    }
    @Test fun internalTextIgnoresStoryFormatAndSummaryUsesSelectedChannel() {
        val selected = AiChannel(id = "memory", baseUrl = base.baseUrl, model = "o3", maxTokens = 8192)
        val story = base.copy(channels = listOf(selected), deepSeek = DeepSeekOptions(stopText = "CHAT", jsonOutput = true))
        val route = SummaryRoute(selected.baseUrl, "channel_memory", selected.model)
        val memory = story.forSummary(route).forInternalText()
        assertEquals("memory", memory.activeChannelId)
        assertEquals(8192, memory.maxTokens)
        val classifier = body(story.copy(model = "deepseek-flash").forInternalText())
        assertFalse("response_format" in classifier)
        assertFalse("stop" in classifier)
        assertTrue(story.deepSeek.jsonOutput)
    }

    @Test fun deepSeekEffortSamplingAndSavedOptionsMatchEachMode() {
        val flash = AiChannel(id = "flash", model = "deepseek-flash")
        val pro = AiChannel(id = "pro", model = "deepseek-v4-pro")
        val initial = Settings().withChannel(flash)
        val options = DeepSeekOptions(effort = "max", stopText = "结束\n尾声", jsonOutput = true)
        val saved = initial.withSavedGeneration(initial.copy(deepSeek = options, topP = .3, maxTokens = 393216))
        val active = saved.withChannel(pro)
        assertEquals("high", body(active)["reasoning_effort"]!!.jsonPrimitive.content)
        assertFalse("top_p" in body(active))
        val restored = active.withChannel(flash)
        val request = body(restored)
        assertEquals("max", request["reasoning_effort"]!!.jsonPrimitive.content)
        assertEquals(.95, request["top_p"]!!.jsonPrimitive.double, 0.0)
        assertEquals(2, request["stop"]!!.jsonArray.size)
        assertEquals("json_object", request["response_format"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertFalse("temperature" in request)
        val direct = body(restored.copy(reasoningEnabled = false, temperature = 1.35))
        assertEquals(1.35, direct["temperature"]!!.jsonPrimitive.double, 0.0)
        assertFalse("reasoning_effort" in direct)
        assertFalse("top_p" in direct)
        assertTrue("temperature" in direct)
        assertTrue("top_p" in body(active.copy(reasoningEnabled = false)))
        assertTrue(runCatching { options.copy(stopText = "字".repeat(171)).validate() }.isFailure)
    }

    @Test fun deepSeekChannelUsesSavedEffortForAnAliasedModelOnAProxy() {
        val channel = AiChannel(id = "proxy", provider = "deepseek", baseUrl = base.baseUrl, model = "story-model")
        val initial = base.withChannel(channel)
        val edited = initial.copy(deepSeek = initial.deepSeek.copy(effort = "max"))
        val saved = initial.withSavedGeneration(edited)
        assertEquals("DeepSeek", saved.generationControls().name)
        assertEquals("max", body(saved)["reasoning_effort"]!!.jsonPrimitive.content)
        assertFalse("reasoning_effort" in body(saved.copy(reasoningEnabled = false)))
    }

    @Test fun reasoningUsesCorrectLengthAndSamplingFields() {
        val o3 = body(base.copy(model = "o3"))
        assertEquals(4096, o3["max_completion_tokens"]!!.jsonPrimitive.int)
        assertTrue(listOf("max_tokens","temperature","top_p","top_k").none(o3::containsKey))
        val ds = body(base.copy(baseUrl = "https://api.deepseek.com", model = "deepseek-chat", reasoningEnabled = true))
        assertEquals("enabled", ds["thinking"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        assertFalse("temperature" in ds)
        assertTrue("temperature" in body(base.copy(model = "gpt-5.2")))
    }
    @Test fun claudeRespectsModelSamplingLimits() {
        val c = base.copy(model = "anthropic/claude-sonnet-4-5")
        assertFalse("temperature" in body(c))
        val temperatureOnly = body(c.copy(topP = 1.0))
        assertEquals(1.0, temperatureOnly["temperature"]!!.jsonPrimitive.double, 0.0)
        assertFalse("top_p" in temperatureOnly)
        assertFalse("top_k" in body(c.copy(model = "claude-opus-4-7")))
    }
    @Test fun compatibleExtensionsRequireExplicitChannelValue() {
        val gemini = base.copy(model = "google/gemini-2.5-pro")
        assertEquals(40, body(gemini)["top_k"]!!.jsonPrimitive.int)
        assertFalse("top_k" in body(gemini.copy(activeChannelId = "other")))
        assertFalse("top_k" in body(gemini.copy(baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai")))
        val alias = base.copy(model = "my-alias", channels = listOf(AiChannel(id = "proxy", baseUrl = base.baseUrl, provider = "custom", parameterFamily = "claude")))
        assertEquals("Claude", alias.generationControls().name)
    }
}
