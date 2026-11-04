package room.mios

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.UUID

val codec = Json { ignoreUnknownKeys = true; encodeDefaults = true }
fun newId() = UUID.randomUUID().toString()

@Serializable data class Character(
    val id: String = newId(), val name: String = "", val description: String = "",
    val personality: String = "", val scenario: String = "", val greeting: String = "",
    val examples: String = "", val initials: String = "", val tint: Int = 0,
    val systemPrompt: String = "", val postHistoryInstructions: String = "",
    val creatorNotes: String = "", val creator: String = "", val characterVersion: String = "",
    val tags: List<String> = emptyList(), val alternateGreetings: List<String> = emptyList(),
    val book: JsonObject = JsonObject(emptyMap()), val cardData: JsonObject = JsonObject(emptyMap()),
    val avatarPng: String = "",
)
@Serializable data class Persona(val id: String = newId(), val name: String = "我", val description: String = "", val avatarPng: String = "")
@Serializable data class PromptEntry(
    val id: String = newId(), val name: String = "新条目", val content: String = "",
    val role: String = "system", val enabled: Boolean = true, val marker: Boolean = false,
    val optionName: String = "", val group: String = "", val exclusive: Boolean = false,
    val depth: Int = -1,
    val order: Int = 100, val extra: JsonObject = JsonObject(emptyMap()),
)
@Serializable data class Preset(val id: String = newId(), val name: String = "新的预设", val entries: List<PromptEntry> = emptyList(),
    val regexScripts: List<JsonObject> = emptyList(), val source: JsonObject = JsonObject(emptyMap()))
@Serializable data class Message(val id: String = newId(), val role: String, val text: String, val time: Long = System.currentTimeMillis(), val status: String = "complete", val edited: Boolean = false, val sequence: Long = 0, val speakerName: String = "")
@Serializable data class Story(
    val id: String = newId(), val characterId: String, val title: String,
    val personaId: String = "self", val presetId: String = "rong-rhea-v8",
    val options: Map<String, Map<String, Boolean>> = emptyMap(),
    val messages: List<Message> = emptyList(), val draft: String = "",
    val updated: Long = System.currentTimeMillis(), val pinned: Boolean = false,
    val lastOpened: Long = 0,
    val memoryEnabled: Boolean? = null,
)
@Serializable data class Memory(
    val id: String = newId(), val storyId: String, val content: String,
    val sourceIds: List<String> = emptyList(), val pinned: Boolean = false,
    val vector: List<Float> = emptyList(), val fingerprint: String = "",
    val kind: String = "manual", val title: String = "手动记忆", val segmentId: String? = null,
    val sources: List<MemorySource> = emptyList(), val sourceHash: String = "", val vectorHash: String = "",
    val valid: Boolean = true, val disabled: Boolean = false, val manual: Boolean = true,
    val factType: String = "", val subject: String = "", val predicate: String = "", val evidence: String = "", val verifiedEvidence: Boolean = false,
    val segmentIds: List<String> = emptyList(), val created: Long = System.currentTimeMillis(),
)
@Serializable data class AppData(
    val version: Int = 1, val characters: List<Character> = emptyList(),
    val personas: List<Persona> = listOf(Persona("self", "我", "由我决定自己的言行，不代替我做选择。")),
    val presets: List<Preset> = listOf(defaultPreset()), val stories: List<Story> = emptyList(),
    val memories: List<Memory> = emptyList(),
    val memorySegments: List<MemorySegment> = emptyList(), val memoryRuns: List<MemoryRun> = emptyList(),
    val avatarLibrary: List<String> = emptyList(),
    val characterOrder: List<String> = emptyList(),
    val characterSort: String = "manual",
    val characterTags: List<String> = emptyList(),
    val activePersonaId: String = "self",
    val bundledPresetVersion: Int = 0,
    val bundledMioAvatarVersion: Int = 0,
)
@Serializable data class AiChannel(val id: String = "deepseek", val name: String = "DeepSeek", val provider: String = "deepseek",
    val baseUrl: String = "https://api.deepseek.com", val model: String = "", val models: List<String> = emptyList(),
    val temperature: Double = 0.8, val topP: Double = 1.0, val maxTokens: Int = 2048, val contextChars: Int = 32000, val reasoningEnabled: Boolean = false)
