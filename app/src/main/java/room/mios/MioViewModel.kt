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
    internal val drawings = DrawingQueue(viewModelScope, store::secret)
    internal suspend fun paintKey(name: String) = store.secret(name)
    internal suspend fun savePaintKey(name: String, key: String) = store.setSecret(name, key)
    internal suspend fun paintPrompt(scene: String, provider: PaintProvider): String {
        val config = store.settings.first()
        val format = if (provider == PaintProvider.NAI) "英文逗号分隔的视觉标签" else "自然语言画面描述"
        val instruction = "根据用户给出的场景写一条可直接用于文生图的提示词。保留人物特征、动作和环境，描述构图与光线。仅输出$format。"
        var result = ""
        AiClient().chat(config, store.secret("channel_${config.activeChannelId}"), listOf(ChatTurn("system", instruction), ChatTurn("user", scene))) { result = it }
        return result.trim().also { check(it.isNotEmpty()) { "模型没有返回绘图提示词" } }
    }
    internal suspend fun generateOpening(card: Character, words: Int, scene: String, speak: Boolean): String {
        val config = store.settings.first()
        val rule = if (speak) "让 {{user}} 在开场白中实际说话。" else "写到 {{user}} 即将行动之前停下，把台词、心理和决定留给用户。"
        val instruction = "你是角色扮演故事的旁白。根据角色资料和场景写约 ${words} 字的开场白。$rule 仅输出可直接使用的正文，保留 {{user}} 占位符。"
        val context = listOf(card.name, card.description, card.personality, card.scenario, card.chatBackground, scene).joinToString("\n")
        var result = ""
        AiClient().chat(config, store.secret("channel_${config.activeChannelId}"), listOf(ChatTurn("system", instruction), ChatTurn("user", context))) { result = it }
        return result.trim().also { check(it.isNotEmpty()) { "模型没有返回开场白" } }
    }
    private val client = AiClient()
    val data = store.directory.stateIn(viewModelScope, SharingStarted.Eagerly, AppData())
    val settings = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, Settings())
    val ready = MutableStateFlow(false)
    val notice = MutableStateFlow("")
    val runningStory = MutableStateFlow<String?>(null)
    val liveText = MutableStateFlow("")
    internal val candidate = MutableStateFlow<Pair<String, Message>?>(null)
    val memoryBusy = MutableStateFlow(false)
    val memoryJobStory = MutableStateFlow<String?>(null)
    val summaryKeySaved = MutableStateFlow(false)
    private val memoryRunner = LongMemoryRunner({ store.directory.first() }, { change -> store.update(change) }, { store.settings.first() }, { name -> store.secret(name) }, { runningStory.value != null })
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
    internal suspend fun replyToNote(storyId: String, messageId: String, post: CommunityNote, floor: String, target: String, text: String) {
        val current = store.directory.first()
        val story = current.stories.first { it.id == storyId }
        val original = story.messages.first { it.id == messageId }.text
        check(CommunityNote.fromReply(original) == post) { "帖子已更新，请重新回复" }
        val user = current.personas.firstOrNull { it.id == story.personaId }?.name ?: "我"
        val config = store.settings.first()
        val id = newId()
        val thread = floor.ifBlank { id }
        var answer = ""
        AiClient().chat(config, store.secret("channel_${config.activeChannelId}"), post.discussion(user, thread, target, text)) { answer = it }
        check(answer.isNotBlank()) { "模型未返回回帖，请重试" }
        val updated = post.copy(replies = post.replies + listOf(ForumReply(id, thread, user, target, text, true),
            ForumReply(newId(), thread, target, user, answer.trim(), false)))
        val raw = original.substringBefore(CommunityNote.start) + CommunityNote.start +
            codec.encodeToString(CommunityNote.serializer(), updated) + CommunityNote.end + original.substringAfter(CommunityNote.end)
        store.update { data ->
            val active = data.stories.first { it.id == storyId }
            check(active.messages.any { it.id == messageId && it.text == original }) { "帖子已更新，请重新回复" }
            LongMemory.invalidate(data, storyId, messageId).copy(stories = data.stories.map { if (it.id != storyId) it else it.copy(messages =
                it.messages.map { msg -> if (msg.id != messageId) msg else msg.copy(text = raw,
                    variants = msg.variants.map { variant -> if (variant == original) raw else variant }) }) })
        }
    }
    val modelChoices = MutableStateFlow<List<String>>(emptyList())
    fun activatePersona(id: String, characterId: String? = null) = updateData { data ->
        val bindings = if (characterId != null && characterId in data.personaBindings)
            data.personaBindings + (characterId to id) else data.personaBindings
        data.copy(activePersonaId = id, personaBindings = bindings).syncChoices()
    }

    private fun AppData.resolveChoices(story: Story): Story {
        val persona = story.copy(personaId = effectivePersonaId(story.id))
        val target = presetBindings[story.id]?.takeIf { id -> presets.any { it.id == id } }
            ?: lastPresetId.takeIf { id -> presets.any { it.id == id } } ?: story.presetId
        return if (story.mode == "chat") syncedStoryMode(persona)
            else if (target == story.presetId) persona else applyRememberedPreset(persona, target)
    }

    private fun AppData.syncChoices() = copy(stories = stories.map { resolveChoices(it) })

    fun toggleFavoritePrompt(entry: PromptEntry) = updateData { data ->
        val favorites = data.favoritePrompts
        data.copy(favoritePrompts = if (entry in favorites) favorites - entry else favorites + entry)
    }

    fun editFavoritePrompt(original: PromptEntry?, replacement: PromptEntry?) = updateData { data ->
        val entries = data.favoritePrompts.toMutableList()
        val index = entries.indexOf(original)
        when {
            original == null && replacement != null -> entries.add(replacement)
            index >= 0 && replacement == null -> entries.removeAt(index)
            index >= 0 && replacement != null -> entries[index] = replacement
        }
        data.copy(favoritePrompts = entries.distinct())
    }

    fun bindPreset(story: Story, enabled: Boolean) = updateData { data ->
        val bindings = data.presetBindings - story.id
        data.copy(presetBindings = if (enabled) bindings + (story.id to story.presetId) else bindings).syncChoices()
    }

    fun bindPersona(story: Story, enabled: Boolean) = updateData { data ->
        val bindings = data.personaBindings - story.id
        data.copy(personaBindings = if (enabled) bindings + (story.id to story.personaId) else bindings).syncChoices()
    }
    fun activateChannel(id: String) = action {
        require(runningStory.value == null) { "请先停止生成" }
        val config = settings.value
        val channel = config.channels.first { it.id == id }
        channelIssue(channel, store.secret("channel_$id").isNotBlank())?.let { error(it) }
        store.updateSettings { current -> current.withChannel(current.channels.first { it.id == id }) }
        keyStatus.value = store.secret("channel_$id").isNotBlank() to store.secret("embedding").isNotBlank()
        modelChoices.value = channel.models
    }
    fun saveChannel(channel: AiChannel, key: String, done: () -> Unit) = action {
        require(runningStory.value == null) { "请先停止生成" }
        val existing = store.settings.first().channels.firstOrNull { it.id == channel.id }
        channelIssue(channel, key.isNotBlank() || (existing?.baseUrl == channel.baseUrl && hasChannelKey(channel.id)))?.let { error(it) }
        if (key.isNotBlank()) store.setSecret("channel_${channel.id}", key.trim())
        store.updateSettings { it.withChannel(channel) }
        keyStatus.value = store.secret("channel_${channel.id}").isNotBlank() to store.secret("embedding").isNotBlank()
        modelChoices.value = channel.models
        done()
    }
    internal suspend fun hasChannelKey(id: String) = store.secret("channel_$id").isNotBlank()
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
    suspend fun fullCharacter(card: Character) = if (card.directoryOnly) store.loadCharacter(card.id) else card
    fun setCardCover(id: String, image: String, done: () -> Unit = {}) = action { store.updateCard(id) { it.copy(avatarPng = image) }; done(); notice.value = "已更新角色封面" }
    fun removeCover(image: String) = action {
        store.removeCover(image)
    }
    fun saveCharacter(value: Character, done: () -> Unit = {}) = action { require(value.name.isNotBlank()); store.update { it.copy(characters = if (it.characters.any { c -> c.id == value.id }) it.characters.map { c -> if (c.id == value.id) value else c } else it.characters + value) }; done() }
    fun saveWorkshop(storyId: String, original: Character, draft: WorkshopDraft) = action {
        require(data.value.stories.any { it.id == storyId && it.characterId == original.id }) { "角色已切换，请重新打开工坊" }
        store.updateCard(original.id) { current ->
            require(current == original) { "角色已变更，请重新读取后保存" }
            draft.applyTo(current)
        }
        notice.value = "工坊修改已写入角色卡"
    }
    fun deleteCharacters(ids: Set<String>) = action {
        val affected = data.value.stories.filter { it.characterId in ids }.map { it.id }
        if (runningStory.value in affected) stop()
        if (memoryJobStory.value in affected) memoryRunner.pause()
        store.update { it.withoutCharacters(ids) }
    }
    fun savePersona(value: Persona, done: () -> Unit = {}) = action { require(value.name.isNotBlank()); store.update { it.copy(personas = it.personas.filterNot { p -> p.id == value.id } + value) }; done() }
    fun savePreset(value: Preset, done: () -> Unit = {}) = action { require(value.name.isNotBlank()); store.update { it.copy(presets = it.presets.filterNot { p -> p.id == value.id } + value) }; notice.value = "预设已保存"; done() }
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
    fun newStory(selected: Character, template: Story? = null, mode: String = "book", open: (String) -> Unit) = action {
        val character = fullCharacter(selected)
        val isChat = mode == "chat"
        var count = data.value.stories.count { it.characterId == character.id && it.mode == mode } + 1
        val baseTitle = if (isChat) "与 ${character.name} 的聊天" else "与 ${character.name} 的故事"
        while (data.value.stories.any { it.characterId == character.id && it.title == "$baseTitle · $count" }) count++
        val bookPresetId = data.value.bookStoryPresetId(template)
        val presetId = data.value.newStoryPresetId(mode, template)
        val options = template?.options ?: emptyMap()
        val opening = character.greeting.ifBlank { character.alternateGreetings.firstOrNull(String::isNotBlank).orEmpty() }
        val story = Story(characterId = character.id, title = "$baseTitle · $count", personaId = data.value.effectivePersonaId(), presetId = presetId, options = options, bookPresetId = if (isChat) bookPresetId else "", memoryEnabled = template?.memoryEnabled, messages = if (isChat && character.chatCharacter) character.openingMessages(data.value.personas.first { it.id == data.value.effectivePersonaId() }.name) else if (isChat || opening.isBlank()) emptyList() else listOf(Message(role = "assistant", text = opening, greetingIndex = (listOf(character.greeting) + character.alternateGreetings).indexOf(opening), sequence = 1, speakerName = character.name)), lastOpened = System.currentTimeMillis(), mode = mode, created = System.currentTimeMillis()).withPresetMode()
        store.update { it.copy(stories = it.stories + it.resolveChoices(it.applyRememberedPreset(story))) }; open(story.id)
    }
    /** Preserve explicit choices; repair legacy/missing chat presets and synchronize Meowssiah format. */
    fun syncStoryMode(id: String) = action {
        store.update { data ->
            val story = data.stories.firstOrNull { it.id == id } ?: return@update data
            val next = data.resolveChoices(story)
            if (next == story) data else data.copy(stories = data.stories.map { if (it.id == id) next else it })
        }
    }
    fun selectPreset(id: String?, presetId: String, done: () -> Unit = {}) = action {
        store.update { data ->
            val story = data.stories.firstOrNull { it.id == id }
            if (story?.mode == "chat") return@update data
            val remembered = story?.options.orEmpty() + data.rememberedOptions
            val next = data.copy(lastPresetId = presetId, rememberedOptions = remembered)
            val characterId = story?.id
            val bindings = if (characterId != null && characterId in data.presetBindings)
                data.presetBindings + (characterId to presetId) else data.presetBindings
            next.copy(presetBindings = bindings).syncChoices()
        }
        done()
    }

    fun toggleOption(id: String, preset: Preset, entry: PromptEntry, enabled: Boolean) = action {
        store.update { data ->
            val story = data.stories.first { it.id == id }
            if (story.mode == "chat" && (preset.id != BUNDLED_MEOWSSIAH_ID || entry.id == MEOWSSIAH_CHAT_ID)) return@update data
            val base = data.applyRememberedPreset(story, preset.id)
            val next = PromptEngine.toggle(base, preset, entry, enabled).withPresetMode()
            val choices = next.options[preset.id].orEmpty().toMutableMap()
            if (story.mode != "chat") {
                choices.remove(MEOWSSIAH_CHAT_ID)
                data.rememberedOptions[preset.id]?.get(MEOWSSIAH_CHAT_ID)?.let { choices[MEOWSSIAH_CHAT_ID] = it }
            }
            data.copy(rememberedOptions = data.rememberedOptions + (preset.id to choices),
                stories = data.stories.map { if (it.id == id) next else it })
        }
    }

    fun updateStory(id: String, onUpdated: () -> Unit = {}, block: (Story) -> Story) = action { store.update { d -> d.copy(stories = d.stories.map { if (it.id == id) block(it) else it }) }; onUpdated() }
    fun deleteStory(id: String, done: () -> Unit = {}) = action { require(runningStory.value != id) { "请先停止生成" }; store.update { it.withoutConversation(id) }; done() }
    fun saveGeneration(value: Settings, done: () -> Unit) = action {
        require(value.temperature in 0.0..2.0 && value.topP in 0.0..1.0 && value.maxTokens in (if (value.generationControls().name == "DeepSeek") 1..393216 else 64..32768) && value.contextChars in 1000..500000) { "生成参数超出范围" }
        if (value.generationControls().name == "DeepSeek") value.deepSeek.validate()
        store.updateSettings { it.withSavedGeneration(value) }
        done()
        notice.value = "已保存此渠道的生成参数"
    }
    fun saveSettings(value: Settings, chatKey: String?, embeddingKey: String?, onSaved: () -> Unit = {}) = action {
        require(value.baseUrl.startsWith("https://") && value.embeddingUrl.startsWith("https://")) { "API 地址必须使用 HTTPS" }
        require(value.embeddingModel.isNotBlank()) { "请填写向量模型名称" }
        require(value.temperature in 0.0..2.0 && value.topP in 0.0..1.0 && value.maxTokens in (if (value.generationControls().name == "DeepSeek") 1..393216 else 64..32768) && value.contextChars in 1000..500000) { "生成参数超出范围" }
        require(value.dimensions in 32..8192 && value.recallCount in 1..20) { "记忆参数超出范围" }
        chatKey?.let { store.setSecret("channel_${value.activeChannelId}", it.trim()) }; embeddingKey?.let { store.setSecret("embedding", it.trim()) }
        val channels = value.channels.map { if (it.id == value.activeChannelId) it.copy(baseUrl = value.baseUrl, model = value.model, temperature = value.temperature, topP = value.topP, maxTokens = value.maxTokens, contextChars = value.contextChars) else it }
        store.saveSettings(value.copy(channels = channels))
        onSaved()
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
        val target = config.forSummary(route).forInternalText()
        val key = store.secret(route.keyName)
        require(key.isNotBlank() && target.model.isNotBlank()) { "请先在记忆模型设置中配置总结模型" }
        val recent = story.messages.filter { it.status == "complete" && it.text.isNotBlank() }.takeLast(8)
        require(recent.isNotEmpty()) { "当前会话还没有可整理的消息" }
        val excerpt = recent.joinToString("\n") { "${it.role}：${it.text.takeLast(1500)}" }.takeLast(config.contextChars.coerceIn(512, 10000))
        var draft = ""
        AiClient().chat(target, key, listOf(ChatTurn("system", "从给定聊天原文摘录有依据的事实，填写指定条目。只返回简短中文内容，不超过300字。信息不足时明确说明。"), ChatTurn("user", "表：$category，条目：$subject\n原文：\n$excerpt"))) { draft = it }
        return draft.trim().take(1200).ifEmpty { error("模型未返回内容") }
    }

    fun setMemoryAutoOrganize(enabled: Boolean) = action {
        store.updateSettings { it.copy(memoryAutoOrganize = enabled) }
    }

    fun savePluginState(id: String, enabled: Boolean) = action {
        if (id == "shujuku") { store.updateSettings { it.copy(memoryEnabled = enabled) }; return@action }
        require(PluginManifests.builtIns.any { it.id == id }) { "未知插件" }
        if (id == "witch-paintbox" && !enabled) drawings.stopWaiting()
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
            var previousReply: Message? = null
            var generationStats: ReplyStats? = null
            var replaced = emptyList<Message>()
            val started = System.nanoTime()
            suspend fun runUpdate(change: (MemoryRun) -> MemoryRun) { store.update { d -> d.copy(memoryRuns = d.memoryRuns.map { if (it.id == runId) change(it) else it }) } }
            try {
                val config = settings.value
                val key = store.secret("channel_${config.activeChannelId}")
                require(key.isNotBlank()) { "请先到设置 → AI 连接保存 API Key。草稿仍在。" }
                require(config.model.isNotBlank()) { "请先到 AI 连接拉取并选择模型，或手动填写模型名称。" }
                val snapshot = data.value
                var story = snapshot.syncedStoryMode(snapshot.stories.first { it.id == id })
                if (story.mode == "chat") {
                    require(snapshot.presets.any { it.id == BUNDLED_MEOWSSIAH_ID && PromptEngine.chatMode(it, story) }) { "缺少小猫之神聊天预设" }
                }
                val character = store.loadCharacter(story.characterId)
                val persona = data.value.personas.find { it.id == story.personaId } ?: data.value.personas.first()
                if (regenerate) {
                    require(story.messages.any { it.role == "user" }) { "请先发送一条消息" }
                    val lastUserIndex = story.messages.indexOfLast { it.role == "user" }
                    val dropped = story.messages.drop(lastUserIndex + 1)
                    previousReply = dropped.lastOrNull { it.role == "assistant" && it.text.isNotBlank() }
                    replaced = dropped
                    story = story.copy(messages = story.messages.take(lastUserIndex + 1))
                } else {
                    require(text.isNotBlank()) { "请先输入内容" }
                    story = story.copy(messages = story.messages + Message(role = "user", text = displayNames(Regex("""\{\{lastusermessage\}\}""", RegexOption.IGNORE_CASE).replace(text.trim()) { story.messages.lastOrNull { it.role == "user" }?.text.orEmpty() }, character, persona), sequence = LongMemory.nextSequence(story), speakerName = data.value.personas.find { it.id == story.personaId }?.name ?: "我"), draft = "")
                }
                // Publish the user's page before retrieval or generation begins.
                story = story.copy(updated = System.currentTimeMillis())
                val submitted = story
                if (!regenerate) store.update { d -> d.copy(stories = d.stories.map { if (it.id == id) it.copy(messages = submitted.messages, draft = submitted.draft, updated = submitted.updated) else it }) }
                val preset = data.value.presets.find { it.id == story.presetId } ?: data.value.presets.first()
                val outboundRules = preset.regexScripts + PluginManifests.regexScripts(character, config)
                val outboundMacros = TavernMacros(mapOf("char" to character.name, "user" to persona.name))
                fun filtered(raw: String, role: String, depth: Int = 0, edited: Boolean = false) =
                    TavernRegex.apply(raw, outboundRules, if (role == "user") 1 else 2, false, depth, edited, outboundMacros)
                val outboundStory by lazy {
                    story.copy(messages = story.messages.mapIndexed { i, m ->
                        m.copy(text = filtered(m.historyText(), m.role, story.messages.lastIndex - i, m.edited))
                    })
                }
                val query = story.messages.lastOrNull { it.role == "user" }?.let { filtered(it.text, it.role, edited = it.edited) }.orEmpty()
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
                    catch (_: Exception) { LongMemory.recall(store.directory.first(), id, query, emptyList(), config.fingerprint(), minOf(config.memoryTokenBudget, config.contextChars / 2), if (regenerate) LongMemory.nextSequence(story) else Long.MAX_VALUE, config.recallCount) to "keyword-unavailable" }
                    selected = recall.memories
                    runUpdate { it.copy(mode = mode, recall = recall.hits, memoryTokens = recall.tokens, retrievalMs = (System.nanoTime() - retrievalStart) / 1_000_000) }
                }
                if (stopped) return@action
                val injected = promptInjector?.invoke().orEmpty()
                if (stopped) return@action
                val route = CommunityIntent.classify(if (CommunityIntent.supported(story) && story.communityPosts) outboundStory else story) { routingTurns ->
                    var label = ""
                    client.chat(config.forInternalText().copy(maxTokens = 256), key, routingTurns, isStopped = { stopped }) { label = it }
                    label
                }
                check(!stopped) { "已停止生成" }
                val wantsPost = route != CommunityIntent.Route.CHAT
                val turns = withContext(Dispatchers.Default) { PromptEngine.build(character, persona, preset, story, config, selected, injected, data.value.globalWorldBooks, shareNote = wantsPost) }
                val response = Message(role = "assistant", text = "", status = "running", displayPresetId = preset.id, displayChatMode = PromptEngine.chatMode(preset, story), sequence = LongMemory.nextSequence(story), speakerName = character.name)
                outputId = response.id
                val saved = story.copy(messages = story.messages + response, updated = System.currentTimeMillis())
                if (regenerate) candidate.value = id to response
                else store.update { d -> d.copy(stories = d.stories.map { if (it.id == id) it.copy(messages = it.messages + response, updated = saved.updated) else it }) }
                runUpdate { it.copy(promptChars = turns.sumOf { turn -> turn.content.length }) }
                var firstToken = true
                var lastPersist = 0L
                client.chat(config, key, turns, storyGeneration = true, isStopped = { stopped }, onStats = { generationStats = it }) { content ->
                    if (firstToken) { firstToken = false; runUpdate { it.copy(firstTokenMs = (System.nanoTime() - started) / 1_000_000) } }
                    val body = mioReplyBody(content, preset.id)
                    output = if (story.mode == "chat" && !wantsPost) body.substringBefore(CommunityNote.start) else body
                    liveText.value = if (route == CommunityIntent.Route.POST) "" else output
                    if (System.currentTimeMillis() - lastPersist > 600) {
                        if (!regenerate && route != CommunityIntent.Route.POST) persistReply(id, response.id, output, "running")
                        lastPersist = System.currentTimeMillis()
                    }
                }
                check(!stopped) { "已停止生成" }
                if (wantsPost && CommunityNote.fromReply(output) == null) {
                    val recent = outboundStory.messages.takeLast(8).joinToString("\n") { "${it.role}: ${it.historyText().takeLast(800)}" }
                    var generated = ""
                    client.chat(config.forInternalText(), key, listOf(ChatTurn("system", CommunityNote.instruction),
                        ChatTurn("user", "角色：${character.name}\n最近聊天：\n$recent\n角色刚回复：${filtered(output, "assistant").take(800)}\n请立即生成刚聊到的帖子卡片。")),
                        isStopped = { stopped }) { generated = it }
                    check(!stopped) { "已停止生成" }
                    val note = requireNotNull(CommunityNote.fromReply(generated)) { "帖子生成失败，请重新生成这条回复" }
                    output = output.substringBefore(CommunityNote.start).trimEnd() + "\n" + CommunityNote.start +
                        codec.encodeToString(CommunityNote.serializer(), note) + CommunityNote.end
                }
                if (route == CommunityIntent.Route.POST) output = CommunityNote.start + output.substringAfter(CommunityNote.start).substringBefore(CommunityNote.end) + CommunityNote.end
                check(output.isNotBlank()) { "模型未返回聊天内容，请重新生成" }
                persistReply(id, response.id, output, "complete", generationStats, previousReply, if (regenerate) response else null, replaced)
                completed = true
            } catch (e: Exception) {
                if (!regenerate) outputId?.let { messageId ->
                    persistReply(id, messageId, output, if (output.isBlank()) "error" else "partial", generationStats)
                }
                notice.value = if (stopped && regenerate) "已停止，原对话未更改" else if (stopped) "已停止，接收到的内容已保存" else (e.message ?: "连接中断，请重试")
            } finally {
                try {
                    if (runId != null) runUpdate { it.copy(status = if (completed) "complete" else if (stopped) "stopped" else "failed", totalMs = (System.nanoTime() - started) / 1_000_000) }
                } finally {
                    candidate.value = null
                    replyCommit.reset()
                    runningStory.value = null; liveText.value = ""
                }
                val current = data.value.stories.find { it.id == id }
                if (completed && (current?.memoryEnabled ?: settings.value.memoryEnabled) && settings.value.memoryAutoOrganize) organizeMemory(id, force = false)
            }
        }
    }
    private suspend fun persistReply(storyId: String, messageId: String, text: String, status: String, stats: ReplyStats? = null, previous: Message? = null, replacement: Message? = null, replaced: List<Message> = emptyList()) = store.update { original ->
        if (status == "complete") check(replyCommit.beginCommit()) { "已停止生成" }
        val data = if (replacement == null) original else original.replaceReply(storyId, replaced, replacement)
        data.copy(stories = data.stories.map { s -> if (s.id != storyId) s else {
        val variables = if (status == "complete" && PluginManifests.enabled(settings.value, "mvu")) MvuVariables.merge(s.variables, text) else s.variables
        s.copy(messages = s.messages.map { if (it.id != messageId) it else {
            val updated = it.copy(text = text, status = status)
            val pool = previous?.variants?.ifEmpty { listOf(previous.text) }.orEmpty()
            val reply = if (pool.isEmpty()) updated else updated.withGeneratedVariant(text, pool)
            val priorStats = reply.variants.mapIndexedNotNull { index, candidate ->
                previous?.replyStats?.get(pool.indexOf(candidate))?.let { old -> index to old }
            }.toMap()
            reply.copy(replyStats = if (stats == null) priorStats else priorStats + (reply.variantIndex to stats))
        } }, variables = variables)
    } }) }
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
            val changed = data.copy(stories = data.stories.map { story -> if (story.id != storyId) story else story.copy(messages = if (text == null) story.messages.mapNotNull { current ->
                if (current.id != message.id) return@mapNotNull current
                require(current.variants == message.variants && current.variantIndex == message.variantIndex) { "回复版本已变化，请重新选择" }
                if (current.variants.size <= 1) return@mapNotNull null
                val remaining = current.variants.toMutableList()
                remaining.removeAt(current.variantIndex)
                val index = current.variantIndex.coerceAtMost(remaining.lastIndex)
                current.copy(replyStats = current.replyStats.filterKeys { it != current.variantIndex }.mapKeys { if (it.key > current.variantIndex) it.key - 1 else it.key }, variants = remaining, variantIndex = index, text = remaining[index], edited = false)
            } else story.messages.map { if (it.id == message.id) it.run {
                require(variantIndex == message.variantIndex && variants == message.variants && greetingIndex == message.greetingIndex) { "回复版本已变化，请重新选择" }
                copy(text = text, variants = variants.mapIndexed { index, candidate -> if (index == variantIndex) text else candidate }, status = "complete", edited = true)
            } else it }) })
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
            val failed = store.directory.first().memorySegments.count { it.storyId == id && it.status == "error" }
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
        action { try { client.chat(settings.value.forInternalText().copy(maxTokens = 64), store.secret("channel_${settings.value.activeChannelId}"), listOf(ChatTurn("user", "Reply OK."))) {}; notice.value = "连接成功，模型已返回正文" } finally { runningStory.value = null } }
    }
    suspend fun exportData(output: java.io.OutputStream, password: String) = store.exportBackup(output, password)
    fun restore(file: java.io.File, password: String, done: (String?) -> Unit) = action {
        try {
        require(runningStory.value == null && !memoryBusy.value) { "请等待当前 API 操作结束" }
        val incoming = withContext(Dispatchers.IO) {
            try { file.inputStream().use { BackupArchive.read(it, getApplication<Application>().cacheDir) } }
            catch (e: Exception) { file.delete(); throw e }
        }
        try { withContext(Dispatchers.IO) { store.restoreBackup(incoming, password) } } finally { incoming.close() }
        file.delete()
        done(null)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            if (!file.exists()) notice.value = "无法解析备份，请重新选择有效文件"
            done(e.message ?: "恢复失败，请检查文件后重试"); return@action
        }
        val config = store.settings.first()
        keyStatus.value = store.secret("channel_${config.activeChannelId}").isNotBlank() to store.secret("embedding").isNotBlank()
        summaryKeySaved.value = store.secret("summary").isNotBlank()
        notice.value = "备份已恢复，本机 API 密钥未更改。新设备请重新配置连接。"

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
