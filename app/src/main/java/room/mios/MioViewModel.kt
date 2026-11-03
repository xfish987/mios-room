package room.mios

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.encodeToString

class MioViewModel(application: Application) : AndroidViewModel(application) {
    private val store = LocalStore(application)
    private val client = AiClient()
    val data = store.data.stateIn(viewModelScope, SharingStarted.Eagerly, AppData())
    val settings = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    val ready = MutableStateFlow(false)
    val notice = MutableStateFlow("")
    val runningStory = MutableStateFlow<String?>(null)
    val liveText = MutableStateFlow("")
    val memoryBusy = MutableStateFlow(false)
    val keyStatus = MutableStateFlow(false to false)
    private var stopped = false
    init { action { store.initialize(); val config = store.settings.first(); keyStatus.value = (store.secret("channel_${config.activeChannelId}").isNotBlank() to store.secret("embedding").isNotBlank()); ready.value = true } }
    fun action(block: suspend () -> Unit) { viewModelScope.launch { try { block() } catch (e: CancellationException) { throw e } catch (e: Exception) { notice.value = e.message ?: "操作失败，请重试" } } }
    val modelsBusy = MutableStateFlow(false)
    val modelChoices = MutableStateFlow<List<String>>(emptyList())
    fun activatePersona(id: String) = action { store.update { d -> require(d.personas.any { it.id == id }); d.copy(activePersonaId = id) } }
    fun activateChannel(id: String) = action {
        require(runningStory.value == null) { "请先停止生成" }
        val config = settings.value
        val channel = config.channels.first { it.id == id }
        store.saveSettings(config.withChannel(channel))
        keyStatus.value = store.secret("channel_$id").isNotBlank() to store.secret("embedding").isNotBlank()
        modelChoices.value = channel.models
    }
    fun saveChannel(channel: AiChannel, key: String, done: () -> Unit) = action {
        require(runningStory.value == null) { "请先停止生成" }
        require(channel.name.isNotBlank() && channel.baseUrl.startsWith("https://")) { "请填写渠道名称和 HTTPS 地址" }
        if (key.isNotBlank()) store.setSecret("channel_${channel.id}", key.trim())
        val config = settings.value
        store.saveSettings(config.copy(channels = config.channels.filterNot { it.id == channel.id } + channel).withChannel(channel))
        keyStatus.value = store.secret("channel_${channel.id}").isNotBlank() to store.secret("embedding").isNotBlank()
        modelChoices.value = channel.models
        done()
    }
    fun fetchModels(channel: AiChannel, key: String, done: (List<String>) -> Unit) {
        if (modelsBusy.value) return
        modelsBusy.value = true
        action { try { val rows = client.models(channel.baseUrl, key.ifBlank { store.secret("channel_${channel.id}") }); done(rows) } finally { modelsBusy.value = false } }
    }
    fun importCharacter(bytes: ByteArray) = action { val c = withContext(Dispatchers.Default) { CharacterCards.read(bytes) }; store.update { it.copy(characters = it.characters + c) }; notice.value = "已导入角色卡：${c.name}" }
    fun clearNotice() { notice.value = "" }
    fun saveCharacter(value: Character) = action { require(value.name.isNotBlank()); store.update { it.copy(characters = it.characters.filterNot { c -> c.id == value.id } + value) } }
    fun savePersona(value: Persona) = action { require(value.name.isNotBlank()); store.update { it.copy(personas = it.personas.filterNot { p -> p.id == value.id } + value) } }
    fun savePreset(value: Preset) = action { require(value.name.isNotBlank()); store.update { it.copy(presets = it.presets.filterNot { p -> p.id == value.id } + value) }; notice.value = "预设已保存" }
    fun importPreset(raw: String) = action {
        val preset = PromptEngine.importPreset(raw).copy(id = newId())
        store.update { it.copy(presets = it.presets + preset) }
        notice.value = "已导入 ${preset.entries.size} 个提示词、${preset.regexScripts.size} 条正则。网页脚本保留但不执行。"
    }
    fun openStory(id: String, open: (String) -> Unit) = action {
        store.update { d -> d.copy(stories = d.stories.map { if (it.id == id) it.copy(lastOpened = System.currentTimeMillis()) else it }) }
        open(id)
    }
    fun newStory(character: Character, template: Story? = null, open: (String) -> Unit) = action {
        var count = data.value.stories.count { it.characterId == character.id } + 1
        while (data.value.stories.any { it.characterId == character.id && it.title == "与 ${character.name} 的故事 · $count" }) count++
        val story = Story(characterId = character.id, title = "与 ${character.name} 的故事 · $count", personaId = template?.personaId ?: data.value.activePersonaId.takeIf { id -> data.value.personas.any { it.id == id } } ?: data.value.personas.first().id, presetId = template?.presetId ?: data.value.presets.first().id, options = template?.options ?: emptyMap(), messages = if (character.greeting.isBlank()) emptyList() else listOf(Message(role = "assistant", text = character.greeting)), lastOpened = System.currentTimeMillis())
        store.update { it.copy(stories = it.stories + story) }; open(story.id)
    }
    fun updateStory(id: String, block: (Story) -> Story) = action { store.update { d -> d.copy(stories = d.stories.map { if (it.id == id) block(it) else it }) } }
    fun deleteStory(id: String, done: () -> Unit = {}) = action { require(runningStory.value != id) { "请先停止生成" }; store.update { it.copy(stories = it.stories.filterNot { s -> s.id == id }, memories = it.memories.filterNot { m -> m.storyId == id }) }; done() }
    fun saveSettings(value: Settings, chatKey: String?, embeddingKey: String?) = action {
        require(value.baseUrl.startsWith("https://") && value.embeddingUrl.startsWith("https://")) { "API 地址必须使用 HTTPS" }
        require(value.embeddingModel.isNotBlank()) { "请填写向量模型名称" }
        require(value.temperature in 0.0..2.0 && value.topP in 0.0..1.0 && value.maxTokens in 64..32768 && value.contextChars in 1000..500000) { "生成参数超出范围" }
        require(value.dimensions in 32..8192 && value.recallCount in 1..20) { "记忆参数超出范围" }
        chatKey?.let { store.setSecret("channel_${value.activeChannelId}", it.trim()) }; embeddingKey?.let { store.setSecret("embedding", it.trim()) }
        val channels = value.channels.map { if (it.id == value.activeChannelId) it.copy(baseUrl = value.baseUrl, model = value.model, temperature = value.temperature, topP = value.topP, maxTokens = value.maxTokens, contextChars = value.contextChars) else it }
        store.saveSettings(value.copy(channels = channels))
        keyStatus.value = store.secret("channel_${settings.value.activeChannelId}").isNotBlank() to store.secret("embedding").isNotBlank()
        notice.value = "设置已保存到本机"
    }
    fun stop() { stopped = true; client.stop() }
    fun send(id: String, text: String, regenerate: Boolean = false) {
        if (runningStory.value != null) return
        runningStory.value = id; liveText.value = ""; stopped = false
        action {
            var outputId: String? = null
            var output = ""
            try {
                val config = settings.value
                val key = store.secret("channel_${config.activeChannelId}")
                require(key.isNotBlank()) { "请先到设置 → AI 连接保存 API Key。草稿仍在。" }
                require(config.model.isNotBlank()) { "请先到 AI 连接拉取并选择模型，或手动填写模型名称。" }
                var story = data.value.stories.first { it.id == id }
                if (regenerate) {
                    require(story.messages.any { it.role == "user" }) { "请先发送一条消息" }
                    val lastUserIndex = story.messages.indexOfLast { it.role == "user" }
                    val removed = story.messages.drop(lastUserIndex + 1).map { it.id }.toSet()
                    story = story.copy(messages = story.messages.take(lastUserIndex + 1))
                    store.update { it.copy(memories = it.memories.filterNot { m -> m.sourceIds.any { source -> source in removed } }) }
                } else {
                    require(text.isNotBlank()) { "请先输入内容" }
                    story = story.copy(messages = story.messages + Message(role = "user", text = text.trim()), draft = "")
                }
                val character = data.value.characters.first { it.id == story.characterId }
                val persona = data.value.personas.find { it.id == story.personaId } ?: data.value.personas.first()
                val preset = data.value.presets.find { it.id == story.presetId } ?: data.value.presets.first()
                val query = story.messages.lastOrNull { it.role == "user" }?.text.orEmpty()
                var selected = emptyList<Memory>()
                if (config.memoryEnabled) {
                    val memories = data.value.memories.filter { it.storyId == id }
                    var vector = emptyList<Float>()
                    if (memories.any { it.fingerprint == config.fingerprint() && it.vector.isNotEmpty() }) {
                        try { vector = client.embedding(config, store.secret("embedding"), query, forQuery = true) }
                        catch (e: Exception) { notice.value = "向量检索不可用，本次使用本地关键词记忆。" }
                    }
                    selected = MemoryRanking.rank(memories, query, vector, config.fingerprint(), config.recallCount)
                }
                if (stopped) return@action
                val turns = PromptEngine.build(character, persona, preset, story, config, selected)
                val response = Message(role = "assistant", text = "", status = "running")
                outputId = response.id
                val saved = story.copy(messages = story.messages + response, updated = System.currentTimeMillis())
                store.update { d -> d.copy(stories = d.stories.map { if (it.id == id) saved else it }) }
                var lastPersist = 0L
                client.chat(config, key, turns) { content ->
                    output = content; liveText.value = content
                    if (System.currentTimeMillis() - lastPersist > 600) {
                        persistReply(id, response.id, content, "running"); lastPersist = System.currentTimeMillis()
                    }
                }
                persistReply(id, response.id, output, "complete")
            } catch (e: Exception) {
                outputId?.let { persistReply(id, it, output, if (output.isBlank()) "error" else "partial") }
                notice.value = if (stopped) "已停止，接收到的内容已保存" else (e.message ?: "连接中断，已保留接收到的内容")
            } finally { runningStory.value = null; liveText.value = "" }
        }
    }
    private suspend fun persistReply(storyId: String, messageId: String, text: String, status: String) = store.update { data -> data.copy(stories = data.stories.map { s -> if (s.id != storyId) s else s.copy(messages = s.messages.map { if (it.id == messageId) it.copy(text = text, status = status) else it }) }) }
    fun editMessage(storyId: String, message: Message, text: String?) = action {
        require(runningStory.value != storyId) { "请先停止生成" }
        store.update { d -> d.copy(stories = d.stories.map { s -> if (s.id != storyId) s else s.copy(messages = if (text == null) s.messages.filterNot { it.id == message.id } else s.messages.map { if (it.id == message.id) it.copy(text = text, status = "complete", edited = true) else it }) }, memories = d.memories.filterNot { message.id in it.sourceIds }) }
    }
    fun remember(storyId: String, message: Message) = action { require(message.text.isNotBlank()); store.update { it.copy(memories = it.memories + Memory(storyId = storyId, content = message.text, sourceIds = listOf(message.id))) }; notice.value = "已存为本地记忆，可在故事设置中管理" }
    fun saveMemory(memory: Memory) = action { store.update { it.copy(memories = it.memories.filterNot { m -> m.id == memory.id } + memory.copy(vector = emptyList(), fingerprint = "")) } }
    fun deleteMemory(id: String) = action { store.update { it.copy(memories = it.memories.filterNot { m -> m.id == id }) } }
    fun indexMemories(storyId: String) {
        if (memoryBusy.value) return
        memoryBusy.value = true
        action {
            try {
                val config = settings.value; val key = store.secret("embedding")
                require(key.isNotBlank()) { "请先保存向量 API Key" }
                for (memory in data.value.memories.filter { it.storyId == storyId && (it.vector.isEmpty() || it.fingerprint != config.fingerprint()) }) {
                    val vector = client.embedding(config, key, memory.content)
                    store.update { d -> d.copy(memories = d.memories.map { if (it.id == memory.id && it.content == memory.content) it.copy(vector = vector, fingerprint = config.fingerprint()) else it }) }
                }
                notice.value = "记忆向量已保存到本机"
            } finally { memoryBusy.value = false }
        }
    }
    fun testConnection() {
        if (runningStory.value != null) return
        runningStory.value = "test"
        action { try { client.chat(settings.value.copy(maxTokens = 64), store.secret("channel_${settings.value.activeChannelId}"), listOf(ChatTurn("user", "Reply OK."))) {}; notice.value = "连接成功，模型已返回正文" } finally { runningStory.value = null } }
    }
    fun exportData() = codec.encodeToString(data.value)
    fun restore(raw: String) = action {
        require(runningStory.value == null && !memoryBusy.value) { "请等待当前 API 操作结束" }
        require(raw.length <= 20_000_000) { "备份超过 20 MB" }
        val incoming = codec.decodeFromString<AppData>(raw)
        require(incoming.version == 1 && incoming.personas.isNotEmpty() && incoming.presets.isNotEmpty()) { "不支持的备份格式" }
        require(incoming.stories.all { s -> incoming.characters.any { it.id == s.characterId } }) { "备份中的角色引用不完整" }
        store.update { incoming }; notice.value = "本地备份已恢复；API 密钥保持不变"
    }
    override fun onCleared() { client.stop(); super.onCleared() }
}
