package room.mios

import kotlinx.serialization.json.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatPersistenceRegressionTest {
    @Test fun repeatedCandidateSelectsMatchingIndex() {
        val message = Message(role = "assistant", text = "B", variants = listOf("A", "B"), variantIndex = 1)
        val reroll = message.withGeneratedVariant("A")
        assertEquals(reroll.text, reroll.variants[reroll.variantIndex])
    }

    @Test fun repeatedChannelChangesAndReloadKeepGenerationSettings() {
        val a = AiChannel(id = "a", model = "A1")
        val b = AiChannel(id = "b", model = "B1")
        var config = Settings().withChannel(a)
        assertEquals(4096, config.maxTokens)
        config = config.withSavedGeneration(config.copy(maxTokens = 8192, contextChars = 50000, temperature = 1.2, topP = .76))
        config = config.withChannel(b)
        assertEquals(4096, config.maxTokens)
        config = config.withSavedGeneration(config.copy(maxTokens = 2048, contextChars = 62000))
        repeat(12) { i ->
            val first = i % 2 == 0
            val channel = if (first) a else b
            config = codec.decodeFromString<Settings>(codec.encodeToString(config.withChannel(channel.copy(model = "model" + i))))
            val bytes = okio.Buffer()
            AiClient().chatRequest(config, "test", listOf(ChatTurn("user", "你好"))).body!!.writeTo(bytes)
            val payload = codec.parseToJsonElement(bytes.readUtf8()).jsonObject
            assertEquals(if (first) 8192 else 2048, payload["max_tokens"]!!.jsonPrimitive.int)
            assertEquals(if (first) 50000 else 62000, config.contextChars)
            assertEquals(if (first) 1.2 else .8, config.temperature, .00001)
            assertEquals(if (first) .76 else 1.0, config.topP, .00001)
        }
    }

    @Test fun editedSeventhReplySurvivesReloadAndRoundTrip() {
        val replies = (1..7).map { "reply $it" }
        val oldSave = Message(role = "assistant", text = "edited seventh", edited = true, variants = replies, variantIndex = 6)
        val loaded = codec.decodeFromString<Message>(codec.encodeToString(oldSave))
        assertEquals("edited seventh", loaded.steppedVariant(-1).steppedVariant(1).historyText())
    }

    @Test fun alternateOpeningEditSurvivesSwitchAndReload() {
        val choices = listOf("first", "second")
        val message = Message(role = "assistant", text = "first").selectOpening(choices, 1).copy(text = "my second", edited = true)
        val first = message.selectOpening(choices, 0)
        assertEquals("first", first.text)
        assertEquals("my second", codec.decodeFromString<Message>(codec.encodeToString(first)).selectOpening(choices, 1).text)
    }
}
