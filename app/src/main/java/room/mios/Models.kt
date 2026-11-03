package room.mios

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

val codec = Json { ignoreUnknownKeys = true; encodeDefaults = true }
fun newId() = UUID.randomUUID().toString()

@Serializable data class Character(
    val id: String = newId(), val name: String = "", val description: String = "",
    val personality: String = "", val scenario: String = "", val greeting: String = "",
    val examples: String = "", val initials: String = "", val tint: Int = 0,
)
@Serializable data class Persona(val id: String = newId(), val name: String = "我", val description: String = "")
@Serializable data class PromptEntry(
    val id: String = newId(), val name: String = "新条目", val content: String = "",
    val role: String = "system", val enabled: Boolean = true, val marker: Boolean = false,
    val optionName: String = "", val group: String = "", val exclusive: Boolean = false,
    val depth: Int = -1,
)
@Serializable data class Preset(val id: String = newId(), val name: String = "新的预设", val entries: List<PromptEntry> = emptyList())
@Serializable data class Message(val id: String = newId(), val role: String, val text: String, val time: Long = System.currentTimeMillis(), val status: String = "complete")
@Serializable data class Story(
    val id: String = newId(), val characterId: String, val title: String,
    val personaId: String = "self", val presetId: String = "gentle",
    val options: Map<String, Map<String, Boolean>> = emptyMap(),
    val messages: List<Message> = emptyList(), val draft: String = "",
    val updated: Long = System.currentTimeMillis(), val pinned: Boolean = false,
)
@Serializable data class Memory(
    val id: String = newId(), val storyId: String, val content: String,
    val sourceIds: List<String> = emptyList(), val pinned: Boolean = false,
    val vector: List<Float> = emptyList(), val fingerprint: String = "",
)
@Serializable data class AppData(
    val version: Int = 1, val characters: List<Character> = emptyList(),
    val personas: List<Persona> = listOf(Persona("self", "我", "由我决定自己的言行，不代替我做选择。")),
    val presets: List<Preset> = listOf(defaultPreset()), val stories: List<Story> = emptyList(),
    val memories: List<Memory> = emptyList(),
)
@Serializable data class Settings(
    val baseUrl: String = "https://api.deepseek.com", val model: String = "deepseek-chat",
    val temperature: Double = 0.8, val topP: Double = 1.0, val maxTokens: Int = 2048,
    val contextChars: Int = 32000, val fontSize: Float = 18f, val lineHeight: Float = 1.85f,
    val memoryEnabled: Boolean = false,
    val embeddingUrl: String = "https://open.bigmodel.cn/api/paas/v4/embeddings",
    val embeddingModel: String = "embedding-3", val dimensions: Int = 512, val recallCount: Int = 5,
) { fun fingerprint() = "$embeddingUrl|$embeddingModel|$dimensions" }

fun defaultPreset() = Preset("gentle", "细语 · 沉浸叙事", listOf(
    PromptEntry("main", "主提示词", "你是一位细腻的角色扮演创作者。保持人物设定与剧情连贯，使用自然的中文。描述场景与人物的动作、对白，不代替用户决定言行。"),
    PromptEntry("personaDescription", "用户角色", marker = true),
    PromptEntry("charDescription", "角色设定", marker = true),
    PromptEntry("scenario", "故事背景", marker = true),
    PromptEntry("dialogueExamples", "对话示例", marker = true),
    PromptEntry("detail", "环境与感官", "用适量的光影、声音和动作细节表现氛围，避免重复堆砌形容词。", optionName = "细腻描写"),
    PromptEntry("slow", "叙事节奏", "放慢叙事，专注眼前的互动，为用户留下回应空间。", optionName = "慢节奏", group = "节奏", exclusive = true),
    PromptEntry("forward", "推进故事", "适度推进情节，带来一个自然的新变化，但不替用户做决定。", enabled = false, optionName = "推进剧情", group = "节奏", exclusive = true),
    PromptEntry("chatHistory", "聊天历史", marker = true),
    PromptEntry("userLastReply", "用户最后回复", role = "user", marker = true),
))

fun sampleData(): AppData {
    val character = Character("mio", "Mio", "独立书店的店主，温柔沉静，善于倾听。喜欢雨天、旧书和植物。", "细心，克制，偶尔有一点幽默。", "初秋的傍晚，你推开街角书店的门。雨刚停，窗边亮着一盏灯。", "门上的风铃轻轻响了一声。\n\nMio 从书页间抬起眼，替你把窗边的椅子拉开。\n\n“雨停了。要不要坐一会儿？我刚好泡了茶。”", tint = 0)
    return AppData(characters = listOf(character), stories = listOf(Story("sample", character.id, "雨后的书店", messages = listOf(Message("opening", "assistant", character.greeting)))))
}
