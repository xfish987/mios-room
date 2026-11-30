package room.mios

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.jsonObject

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
    val memoryJobStory = MutableStateFlow<String?>(null)
    val summaryKeySaved = MutableStateFlow(false)
    private val memoryRunner = LongMemoryRunner({ store.data.first() }, { change -> store.update(change) }, { store.settings.first() }, { name -> store.secret(name) }, { runningStory.value != null })
    val keyStatus = MutableStateFlow(false to false)
    private val replyCommit = ReplyCommit()
    private val stopped get() = replyCommit.stopped
    /**
     * The mounted story-level card runtime can add system turns to the next request. The reader
     * registers this while a story is open; every send path (input, card button, slash command,
     * regenerate) goes through it so an injection is never dropped.
     */
    @Volatile var promptInjector: (suspend () -> List<InjectedTurn>)? = null
    init { action { withContext(Dispatchers.IO) { store.initialize() }; val config = store.settings.first(); keyStatus.value = (store.secret("channel_${config.activeChannelId}").isNotBlank() to store.secret("embedding").isNotBlank()); summaryKeySaved.value = store.secret("summary").isNotBlank(); ready.value = true } }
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
    fun importCharacter(bytes: ByteArray) = action { val c = withContext(Dispatchers.Default) { CharacterCards.read(bytes).copy(originalCardBase64 = java.util.Base64.getEncoder().encodeToString(bytes)) }; store.update { it.copy(characters = it.characters + c) }; notice.value = "已导入角色卡：${c.name}" }
    fun clearNotice() { notice.value = "" }
    fun updateData(transform: (AppData) -> AppData) = action { store.update(transform) }
    fun copyGlobalBook(book: kotlinx.serialization.json.JsonObject) = action {
        val copy = GlobalWorldBook(book = book, active = false)
        store.update { it.copy(globalWorldBooks = it.globalWorldBooks + copy) }
        notice.value = "已另存到全局世界书，可在设置中启用"
    }
    fun saveCharacter(value: Character) = action { require(value.name.isNotBlank()); store.update { it.copy(characters = if (it.characters.any { c -> c.id == value.id }) it.characters.map { c -> if (c.id == value.id) value else c } else it.characters + value) } }
    fun saveWorkshop(storyId: String, original: Character, draft: WorkshopDraft) = action {
        store.update { data ->
            require(data.stories.any { it.id == storyId && it.characterId == original.id }) { "角色已切换，请重新打开工坊" }
            val current = data.characters.single { it.id == original.id }
            require(current == original) { "角色已变更，请重新读取后保存" }
            val updated = draft.applyTo(current)
            data.copy(characters = data.characters.map { if (it.id == current.id) updated else it })
        }
        notice.value = "工坊修改已写入角色卡"
    }
    fun deleteCharacters(ids: Set<String>) = action {
        val affected = data.value.stories.filter { it.characterId in ids }.map { it.id }
        if (runningStory.value in affected) stop()
        if (memoryJobStory.value in affected) memoryRunner.pause()
        store.update { it.withoutCharacters(ids) }
    }
    fun savePersona(value: Persona) = action { require(value.name.isNotBlank()); store.update { it.copy(personas = it.personas.filterNot { p -> p.id == value.id } + value) } }
    fun savePreset(value: Preset) = action { require(value.name.isNotBlank()); store.update { it.copy(presets = it.presets.filterNot { p -> p.id == value.id } + value) }; notice.value = "预设已保存" }
    fun importPreset(raw: String) = action {
        val preset = PromptEngine.importPreset(raw).copy(id = newId())
        store.update { it.copy(presets = it.presets + preset) }
        notice.value = "已导入 ${preset.entries.size} 个提示词、${preset.regexScripts.size} 条正则。正文 HTML 本地渲染，脚本可运行；无宿主 API、联网或文件访问。"
    }
    fun hideRecent(story: Story) = action {
        store.update { data ->
            val now = System.currentTimeMillis()
            data.copy(characters = data.characters.map { character ->
                when {
                    character.id != story.characterId -> character
                    story.mode == "chat" -> character.copy(hiddenRecentChatAt = now)
                    else -> character.copy(hiddenRecentBookAt = now)
                }
            })
        }
    }
    fun openStory(id: String, open: (String) -> Unit) = action {
        open(id)
        store.update { d -> d.copy(stories = d.stories.map { if (it.id == id) it.copy(lastOpened = System.currentTimeMillis()) else it }) }
    }
    fun newStory(character: Character, template: Story? = null, mode: String = "book", open: (String) -> Unit) = action {
        val isChat = mode == "chat"
        var count = data.value.stories.count { it.characterId == character.id && it.mode == mode } + 1
        val baseTitle = if (isChat) "与 ${character.name} 的聊天" else "与 ${character.name} 的故事"
        while (data.value.stories.any { it.characterId == character.id && it.title == "$baseTitle · $count" }) count++
        val bookPresetId = data.value.bookStoryPresetId(template)
        val presetId = data.value.newStoryPresetId(mode, template)
        val options = template?.options ?: emptyMap()
        val story = Story(characterId = character.id, title = "$baseTitle · $count", personaId = template?.personaId ?: data.value.activePersonaId.takeIf { id -> data.value.personas.any { it.id == id } } ?: data.value.personas.first().id, presetId = presetId, options = options, bookPresetId = if (isChat) bookPresetId else "", memoryEnabled = template?.memoryEnabled, messages = if (isChat || character.greeting.isBlank()) emptyList() else listOf(Message(role = "assistant", text = character.greeting, sequence = 1, speakerName = character.name)), lastOpened = System.currentTimeMillis(), mode = mode, created = System.currentTimeMillis()).withPresetMode()
        store.update { it.copy(stories = it.stories + it.applyRememberedPreset(story)) }; open(story.id)
    }
    /** Preserve explicit choices; repair legacy/missing chat presets and synchronize Meowssiah format. */
    fun syncStoryMode(id: String) = action {
        store.update { data ->
            val story = data.stories.firstOrNull { it.id == id } ?: return@update data
            val next = data.applyRememberedPreset(data.syncedStoryMode(story))
            if (next == story) data else data.copy(stories = data.stories.map { if (it.id == id) next else it })
        }
    }
    fun selectPreset(id: String, presetId: String, done: () -> Unit = {}) = action {
        store.update { data ->
            val story = data.stories.first { it.id == id }
            val remembered = story.options + data.rememberedOptions
            val next = data.copy(lastPresetId = presetId, rememberedOptions = remembered)
            next.copy(stories = data.stories.map { if (it.id == id) next.applyRememberedPreset(it) else it })
        }
        done()
    }

    fun toggleOption(id: String, preset: Preset, entry: PromptEntry, enabled: Boolean) = action {
        store.update { data ->
            val story = data.stories.first { it.id == id }
            val base = data.applyRememberedPreset(story, preset.id)
            val next = PromptEngine.toggle(base, preset, entry, enabled)
            val choices = next.options[preset.id].orEmpty().toMutableMap()
            if (story.mode != "chat") {
                choices.remove(MEOWSSIAH_CHAT_ID)
                data.rememberedOptions[preset.id]?.get(MEOWSSIAH_CHAT_ID)?.let { choices[MEOWSSIAH_CHAT_ID] = it }
            }
            data.copy(lastPresetId = preset.id, rememberedOptions = data.rememberedOptions + (preset.id to choices),
                stories = data.stories.map { if (it.id == id) next else it })
        }
    }

    fun updateStory(id: String, onUpdated: () -> Unit = {}, block: (Story) -> Story) = action { store.update { d -> d.copy(stories = d.stories.map { if (it.id == id) block(it) else it }) }; onUpdated() }
    fun deleteStory(id: String, done: () -> Unit = {}) = action { require(runningStory.value != id) { "请先停止生成" }; store.update { it.withoutConversation(id) }; done() }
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
    fun stop() { if (!replyCommit.stop()) return; client.stop(); memoryRunner.cancelQuery() }
    fun saveHomeHero(hero: HomeHeroPreferences) = action {
        require(hero.title.isNotBlank() && hero.title.length <= 120 && hero.subtitle.length <= 120)
        store.updateSettings { it.copy(homeHero = hero) }
        notice.value = "首页横幅已保存"
    }
    fun saveHomeAppearance(value: HomeAppearance) = action {
        store.updateSettings { it.copy(homeAppearance = value) }
        notice.value = "首页外观已保存"
    }
    fun saveChatProfile(profile: ChatProfile, activate: Boolean = true) = action {
        store.updateSettings { it.withChatProfile(profile, activate) }
        notice.value = if (activate) "聊天方案已保存并启用" else "聊天方案已保存"
    }
    fun addChatBackground(background: ReadingBackground) = action {
        store.updateSettings { it.copy(chatBackgrounds = it.chatBackgrounds + background) }
    }
    fun activateChatProfile(id: String) = action { store.updateSettings { it.activateChatProfile(id) } }
    fun deleteChatProfile(id: String) = action { store.updateSettings { it.withoutChatProfile(id) }; notice.value = "聊天方案已删除" }
    fun saveReadingProfile(profile: ReadingProfile, activate: Boolean = true) = action {
        store.updateSettings { it.withReadingProfile(profile, activate) }
        notice.value = if (activate) "阅读方案已保存并启用" else "阅读方案已保存"
    }
    suspend fun suggestMemoryFact(story: Story, category: String, subject: String): String {
        require(story.memoryEnabled ?: settings.value.memoryEnabled) { "请先开启表格记忆" }
        val config = settings.value
        val route = config.summaryRoute()
        val target = config.copy(baseUrl = route.baseUrl, model = route.model)
        val key = store.secret(route.keyName)
        require(key.isNotBlank() && target.model.isNotBlank()) { "请先在记忆模型设置中配置总结模型" }
        val recent = story.messages.filter { it.status == "complete" && it.text.isNotBlank() }.takeLast(8)
        require(recent.isNotEmpty()) { "当前会话还没有可整理的消息" }
        val excerpt = recent.joinToString("\n") { "${it.role}：${it.text.takeLast(1500)}" }.takeLast(config.contextChars.coerceIn(512, 10000))
        var draft = ""
        AiClient().chat(target, key, listOf(ChatTurn("system", "从给定聊天原文摘录有依据的事实，填写指定条目。只返回简短中文内容，不超过300字。信息不足时明确说明。"), ChatTurn("user", "表：$category，条目：$subject\n原文：\n$excerpt"))) { draft = it }
        return draft.trim().take(1200).ifEmpty { error("模型未返回内容") }
    }

    fun savePluginState(id: String, enabled: Boolean) = action {
        if (id == "shujuku") { store.updateSettings { it.copy(memoryEnabled = enabled) }; return@action }
        require(PluginManifests.builtIns.any { it.id == id }) { "未知插件" }
        store.updateSettings { it.copy(pluginStates = it.pluginStates + (id to enabled)) }
    }
    fun activateReadingProfile(id: String) = action { store.updateSettings { it.activateReadingProfile(id) } }
    fun deleteReadingProfile(id: String) = action { store.updateSettings { it.withoutReadingProfile(id) }; notice.value = "阅读方案已删除" }
    fun addReadingBackground(background: ReadingBackground) = action {
        store.updateSettings { it.copy(readingBackgrounds = it.readingBackgrounds + background) }
    }
    fun addReadingFont(font: ReadingFont) = action {
        store.updateSettings { it.copy(readingFonts = it.readingFonts + font) }
    }
    fun send(id: String, text: String, regenerate: Boolean = false) {
        if (runningStory.value != null) return
        runningStory.value = id; liveText.value = ""; replyCommit.reset()
        action {
            var outputId: String? = null
            var output = ""
            var runId: String? = null
            var completed = false
            var variantPool = emptyList<String>()
            val started = System.nanoTime()
            suspend fun runUpdate(change: (MemoryRun) -> MemoryRun) { store.update { d -> d.copy(memoryRuns = d.memoryRuns.map { if (it.id == runId) change(it) else it }) } }
            try {
                val config = settings.value
                val key = store.secret("channel_${config.activeChannelId}")
                require(key.isNotBlank()) { "请先到设置 → AI 连接保存 API Key。草稿仍在。" }
                require(config.model.isNotBlank()) { "请先到 AI 连接拉取并选择模型，或手动填写模型名称。" }
                var story = data.value.stories.first { it.id == id }
                if (regenerate) {
                    require(story.messages.any { it.role == "user" }) { "请先发送一条消息" }
                    val lastUserIndex = story.messages.indexOfLast { it.role == "user" }
                    val dropped = story.messages.drop(lastUserIndex + 1)
                    variantPool = dropped.lastOrNull { it.role == "assistant" && it.text.isNotBlank() }
                        ?.let { reply -> reply.variants.ifEmpty { listOf(reply.text) } }.orEmpty()
                    val removed = dropped.map { it.id }.toSet()
                    story = story.copy(messages = story.messages.take(lastUserIndex + 1))
                    store.update { data -> removed.fold(data) { current, messageId -> LongMemory.invalidate(current, id, messageId) } }
                } else {
                    require(text.isNotBlank()) { "请先输入内容" }
                    story = story.copy(messages = story.messages + Message(role = "user", text = text.trim(), sequence = LongMemory.nextSequence(story), speakerName = data.value.personas.find { it.id == story.personaId }?.name ?: "我"), draft = "")
                }
                // Publish the user's page before retrieval or generation begins.
                story = story.copy(updated = System.currentTimeMillis())
                val submitted = story
                store.update { d -> d.copy(stories = d.stories.map { if (it.id == id) it.copy(messages = submitted.messages, draft = submitted.draft, updated = submitted.updated) else it }) }
                val character = data.value.characters.first { it.id == story.characterId }
                val persona = data.value.personas.find { it.id == story.personaId } ?: data.value.personas.first()
                val preset = data.value.presets.find { it.id == story.presetId } ?: data.value.presets.first()
                val query = story.messages.lastOrNull { it.role == "user" }?.text.orEmpty()
                val enabled = story.memoryEnabled ?: config.memoryEnabled
                val run = MemoryRun(storyId = id, messageId = story.messages.lastOrNull { it.role == "user" }?.id.orEmpty(), mode = if (enabled) "preparing" else "off")
                runId = run.id
                store.update { d -> d.copy(memoryRuns = d.memoryRuns.filterNot { it.storyId == id } + (d.memoryRuns.filter { it.storyId == id } + run).takeLast(20)) }
                var selected = emptyList<Memory>()
                if (enabled) {
                    memoryRunner.archive(id, force = false)
                    val retrievalStart = System.nanoTime()
                    val (recall, mode) = try { memoryRunner.retrieve(id, query, if (regenerate) LongMemory.nextSequence(story) else Long.MAX_VALUE) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { LongMemory.recall(store.data.first(), id, query, emptyList(), config.fingerprint(), minOf(config.memoryTokenBudget, config.contextChars / 2), if (regenerate) LongMemory.nextSequence(story) else Long.MAX_VALUE, config.recallCount) to "keyword-unavailable" }
                    selected = recall.memories
                    runUpdate { it.copy(mode = mode, recall = recall.hits, memoryTokens = recall.tokens, retrievalMs = (System.nanoTime() - retrievalStart) / 1_000_000) }
                }
                if (stopped) return@action
                val injected = promptInjector?.invoke().orEmpty()
                if (stopped) return@action
                val turns = withContext(Dispatchers.Default) { PromptEngine.build(character, persona, preset, story, config, selected, injected, data.value.globalWorldBooks) }
                val response = Message(role = "assistant", text = "", status = "running", displayPresetId = preset.id, displayChatMode = PromptEngine.chatMode(preset, story), sequence = LongMemory.nextSequence(story), speakerName = character.name)
                outputId = response.id
                val saved = story.copy(messages = story.messages + response, updated = System.currentTimeMillis())
                store.update { d -> d.copy(stories = d.stories.map { if (it.id == id) it.copy(messages = it.messages + response, updated = saved.updated) else it }) }
                runUpdate { it.copy(promptChars = turns.sumOf { turn -> turn.content.length }) }
                var firstToken = true
                var lastPersist = 0L
                client.chat(config, key, turns, storyGeneration = true, isStopped = { stopped }) { content ->
                    if (firstToken) { firstToken = false; runUpdate { it.copy(firstTokenMs = (System.nanoTime() - started) / 1_000_000) } }
                    output = content; liveText.value = content
                    if (System.currentTimeMillis() - lastPersist > 600) {
                        persistReply(id, response.id, content, "running"); lastPersist = System.currentTimeMillis()
                    }
                }
                check(!stopped) { "已停止生成" }
                persistReply(id, response.id, output, "complete")
                if (variantPool.isNotEmpty()) attachVariants(id, response.id, variantPool, output)
                completed = true
            } catch (e: Exception) {
                outputId?.let { messageId ->
                    if (variantPool.isNotEmpty() && output.isBlank()) restoreReply(id, messageId, variantPool)
                    else {
                        persistReply(id, messageId, output, if (output.isBlank()) "error" else "partial")
                        if (variantPool.isNotEmpty()) attachVariants(id, messageId, variantPool, output)
                    }
                }
                notice.value = if (stopped) "已停止，接收到的内容已保存" else (e.message ?: "连接中断，已保留接收到的内容")
            } finally {
                runUpdate { it.copy(status = if (completed) "complete" else if (stopped) "stopped" else "failed", totalMs = (System.nanoTime() - started) / 1_000_000) }
                replyCommit.reset()
                runningStory.value = null; liveText.value = ""
                val current = data.value.stories.find { it.id == id }
                if (completed && (current?.memoryEnabled ?: settings.value.memoryEnabled) && settings.value.memoryAutoOrganize) organizeMemory(id, force = false)
            }
        }
    }
    private suspend fun persistReply(storyId: String, messageId: String, text: String, status: String) = store.update { data -> data.copy(stories = data.stories.map { s -> if (s.id != storyId) s else {
        if (status == "complete") check(replyCommit.beginCommit()) { "已停止生成" }
        val variables = if (status == "complete" && PluginManifests.enabled(settings.value, "mvu")) MvuVariables.merge(s.variables, text) else s.variables
        s.copy(messages = s.messages.map { if (it.id == messageId) it.copy(text = text, status = status) else it }, variables = variables)
    } }) }
    /** Keep every regeneration of one reply; only the visible text is what the next request sends as history. */
    private suspend fun attachVariants(storyId: String, messageId: String, pool: List<String>, generated: String) = store.update { data ->
        data.copy(stories = data.stories.map { s -> if (s.id != storyId) s else s.copy(messages = s.messages.map { m ->
            if (m.id == messageId) m.withGeneratedVariant(generated, pool) else m
        }) })
    }
    /** A regeneration that produced nothing restores the previous reply instead of leaving an empty page. */
    private suspend fun restoreReply(storyId: String, messageId: String, pool: List<String>) = store.update { data ->
        val restored = pool.last()
        data.copy(stories = data.stories.map { s -> if (s.id != storyId) s else s.copy(messages = s.messages.map { m ->
            if (m.id == messageId) m.copy(text = restored, status = "complete", variants = pool, variantIndex = pool.lastIndex, edited = false) else m
        }) })
    }
    /** Switch the visible regeneration; that text becomes the history the next request sends. */
    fun switchVariant(storyId: String, messageId: String, delta: Int) = action {
        require(runningStory.value == null) { "请先停止生成" }
        store.update { data ->
            val story = data.stories.firstOrNull { it.id == storyId } ?: return@update data
            val message = story.messages.firstOrNull { it.id == messageId && it.variants.size > 1 } ?: return@update data
            val next = message.steppedVariant(delta)
            LongMemory.invalidate(data.copy(stories = data.stories.map { s -> if (s.id != storyId) s else s.copy(messages = s.messages.map { if (it.id == messageId) next else it }) }), storyId, messageId)
        }
    }
    /** A card panel edited its MVU state; keep it with the story so other pages can read it. */
    fun saveBridgeVariables(storyId: String, raw: String) = action {
        if (!PluginManifests.enabled(settings.value, "mvu")) return@action
        require(raw.length <= 4_000_000) { "变量内容过大" }
        val variables = runCatching { codec.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return@action
        store.update { data -> data.copy(stories = data.stories.map { if (it.id == storyId) it.copy(variables = variables) else it }) }
    }
    fun editMessage(storyId: String, message: Message, text: String?) = action {
        require(runningStory.value != storyId) { "请先停止生成" }
        store.update { data ->
            val changed = data.copy(stories = data.stories.map { story -> if (story.id != storyId) story else story.copy(messages = if (text == null) story.messages.filterNot { it.id == message.id } else story.messages.map { if (it.id == message.id) it.copy(text = text, status = "complete", edited = true) else it }) })
            LongMemory.invalidate(changed, storyId, message.id)
        }
    }
    fun favorite(storyId: String, message: Message, excerpt: String) = action {
        store.update { LongMemory.favorite(it, storyId, message, excerpt) }
        notice.value = "已加入记忆收藏"
    }
    fun saveMemory(memory: Memory) = action {
        store.update { data ->
            if (data.memories.any { it.id == memory.id }) LongMemory.revise(data, memory)
            else {
                require(memory.content.isNotBlank() && data.stories.any { it.id == memory.storyId })
                val archive = data.stories.find { it.id == memory.storyId }?.let { archiveId(it) }.orEmpty()
                data.copy(memories = data.memories + memory.copy(kind = "manual", manual = true, archiveId = archive, vector = emptyList(), fingerprint = "", vectorHash = ""))
            }
        }

    }
    fun deleteMemory(id: String) = action { store.update { it.copy(memories = it.memories.filterNot { m -> m.id == id }) } }
    fun setStoryMemory(id: String, enabled: Boolean) { if (!enabled && memoryJobStory.value == id) memoryRunner.pause(); updateStory(id) { it.copy(memoryEnabled = enabled) } }
    /** Turn memory on for a story: reuse its archive, or create the next numbered archive and adopt its legacy records. */
    fun enableMemory(id: String, newArchive: Boolean = false) = action {
        store.update { data ->
            val story = data.stories.find { it.id == id } ?: return@update data
            val existing = data.characterArchives(story).firstOrNull { it.id == story.memoryArchiveId }
            if (existing != null && !newArchive) return@update data.copy(stories = data.stories.map { if (it.id == id) it.copy(memoryEnabled = true) else it })
            val archive = MemoryArchive(name = "存档 ${data.characterArchives(story).size + 1}", storyId = id, characterId = story.characterId)
            val taggedMemories = data.memories.map { if (it.storyId == id && it.archiveId.ifBlank { id } == id) it.copy(archiveId = archive.id) else it }
            val taggedSegments = data.memorySegments.map { if (it.storyId == id && it.archiveId.ifBlank { id } == id) it.copy(archiveId = archive.id) else it }
            data.copy(memoryArchives = data.memoryArchives + archive, memories = taggedMemories, memorySegments = taggedSegments, stories = data.stories.map { if (it.id == id) it.copy(memoryEnabled = true, memoryArchiveId = archive.id) else it })
        }
    }
    fun activateArchive(id: String, archiveId: String) = action {
        store.update { data -> val story = data.stories.first { it.id == id }; require(data.characterArchives(story).any { it.id == archiveId }) { "只能选择当前角色的存档" }; data.copy(stories = data.stories.map { if (it.id == id) it.copy(memoryEnabled = true, memoryArchiveId = archiveId) else it }) }
    }
    fun renameArchive(storyId: String, archiveId: String, name: String) = action {
        require(name.isNotBlank())
        store.update { data -> require(data.archiveOwner(archiveId) == data.stories.first { it.id == storyId }.characterId); data.copy(memoryArchives = data.memoryArchives.map { if (it.id == archiveId) it.copy(name = name.trim().take(40)) else it }) }
    }
    /** Called when a session opens: keep archives/index fresh without waiting for the next send. */
    /** Remove an archive: its memories and segments go with it, sessions fall back to memory off. */
    fun deleteArchive(storyId: String, archiveId: String) = action {
        store.update { data ->
            require(data.archiveOwner(archiveId) == data.stories.first { it.id == storyId }.characterId)
            removeArchive(data, archiveId)
        }
    }
    /** Merge one archive into another: re-tag records, deduplicate equal memories and segments by content. */
    fun mergeArchives(sourceId: String, targetId: String) = action { require(sourceId != targetId); store.update { mergeArchives(it, sourceId, targetId) } }
    fun onStoryOpened(id: String) = action {
        val story = data.value.stories.find { it.id == id } ?: return@action
        val config = settings.value
        if (!(story.memoryEnabled ?: config.memoryEnabled) || memoryBusy.value) return@action
        if (story.memoryArchiveId.isBlank()) enableMemory(id)
        memoryBusy.value = true; memoryJobStory.value = id
        try {
            memoryRunner.archive(id, force = false)
        } catch (e: Exception) {
            notice.value = e.message ?: "记忆整理未完成，原文已保留"
        } finally { memoryBusy.value = false; memoryJobStory.value = null }
    }
    fun archiveMemory(id: String) = action { memoryRunner.archive(id); notice.value = "已无损归档到本机，未调用 API" }
    fun pauseMemory() { memoryRunner.pause(); notice.value = "正在暂停整理，已有结果和原文会保留" }
    fun organizeMemory(id: String, force: Boolean = true, retry: Boolean = false) {
        if (memoryBusy.value) return
        memoryBusy.value = true; memoryJobStory.value = id
        action { try {
            memoryRunner.organize(id, force, retry)
            val failed = store.data.first().memorySegments.count { it.storyId == id && it.status == "error" }
            notice.value = if (failed > 0) "已有结果已保存，$failed 个任务等待重试" else "记忆整理已保存到本机"
        } finally { memoryBusy.value = false; memoryJobStory.value = null } }
    }
    fun indexMemories(storyId: String) {
        if (memoryBusy.value) return
        memoryBusy.value = true; memoryJobStory.value = storyId
        action { try { require(store.secret("embedding").isNotBlank()) { "请先保存向量模型密钥" }; memoryRunner.rebuildIndex(storyId); notice.value = "当前模型空间的向量已补齐" } finally { memoryBusy.value = false; memoryJobStory.value = null } }
    }
    fun saveLongMemorySettings(value: Settings, embeddingKey: String?, summaryKey: String?, done: () -> Unit) = action {
        val previous = store.settings.first()
        fun validUrl(url: String): Boolean = runCatching { val uri = java.net.URI(url); uri.scheme == "https" && uri.host != null && uri.userInfo == null && uri.query == null && uri.fragment == null }.getOrDefault(false)
        require(validUrl(value.embeddingUrl) && validUrl(value.summaryUrl)) { "模型地址必须是有效 HTTPS 地址，不包含密钥或查询参数" }
        require(value.embeddingModel.isNotBlank() && value.dimensions in 32..8192 && value.memoryChunkChars in 800..4000 && value.memoryTokenBudget in 512..8000 && value.memoryRetrievalTimeoutMs in 100..1500) { "记忆参数超出范围" }
        if (java.net.URI(value.embeddingUrl).host == "open.bigmodel.cn") require(value.dimensions in 256..2048) { "智谱向量维度需为 256–2048" }
        if (previous.embeddingUrl != value.embeddingUrl && store.secret("embedding").isNotBlank()) require(embeddingKey != null) { "更换向量服务时请重新填写或清除旧密钥" }
        if (!value.summaryUseChatModel) {
            require(value.summaryModel.isNotBlank()) { "请填写或选择独立总结模型名称" }
            if (previous.summaryUrl != value.summaryUrl && store.secret("summary").isNotBlank()) require(summaryKey != null) { "更换总结服务时请重新填写或清除旧密钥" }
        } else {
            require(value.summaryChannelId.isBlank() || value.channels.any { it.id == value.summaryChannelId }) { "用于总结的渠道已不存在，请重新选择模型" }
            require(value.summaryChatModel.isNotBlank() || value.summaryChannelId.isBlank()) { "请选择要用于总结的模型" }
        }
        embeddingKey?.let { store.setSecret("embedding", it.trim()) }; summaryKey?.let { store.setSecret("summary", it.trim()) }
        store.updateSettings { it.copy(memoryEnabled = value.memoryEnabled, memoryAutoOrganize = value.memoryAutoOrganize, embeddingUrl = value.embeddingUrl, embeddingModel = value.embeddingModel, dimensions = value.dimensions, embeddingSendDimensions = value.embeddingSendDimensions, memoryChunkChars = value.memoryChunkChars, memoryRetrievalTimeoutMs = value.memoryRetrievalTimeoutMs, memoryTokenBudget = value.memoryTokenBudget, summaryUseChatModel = value.summaryUseChatModel, summaryUrl = value.summaryUrl, summaryModel = value.summaryModel, summaryChannelId = value.summaryChannelId, summaryChatModel = value.summaryChatModel) }
        summaryKeySaved.value = store.secret("summary").isNotBlank()
        keyStatus.value = keyStatus.value.first to store.secret("embedding").isNotBlank()
        notice.value = "记忆模型设置已保存到本机"; done()
    }

    fun testConnection() {
        if (runningStory.value != null) return
        runningStory.value = "test"
        action { try { client.chat(settings.value.copy(maxTokens = 64), store.secret("channel_${settings.value.activeChannelId}"), listOf(ChatTurn("user", "Reply OK."))) {}; notice.value = "连接成功，模型已返回正文" } finally { runningStory.value = null } }
    }
    suspend fun exportData(output: java.io.OutputStream, password: String) = store.exportBackup(output, password)
    fun restore(file: java.io.File, password: String = "") = action {
        require(runningStory.value == null && !memoryBusy.value) { "请等待当前 API 操作结束" }
        val incoming = withContext(Dispatchers.IO) { file.inputStream().use { BackupArchive.read(it, getApplication<Application>().cacheDir) } }
        try { withContext(Dispatchers.IO) { store.restoreBackup(incoming, password) } } finally { incoming.close(); file.delete() }
        val config = store.settings.first()
        keyStatus.value = store.secret("channel_${config.activeChannelId}").isNotBlank() to store.secret("embedding").isNotBlank()
        summaryKeySaved.value = store.secret("summary").isNotBlank()
        notice.value = if (incoming.privateFile != null) "备份已恢复，包括密钥和角色卡本地状态" else "角色、图片、会话与记忆已恢复" + if (incoming.settings != null) "，外观和字体已恢复；API 密钥保持本机原值" else "；旧格式不含外观设置，已保留本机设置与密钥"

    }
    override fun onCleared() { client.stop(); memoryRunner.close(); super.onCleared() }
}


/** A stop can win until the store acquires its write lock and begins the final update. */
internal class ReplyCommit {
    @Volatile var stopped = false
        private set
    private var committing = false
    @Synchronized fun reset() { stopped = false; committing = false }
    @Synchronized fun stop(): Boolean {
        if (committing) return false
        stopped = true
        return true
    }
    @Synchronized fun beginCommit(): Boolean {
        if (stopped) return false
        committing = true
        return true
    }
}