@Serializable data class Settings(
    val baseUrl: String = "https://api.deepseek.com", val model: String = "",
    val temperature: Double = 0.8, val topP: Double = 1.0, val maxTokens: Int = 2048,
    val contextChars: Int = 32000, val fontSize: Float = 18f, val lineHeight: Float = 1.85f,
    val memoryEnabled: Boolean = false, val reasoningEnabled: Boolean = false,
    val embeddingUrl: String = "https://open.bigmodel.cn/api/paas/v4/embeddings",
    val embeddingModel: String = "embedding-3", val dimensions: Int = 512, val recallCount: Int = 5,
    val activeChannelId: String = "deepseek", val channels: List<AiChannel> = emptyList(),
    val readingProfiles: List<ReadingProfile> = emptyList(), val activeReadingProfileId: String = "default",
    val readingBackgrounds: List<ReadingBackground> = emptyList(),
    val readingFonts: List<ReadingFont> = emptyList(),
    val homeHero: HomeHeroPreferences = HomeHeroPreferences(),
    val embeddingSendDimensions: Boolean = true, val memoryChunkChars: Int = 2200,
    val memoryRetrievalTimeoutMs: Long = 650, val memoryTokenBudget: Int = 4000, val memoryAutoOrganize: Boolean = true,
    val summaryUseChatModel: Boolean = true, val summaryUrl: String = "https://api.deepseek.com", val summaryModel: String = "deepseek-flash",
) { fun fingerprint() = "$embeddingUrl|$embeddingModel|$dimensions" }

fun Settings.withChannel(channel: AiChannel) = copy(activeChannelId = channel.id, baseUrl = channel.baseUrl, model = channel.model, temperature = channel.temperature, topP = channel.topP, maxTokens = channel.maxTokens, contextChars = channel.contextChars, reasoningEnabled = channel.reasoningEnabled)
fun AppData.latestStory(characterId: String) = stories.filter { it.characterId == characterId }.maxByOrNull { maxOf(it.updated, it.lastOpened) }

fun defaultPreset() = Preset("gentle", "细语 · 沉浸叙事", listOf(
    PromptEntry("main", "主提示词", "你是一位细腻的角色扮演创作者。保持人物设定与剧情连贯，使用自然的中文。描述场景与人物的动作、对白，不代替用户决定言行。"),
    PromptEntry("personaDescription", "用户角色", marker = true),
    PromptEntry("worldInfoBefore", "World Info (before)", marker = true),
    PromptEntry("charDescription", "角色设定", marker = true),
    PromptEntry("charPersonality", "角色性格", marker = true),
    PromptEntry("scenario", "故事背景", marker = true),
    PromptEntry("worldInfoAfter", "World Info (after)", marker = true),
    PromptEntry("dialogueExamples", "对话示例", marker = true),
    PromptEntry("detail", "环境与感官", "用适量的光影、声音和动作细节表现氛围，避免重复堆砌形容词。", optionName = "细腻描写"),
    PromptEntry("slow", "叙事节奏", "放慢叙事，专注眼前的互动，为用户留下回应空间。", optionName = "慢节奏", group = "节奏", exclusive = true),
    PromptEntry("forward", "推进故事", "适度推进情节，带来一个自然的新变化，但不替用户做决定。", enabled = false, optionName = "推进剧情", group = "节奏", exclusive = true),
    PromptEntry("chatHistory", "聊天历史", marker = true),
    PromptEntry("nsfw", "Auxiliary Prompt", ""),
    PromptEntry("enhanceDefinitions", "Enhance Definitions", "", enabled = false),
    PromptEntry("jailbreak", "Post-History Instructions", ""),
), source = JsonObject(mapOf("name" to JsonPrimitive("细语 · 沉浸叙事"))))

fun sampleData(): AppData {
    val character = Character("mio", "Mio", "独立书店的店主，温柔沉静，善于倾听。喜欢雨天、旧书和植物。", "细心，克制，偶尔有一点幽默。", "初秋的傍晚，你推开街角书店的门。雨刚停，窗边亮着一盏灯。", "门上的风铃轻轻响了一声。\n\nMio 从书页间抬起眼，替你把窗边的椅子拉开。\n\n“雨停了。要不要坐一会儿？我刚好泡了茶。”", tint = 0)
    return AppData(characters = listOf(character), stories = listOf(Story("sample", character.id, "雨后的书店", messages = listOf(Message("opening", "assistant", character.greeting)))))
}

/** Fill the bundled character once, without changing a user's chosen portrait or restoring deleted characters. */
fun AppData.withBundledMioAvatar(avatar: String): AppData = if (bundledMioAvatarVersion >= 1) this else copy(
    characters = characters.map { if (it.id == "mio" && it.avatarPng.isBlank()) it.copy(avatarPng = avatar) else it },
    bundledMioAvatarVersion = 1
)
