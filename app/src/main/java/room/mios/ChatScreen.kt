package room.mios

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ChatScreen(story: Story, data: AppData, settings: Settings, vm: MioViewModel, onBack: () -> Unit, onSettings: () -> Unit, onOpenStory: (String) -> Unit, onPersonas: () -> Unit = {}) {
    val character = data.characters.find { it.id == story.characterId } ?: return
    val persona = data.personas.find { it.id == story.personaId }
    val preset = data.presets.find { it.id == story.presetId } ?: data.presets.first()
    val running by vm.runningStory.collectAsStateWithLifecycle()
    val live by vm.liveText.collectAsStateWithLifecycle()
    var draft by rememberSaveable(story.id) { mutableStateOf(story.draft) }
    var submittedDraft by remember(story.id) { mutableStateOf<String?>(null) }
    var options by rememberSaveable(story.id) { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var messageJump by remember { mutableStateOf<String?>(null) }
    var panel by rememberSaveable(story.id) { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<Message?>(null) }
    var editing by remember { mutableStateOf<Message?>(null) }
    var deletion by remember { mutableStateOf<Message?>(null) }
    fun flushDraft() { if (running != story.id && draft != story.draft) vm.updateStory(story.id) { it.copy(draft = draft) } }
    BackHandler { flushDraft(); onBack() }
    LaunchedEffect(draft) { kotlinx.coroutines.delay(350); if (draft != story.draft) vm.updateStory(story.id) { it.copy(draft = draft) } }
    LaunchedEffect(story.id) {
        vm.syncStoryMode(story.id)
        vm.onStoryOpened(story.id)
        while (true) { kotlinx.coroutines.delay(10 * 60_000L); vm.onStoryOpened(story.id) }
    }
    LaunchedEffect(story.messages.lastOrNull { it.role == "user" }?.id) {
        val submitted = submittedDraft
        if (submitted != null && story.messages.lastOrNull { it.role == "user" }?.text == submitted.trim()) {
            if (draft == submitted) draft = ""
            submittedDraft = null
        }
    }

    if (story.mode == "chat") {
        ChatRoom(
            story = story, character = character, persona = persona, settings = settings,
            preset = preset, displayPresets = data.presets,
            live = live, generating = running == story.id, draft = draft, onDraft = { draft = it },
            chatMode = PromptEngine.chatMode(preset, story),
            onSend = { if (running == story.id) vm.stop() else { submittedDraft = draft; vm.send(story.id, draft) } },
            onBack = { flushDraft(); onBack() }, onMenu = { menu = true }, onOptions = { options = true },
            onMessage = { if (running != story.id) selected = it },
            onVariant = { message, delta -> vm.switchVariant(story.id, message.id, delta) },
        )
    } else {
    var renaming by rememberSaveable(story.id) { mutableStateOf(false) }
    if (renaming) TextEditorDialog("会话名称", story.title, { renaming = false }, { name ->
        if (name.isNotBlank()) vm.updateStory(story.id) { it.copy(title = name.trim()) }
        renaming = false
    })
    BookReader(
        onRename = { renaming = true },
        story = story, character = character, persona = persona, displayPresets = data.presets, preset = preset, settings = settings,
        live = live, generating = running == story.id, canSend = running == null,
        draft = draft, onDraft = { draft = it },
        onBack = { flushDraft(); onBack() }, onMenu = { menu = true },
        onOptions = { options = true }, onMessage = { if (running != story.id) selected = it },
        onSend = { if (running == story.id) vm.stop() else { submittedDraft = draft; vm.send(story.id, draft) } }, requestedMessage = messageJump, onRequestHandled = { messageJump = null },
        onBridgeSend = { text -> if (text.isBlank()) { if (running != story.id) vm.send(story.id, "", regenerate = true) } else if (running != story.id) vm.send(story.id, text) },
        onBridgeDraft = { text -> draft = text; vm.updateStory(story.id) { it.copy(draft = text) } },
        onBridgeVariables = { raw -> vm.saveBridgeVariables(story.id, raw) },
        onBridgeToast = { text -> if (text.isNotBlank()) { ToastLedger.record(story.id, text); vm.notice.value = text } },
        onInjectorChanged = { vm.promptInjector = it },
        onGreeting = { index ->
            val next = (listOf(character.greeting) + character.alternateGreetings).getOrNull(index)
            if (next != null) vm.updateStory(story.id) { current ->
                val first = current.messages.singleOrNull()
                if (current.characterId == character.id && first?.role == "assistant" && first == story.messages.firstOrNull())
                    current.copy(messages = listOf(first.copy(text = next, edited = false))) else current
            }
        },
        onWorkshopSave = { original, patch -> vm.saveWorkshop(story.id, original, patch) },
        onVariant = { message, delta -> vm.switchVariant(story.id, message.id, delta) },
    )
    }

    if (menu) ModalBottomSheet(onDismissRequest = { menu = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().heightIn(max = 540.dp).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("这一段故事", fontFamily = RoomSerif, fontSize = 20.sp, color = Ink, modifier = Modifier.padding(bottom = 8.dp))
            MenuRow("sliders", "插件", "管理开关与当前会话的记忆表") { flushDraft(); menu = false; panel = "plugins" }
            MenuRow("people", "切换用户角色", persona?.name ?: "选择身份") { flushDraft(); menu = false; onPersonas() }
            val inChat = story.mode == "chat"
            MenuRow(if (inChat) "book" else "chat", if (inChat) "回到阅读" else "去聊天", if (inChat) "打开这位角色最近的一段故事" else "打开最近聊天，没有就新建一段") {
                menu = false
                val target = latestSession(data.stories, story.characterId, chat = !inChat)
                if (target != null) onOpenStory(target.id) else if (inChat) vm.newStory(character, open = onOpenStory) else vm.newStory(character, mode = "chat", open = onOpenStory)
            }
            if (story.mode != "chat" && story.messages.size == 1 && story.messages[0].role == "assistant" && character.alternateGreetings.isNotEmpty()) {
                MenuRow("book", "换一个开场白", "在首个开场白与 ${character.alternateGreetings.size} 个备选开场白之间切换") {
                    menu = false
                    val all = listOf(character.greeting) + character.alternateGreetings
                    val next = all[(all.indexOf(story.messages[0].text) + 1).mod(all.size)]
                    vm.updateStory(story.id) { it.copy(messages = listOf(it.messages[0].copy(text = next, edited = false))) }
                }
            }
            listOf("model" to ("sliders" to "AI模型"), "presets" to ("sliders" to "切换预设"), "conversations" to ("book" to "会话管理"), "world" to ("library" to "世界书管理"), "character" to ("people" to "角色卡编辑"), (if (inChat) "chatAppearance" to ("chat" to "聊天外观") else "reading" to ("reading" to "阅读外观"))).forEach { (destination, item) ->
                MenuRow(item.first, item.second, when (destination) {
                    "model" -> settings.model.ifBlank { "选择聊天模型" }
                    "presets" -> "选择当前会话使用的提示词预设"
                    "conversations" -> "新建、切换与整理会话"
                    "world" -> "关键词、条目与故事背景"
                    "character" -> "角色设定与头像"
                    "chatAppearance" -> "聊天背景、消息气泡与输入框"
                    "reading" -> "正文字号与行距"
                    else -> "只属于这段故事的回忆"
                }) { flushDraft(); menu = false; panel = destination }
            }
        }
    }
    if (options) PresetOptionsDialog(story, preset, { options = false }, {
        options = false
        flushDraft()
        onSettings()
    }) { entry, enabled -> vm.toggleOption(story.id, preset, entry, enabled) }
    when (panel) {
        "model", "channels" -> Dialog(onDismissRequest = { panel = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            RoomBackdrop {
                if (panel == "channels") ChannelSettings(settings, vm) { panel = "model" }
                else Page("AI模型", settings.model.ifBlank { "尚未选择模型" }, { panel = null }) {
                    settings.channels.forEach { channel ->
                        item { Text(channel.name, color = Mauve) }
                        items((listOf(channel.model) + channel.models).filter(String::isNotBlank).distinct()) { model ->
                            val active = settings.activeChannelId == channel.id && settings.model == model
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(enabled = running == null) {
                                vm.saveChannel(channel.copy(model = model), "") { panel = null }
                            }, verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = active, onClick = null)
                                Text(model, Modifier.padding(start = 12.dp))
                            }
                        }
                    }
                    item { MenuRow("settings", "管理渠道与模型", "拉取模型或手动填写名称") { panel = "channels" } }
                }
            }
        }
        "plugins" -> Dialog(onDismissRequest = { panel = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            RoomBackdrop { PluginManagerScreen(settings, vm, story, onMemory = { panel = "memoryTable" }) { panel = null } }
        }
        "presets" -> Dialog(onDismissRequest = { panel = null }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            RoomBackdrop { Box(Modifier.fillMaxSize().systemBarsPadding()) { PresetPickerScreen(story, data, vm) { panel = null } } }
        }
        "conversations" -> ConversationManager(character, story, data, vm, { panel = null }, { id -> panel = null; onOpenStory(id) }, { panel = null; onBack() })
        "world", "character" -> CharacterEditor(character, onCopyGlobal = vm::copyGlobalBook, onClose = { panel = null }, onSave = { vm.saveCharacter(it); panel = null }, initialPage = if (panel == "world") 1 else 0)
        "chatAppearance" -> if (story.mode == "chat") Dialog(onDismissRequest = { panel = null }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            RoomBackdrop { Box(Modifier.fillMaxSize().systemBarsPadding()) { ChatAppearanceScreen(settings, vm) { panel = null } } }
        }
        "reading" -> Dialog(onDismissRequest = { panel = null }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            RoomBackdrop { Box(Modifier.fillMaxSize().systemBarsPadding()) { ReadingAppearanceScreen(settings, vm, { panel = null }, story) } }
        }
        "memoryTable" -> LongMemoryScreen(story, data, settings, vm, { panel = "plugins" }, { id -> panel = null; messageJump = id }, initialTab = "sheet")
    }
    selected?.let { display ->
        story.messages.find { it.id == display.id }?.let { original ->
            MessageExcerptDialog(display.text, onClose = { selected = null },
                onFavorite = { excerpt -> vm.favorite(story.id, original, excerpt); selected = null },
                onEdit = { editing = original; selected = null },
                onDelete = { deletion = original; selected = null },
                onRegenerate = if (ChatMessageActions.canRegenerate(story, original)) ({
                    vm.send(story.id, "", regenerate = true); selected = null
                }) else null)
        }
    }
    editing?.let { message -> TextEditorDialog("编辑消息", message.text, onClose = { editing = null }, onSave = { vm.editMessage(story.id, message, it); editing = null }) }
    deletion?.let { message -> AlertDialog(onDismissRequest = { deletion = null }, title = { Text("删除这条消息？") }, text = { Text("关联记忆将失效，避免引用已删除的内容。") }, confirmButton = { TextButton(onClick = { vm.editMessage(story.id, message, null); deletion = null }) { Text("删除") } }, dismissButton = { TextButton(onClick = { deletion = null }) { Text("取消") } }) }
}

/** One real message per page. Vertical scroll belongs to each page, horizontal scroll to the book. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun BookReader(
    story: Story, character: Character, persona: Persona?, preset: Preset, settings: Settings,
    live: String, generating: Boolean, canSend: Boolean, draft: String, onDraft: (String) -> Unit,
    onBack: () -> Unit, onMenu: () -> Unit, onOptions: () -> Unit, onMessage: (Message) -> Unit,
    onSend: () -> Unit, displayPresets: List<Preset> = listOf(preset), requestedMessage: String? = null, onRequestHandled: () -> Unit = {},
    onBridgeSend: ((String) -> Unit)? = null, onBridgeDraft: ((String) -> Unit)? = null,
    onBridgeVariables: ((String) -> Unit)? = null, onBridgeToast: ((String) -> Unit)? = null,
    onGreeting: ((Int) -> Unit)? = null,
    onRename: () -> Unit = {},
    onWorkshopSave: ((Character, WorkshopDraft) -> Unit)? = null,
    onInjectorChanged: ((suspend () -> List<InjectedTurn>)?) -> Unit = {},
    onVariant: (Message, Int) -> Unit = { _, _ -> },
) {
    val messages = story.messages
    val openings = remember(character.greeting, character.alternateGreetings) { listOf(character.greeting) + character.alternateGreetings }
    val openingIndex = openings.indexOf(messages.singleOrNull()?.text)
    val chooseOpening = onGreeting != null && openings.size > 1 && messages.singleOrNull()?.role == "assistant" && !generating
    fun stepOpening(delta: Int) { onGreeting?.invoke((openingIndex + delta).mod(openings.size)) }
    val pager = rememberPagerState(initialPage = messages.lastIndex.coerceAtLeast(0), pageCount = { messages.size.coerceAtLeast(1) })
    val scope = rememberCoroutineScope()
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val entry = remember(story.id) { ToastLedger.beginEntry(story.id) }
    DisposableEffect(entry) { onDispose { ToastLedger.endEntry(entry) } }
    val cardScripts = remember(character.id, character.tavernHelperScripts, settings.pluginStates) { PluginManifests.sessionScripts(character, settings) }
    val allowRemote = false
    var sessionOpen by rememberSaveable(story.id) { mutableStateOf(false) }
    var hasFloatingUi by remember(story.id) { mutableStateOf(false) }
    var sessionView by remember { mutableStateOf<CardSessionWebView?>(null) }
    var cardCommands by remember(story.id) { mutableStateOf(emptyList<CardCommand>()) }
    var commandDialog by rememberSaveable(story.id) { mutableStateOf(false) }
    var customCommand by rememberSaveable(story.id) { mutableStateOf("") }
    val injections = remember(story.id) { CardSession.GenerationInjections() }
    val latestSessionView by rememberUpdatedState(sessionView)
    val injector: (suspend () -> List<InjectedTurn>) = remember(injections) {
        {
            val view = latestSessionView
            injections.collect(view?.let { target -> { id -> target.evaluateJavascript("window.__mioGenerationStarted&&window.__mioGenerationStarted('$id')", null) } })
        }
    }
    DisposableEffect(story.id, cardScripts.isNotEmpty()) {
        if (cardScripts.isNotEmpty()) onInjectorChanged(injector)
        onDispose { if (cardScripts.isNotEmpty()) onInjectorChanged(null) }
    }
    var wasGenerating by remember(story.id) { mutableStateOf(generating) }
    LaunchedEffect(generating) {
        if (wasGenerating && !generating) latestSessionView?.evaluateJavascript("window.__mioGenerationEnded&&window.__mioGenerationEnded()", null)
        wasGenerating = generating
    }
    var pendingRelay by remember(story.id) { mutableStateOf(false) }
    var localWorkshop by remember(story.id) { mutableStateOf(false) }
    fun runCardCommand(raw: String) {
        val text = raw.trim()
        if (text.isBlank()) return
        if (text.removePrefix("/") == "dymod" && cardCommands.none { it.name.removePrefix("/") == "dymod" || "dymod" in it.aliases }) {
            localWorkshop = true
            return
        }
        pendingRelay = !hasFloatingUi
        if (hasFloatingUi) sessionOpen = true
        latestSessionView?.evaluateJavascript("window.triggerSlash(" + org.json.JSONObject.quote(if (text.startsWith("/")) text else "/$text") + ").catch(function(e){})", null)
        onBridgeToast?.invoke("已运行卡片命令 $text")
    }
    val lastMessage = messages.lastOrNull()
    val stableTextKey = if (lastMessage?.status == "running") 0 else (lastMessage?.text?.hashCode() ?: 0)
    var messageStates by remember(story.id) { mutableStateOf(CardSession.states(messages)) }
    var sessionEvents by remember(story.id) { mutableStateOf("[]") }
    LaunchedEffect(messages.size, lastMessage?.status) {
        val events = CardSession.events(messageStates, messages)
        messageStates = CardSession.states(messages)
        if (events.isNotEmpty()) sessionEvents = CardSession.eventsJson(events)
    }
    var directory by rememberSaveable(story.id) { mutableStateOf(false) }
    var immersive by rememberSaveable(story.id) { mutableStateOf(false) }
    BackHandler(enabled = immersive) { immersive = false }
    val toggleReading = { keyboard?.hide(); immersive = !immersive }
    var previousIds by remember(story.id) { mutableStateOf(messages.map { it.id }.toSet()) }
    LaunchedEffect(messages.lastOrNull()?.id) {
        val tail = messages.lastOrNull()
        val appended = tail != null && tail.id !in previousIds
        previousIds = messages.map { it.id }.toSet()
        if (appended) pager.animateScrollToPage(messages.lastIndex)
        else if (pager.currentPage > messages.lastIndex.coerceAtLeast(0)) pager.scrollToPage(messages.lastIndex.coerceAtLeast(0))
    }
    Box(Modifier.fillMaxSize()) {
    val readingInk = Color(android.graphics.Color.parseColor(settings.activeReadingProfile().textColor))
    ReadingBackgroundLayer(settings.activeReadingProfile(), settings.readingBackgrounds)
    LaunchedEffect(requestedMessage) { requestedMessage?.let { id -> val index = messages.indexOfFirst { it.id == id }; if (index >= 0) pager.animateScrollToPage(index); onRequestHandled() } }
    Column(Modifier.fillMaxSize().imePadding()) {
        AnimatedVisibility(visible = !immersive, enter = expandVertically(expandFrom = Alignment.Top), exit = shrinkVertically(shrinkTowards = Alignment.Top)) {
        Column {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Glyph("back", "返回最近聊天", tint = readingInk) }
            Box(Modifier.weight(1f).padding(horizontal = 4.dp).heightIn(min = 48.dp).clipToBounds().pointerInput(story.id, generating) {
                if (!generating) detectTapGestures(onDoubleTap = { onRename() })
            }, contentAlignment = Alignment.Center) {
                key(story.id, story.title) {
                    Text(story.title, fontFamily = RoomSerif, fontSize = 20.sp, color = readingInk,
                        maxLines = 1, softWrap = false, modifier = Modifier.horizontalScroll(rememberScrollState()))
                }
            }
            Row {
                if (onWorkshopSave != null || cardCommands.isNotEmpty()) IconButton(onClick = { commandDialog = true }, modifier = Modifier.testTag("card-commands")) { Glyph("sparkles", "卡片命令", tint = readingInk) }
                IconButton(onClick = { directory = true }) { Glyph("directory", "阅读目录", tint = readingInk) }
                IconButton(onClick = onMenu) { Glyph("more", "故事菜单", tint = readingInk) }
            }
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Mauve.copy(alpha = .18f), thickness = .7.dp)
        }
        }
        HorizontalPager(
            state = pager, modifier = Modifier.weight(1f).fillMaxWidth().testTag("book-pages"),
            key = { index -> messages.getOrNull(index)?.id ?: "empty-page" },
            verticalAlignment = Alignment.Top
        ) { index ->
            val message = messages.getOrNull(index)
            if (message == null) Box(Modifier.fillMaxSize().clickable(onClick = toggleReading).padding(32.dp), contentAlignment = Alignment.Center) {
                Text("故事还未落笔。\n写下你的第一句回应。", fontFamily = RoomSerif, fontSize = 18.sp, lineHeight = 32.sp, color = readingInk.copy(alpha = .8f))
            } else {
                val streaming = message.status == "running"
                var lastVisible by remember(message.id) { mutableStateOf("") }
                val text = if (streaming) live.takeIf { generating && it.isNotBlank() }
                    ?: lastVisible.ifBlank { message.text } else message.text
                SideEffect { if (streaming && text.isNotBlank()) lastVisible = text }
                val readable = remember(text, preset.regexScripts, displayPresets, character.id, character.regexScripts, persona?.name, character.name, messages.size, message.edited) {
                    val placement = if (message.role == "user") 1 else 2
                    val depth = messages.lastIndex - index
                    val macros = TavernMacros(mapOf("char" to character.name, "user" to (persona?.name ?: "我")))
                    val byPreset = displayMessageText(message, text, index, messages.lastIndex, preset, displayPresets, character, persona)
                    displayNames(TavernRegex.apply(byPreset, character.regexScripts, placement, true, depth, edited = message.edited, macros = macros), character, persona)
                }
                BookMessagePage(message, readable, character, persona, settings, text, onMessage, onChoice = { choice -> onDraft((draft + " " + choice).trim()) }, onFlip = { direction -> if (chooseOpening) stepOpening(-direction) else scope.launch { pager.animateScrollToPage((index + direction).coerceIn(0, messages.lastIndex)) } }, onReadingTap = toggleReading, immersive = immersive, generating = generating, story = story, onBridgeSend = onBridgeSend, onBridgeDraft = onBridgeDraft, onBridgeVariables = onBridgeVariables, onBridgeToast = onBridgeToast, onGreeting = if (index == 0 && messages.size == 1) onGreeting else null, onBridgeSlash = { raw ->
                    runCardCommand(raw)
                }, onVariant = { delta -> onVariant(message, delta) })
            }
        }
        AnimatedVisibility(visible = !immersive, enter = expandVertically(expandFrom = Alignment.Bottom), exit = shrinkVertically(shrinkTowards = Alignment.Bottom)) {
        Column {
        if (chooseOpening) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { stepOpening(-1) }) { Text("上一条") }
            Text("开场白 ${openingIndex.takeIf { it >= 0 }?.plus(1) ?: "—"} / ${openings.size}", color = readingInk.copy(alpha = .8f))
            TextButton(onClick = { stepOpening(1) }) { Text("下一条") }
        } else Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp).semantics { contentDescription = "第 ${if (messages.isEmpty()) 0 else pager.currentPage + 1} 页，共 ${messages.size} 页" }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("%02d / %02d".format(if (messages.isEmpty()) 0 else pager.currentPage + 1, messages.size), color = readingInk.copy(alpha = .8f), fontFamily = RoomSerif, fontSize = 11.sp)
            Box(Modifier.weight(1f).height(48.dp), contentAlignment = Alignment.Center) {
                LinearProgressIndicator(progress = { if (messages.isEmpty()) 0f else (pager.currentPage + 1f) / messages.size }, modifier = Modifier.fillMaxWidth().padding(end = 33.dp).height(1.dp), color = Color(0xFFA68DBD), trackColor = Mauve.copy(alpha = .12f), drawStopIndicator = {})
                IconButton(onClick = { scope.launch { pager.animateScrollToPage(messages.lastIndex.coerceAtLeast(0)) } }, enabled = messages.isNotEmpty() && pager.currentPage < messages.lastIndex, modifier = Modifier.align(Alignment.CenterEnd)) {
                    Glyph("last-page", "回到最后一页", modifier = Modifier.size(22.dp), tint = readingInk)
                }
            }
        }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Mauve.copy(alpha = .18f), thickness = .7.dp)
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.Bottom) {
            IconButton(onClick = onOptions) { Glyph("sliders", "会话选项", tint = Mauve.copy(alpha = .75f)) }
            TextField(value = draft, onValueChange = onDraft, placeholder = { Text("写下这一页的回应…", fontFamily = RoomSerif, fontSize = 14.sp, color = readingInk.copy(alpha = .8f)) },
                modifier = Modifier.weight(1f), maxLines = 5, textStyle = LocalTextStyle.current.copy(fontFamily = RoomSerif, fontSize = 16.sp, color = readingInk),
                colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, disabledContainerColor = Color.Transparent, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = Mauve))
            IconButton(onClick = { if (!generating) keyboard?.hide(); onSend() }, enabled = generating || (canSend && draft.isNotBlank())) {
                Glyph(if (generating) "stop" else "feather", if (generating) "停止生成" else "发送", tint = readingInk)
            }
        }
    }
    }
    }
    if (localWorkshop) LocalWorkshopEditor(character, onClose = { localWorkshop = false }, onSave = { draft ->
        localWorkshop = false
        onWorkshopSave?.invoke(character, draft)
    })
    if (character.tavernHelperScripts.isNotEmpty() && PluginManifests.enabled(settings, "tavern-helper")) {
        var scriptSettings by remember(story.id) { mutableStateOf(false) }
        key(character, cardScripts.hashCode()) {
            var preview by remember { mutableStateOf<WorkshopDraft?>(null) }
            preview?.let { draft ->
                AlertDialog(onDismissRequest = { preview = null }, title = { Text("写入角色卡？") },
                    text = { Text("角色：${character.name}\n${draft.summary}\n确认后，本机使用这张卡的故事都会读取修改。") },
                    confirmButton = { TextButton(onClick = { preview = null; onWorkshopSave?.invoke(character, draft) }) { Text("写入角色卡") } },
                    dismissButton = { TextButton(onClick = { preview = null }) { Text("取消") } })
            }
            // Start the script runtime once. Page changes reach it through __mioUpdate.
            val sessionJson = remember(story.id, persona, settings) {
                TavernBridge.sessionJson(story, character, persona, settings, pager.currentPage)
            }
            val sessionUpdateJson = remember(story.id, messages.size, lastMessage?.status, stableTextKey, story.variables, pager.currentPage, persona, settings) {
                TavernBridge.sessionJson(story, character, persona, settings, pager.currentPage, includeScripts = false)
            }
            CardSessionHost(
                bridgeJson = sessionJson,
                scripts = cardScripts,
                allowRemote = allowRemote,
                updateJson = sessionUpdateJson,
                eventsJson = sessionEvents,
                worldbookJson = remember(character.id, character.book) { TavernBridge.worldbookJson(character) },
                modifier = Modifier.fillMaxSize().layout { measurable, constraints ->
                    val panel = measurable.measure(constraints)
                    layout(panel.width, panel.height) { panel.place(if (sessionOpen) 0 else panel.width, 0) }
                }.testTag("card-session-host"),
                interactive = sessionOpen,
                onFloating = { visible ->
                    hasFloatingUi = visible
                    if (visible && pendingRelay) { pendingRelay = false; sessionOpen = true }
                },
                onCommands = { cardCommands = it },
                onInjected = injections::deliver,
                onWorkshopDraft = { raw -> runCatching { WorkshopDraft.parse(raw, character.id) }.onSuccess { preview = it }.onFailure { onBridgeToast?.invoke("工坊草稿无效，未写入") } },
                onToast = { text -> onBridgeToast?.invoke(text) },
                onBridgeSend = onBridgeSend,
                onBridgeDraft = onBridgeDraft,
                onBridgeVariables = onBridgeVariables,
                onEventsConsumed = { sessionEvents = "[]" },
                onClose = { sessionOpen = false },
                onReady = { sessionView = it },
            )
        }
        if (scriptSettings) AlertDialog(onDismissRequest = { scriptSettings = false }, title = { Text("卡片悬浮窗") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("选择要运行的角色脚本，修改将保存到本机角色卡。")
                character.tavernHelperScripts.forEachIndexed { index, row ->
                    val enabled = row.bool("enabled", true)
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(row.str("name").ifBlank { "脚本 ${index + 1}" }, Modifier.weight(1f))
                        Switch(checked = enabled, onCheckedChange = { value ->
                            val rows = character.tavernHelperScripts.toMutableList()
                            rows[index] = row.changed("enabled" to kotlinx.serialization.json.JsonPrimitive(value))
                            onWorkshopSave?.invoke(character, WorkshopDraft.scripts(character.id, rows))
                        })
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { scriptSettings = false }) { Text("完成") } })
        if (!sessionOpen) {
            Surface(
                onClick = { if (hasFloatingUi) sessionOpen = true else scriptSettings = true },
                shape = CircleShape, color = Lilac, shadowElevation = 8.dp,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 8.dp).height(48.dp)
                    .testTag("card-session-toggle").semantics { contentDescription = "打开卡片浮层" },
            ) { Box(contentAlignment = Alignment.Center) { Text("悬浮窗", modifier = Modifier.padding(horizontal = 12.dp), fontSize = 14.sp, color = Ink) } }
        }
        if (sessionOpen) {
            BackHandler { sessionOpen = false }
        }
    }
        if (commandDialog) AlertDialog(
            onDismissRequest = { commandDialog = false },
            title = { Text("卡片命令", fontFamily = RoomSerif) },
            text = {
                Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                    Note(if (cardCommands.isEmpty()) "这张卡片还没有注册命令。" else "这些命令由当前卡片的脚本注册，只在本次会话内可用。")
                    TextButton(onClick = { commandDialog = false; localWorkshop = true }) { Text("打开本地工坊") }
                    cardCommands.forEach { command ->
                        Surface(onClick = { commandDialog = false; runCardCommand(command.name) }, shape = RoundedCornerShape(16.dp), color = Color.Transparent, contentColor = Ink, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 8.dp)) {
                                Text(command.label, fontFamily = RoomSerif, fontSize = 15.sp, color = Ink)
                                if (command.help.isNotBlank()) Text(command.help, fontSize = 12.sp, lineHeight = 18.sp, color = Muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                    OutlinedTextField(value = customCommand, onValueChange = { customCommand = it.take(200) }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp), singleLine = true, label = { Text("斜杠命令") }, placeholder = { Text("/dymod") }, textStyle = LocalTextStyle.current.copy(fontFamily = RoomSerif, fontSize = 15.sp, color = Ink))
                    Note("也可以直接输入斜杠命令；未注册的命令会提示不支持。")
                }
            },
            confirmButton = { TextButton(onClick = { val input = customCommand.trim(); commandDialog = false; customCommand = ""; if (input.isNotBlank()) runCardCommand(input) }, enabled = customCommand.isNotBlank()) { Text("运行") } },
            dismissButton = { TextButton(onClick = { commandDialog = false }) { Text("关闭") } }
        )
    }
    if (directory) ModalBottomSheet(onDismissRequest = { directory = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text("阅读目录", fontFamily = RoomSerif, fontSize = 22.sp, color = Ink)
            Note("${messages.size} 页 · 每一页，都是故事的一部分")
            if (messages.isEmpty()) Note("写下第一句回应后，目录会出现在这里。")
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(messages, key = { _, message -> message.id }) { index, message ->
                    Surface(onClick = { directory = false; scope.launch { pager.animateScrollToPage(index.coerceAtMost(messages.lastIndex)) } }, shape = RoundedCornerShape(16.dp), color = if (pager.currentPage == index) Lilac else Color.Transparent, contentColor = Ink) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Text("%02d".format(index + 1), fontFamily = RoomSerif, color = Mauve)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(if (message.role == "user") "${persona?.name ?: "你"} · 回应" else "${character.name} · 叙述", fontFamily = RoomSerif, color = Ink)
                                Text(message.text.replace('\n', ' ').ifBlank { "正在写下故事…" }, fontSize = 12.sp, lineHeight = 20.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable internal fun BookMessagePage(message: Message, readable: String, character: Character, persona: Persona?, settings: Settings, raw: String, onMessage: (Message) -> Unit, onChoice: (String) -> Unit, onFlip: (Int) -> Unit = {}, onReadingTap: () -> Unit = {}, immersive: Boolean = false, generating: Boolean = false, story: Story? = null, onBridgeSend: ((String) -> Unit)? = null, onBridgeDraft: ((String) -> Unit)? = null, onBridgeVariables: ((String) -> Unit)? = null, onBridgeToast: ((String) -> Unit)? = null, onBridgeSlash: ((String) -> Unit)? = null, onGreeting: ((Int) -> Unit)? = null, onVariant: (Int) -> Unit = {}) {
    val profile = settings.activeReadingProfile()
    val bridgeJson = remember(story, message, generating, character, persona, settings) {
        if (story == null || (generating && message.status == "running")) "" else TavernBridge.json(story, message, character, persona, settings)
    }
    val user = message.role == "user"
    val accent = if (user) Color(0xFFA57C96) else Color(0xFFA68DBD)
    val avatar = if (user) persona?.avatarPng.orEmpty() else character.avatarPng
    val bitmap = remember(avatar) { if (avatar.isBlank()) null else runCatching {
        val bytes = java.util.Base64.getDecoder().decode(avatar)
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = (maxOf(bounds.outWidth, bounds.outHeight) / 900).coerceAtLeast(1) }
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    }.getOrNull() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (if (user) profile.showPortrait else profile.showCharacterPortrait) Box(Modifier.testTag("book-avatar-${message.id}").align(androidx.compose.ui.BiasAlignment(if (profile.portraitBySpeaker) { if (user) -1f else 1f } else profile.portraitX * 2f - 1f, profile.portraitY * 2f - 1f)).width(maxWidth * profile.portraitScale).height(maxHeight * (profile.portraitScale * .78f)).graphicsLayer { alpha = profile.portraitAlpha; compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
            drawContent()
            drawRect(Brush.radialGradient(0f to Color.Black, .35f to Color.Black, 1f to Color.Transparent, center = androidx.compose.ui.geometry.Offset(size.width * .5f, size.height * .6f), radius = maxOf(size.width, size.height) * .85f), blendMode = BlendMode.DstIn)
            drawRect(Brush.horizontalGradient(0f to Color.Transparent, .12f to Color.Black, .88f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            drawRect(Brush.verticalGradient(0f to Color.Transparent, .2f to Color.Black, .9f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
        }, contentAlignment = Alignment.BottomCenter) {
            if (bitmap != null) Image(bitmap, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            else Text(if (user) persona?.name?.take(1) ?: "你" else character.initials.ifBlank { character.name.take(1) }, fontFamily = RoomSerif, fontSize = 160.sp, color = accent)
        }
        Column(Modifier.fillMaxSize().testTag("book-page-${message.id}").padding(start = profile.paddingLeft.dp, end = profile.paddingRight.dp, top = profile.paddingTop.dp, bottom = profile.paddingBottom.dp)) {
            AnimatedVisibility(visible = !immersive, enter = expandVertically(), exit = shrinkVertically()) {
            Column(Modifier.clickable(onClick = onReadingTap)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 24.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HorizontalDivider(Modifier.weight(1f), color = accent.copy(alpha = .25f), thickness = .5.dp)
                Text("✦", color = accent.copy(alpha = .65f), fontSize = 12.sp)
                Text("故事正文", fontFamily = RoomSerif, color = Muted, fontSize = 13.sp)
                Text("✦", color = accent.copy(alpha = .65f), fontSize = 12.sp)
                HorizontalDivider(Modifier.weight(1f), color = accent.copy(alpha = .25f), thickness = .5.dp)
            }
            Row(Modifier.padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.width(2.dp).height(18.dp).background(accent))
                Text(if (user) "${persona?.name ?: "你"} · 回应" else "${character.name} · 叙述", color = accent, fontFamily = RoomSerif, fontSize = 15.sp)
            }
            }
            }
            ReaderWebContent(readable.ifBlank { if (message.status == "error") "未收到回复，请长按本页重试。" else "正在写下故事…" }, profile, settings.readingFonts, Modifier.weight(1f).fillMaxWidth().testTag("book-body-${message.id}"), onLongPress = { visible -> onMessage(message.copy(text = visible.ifBlank { readable })) }, onFlip = onFlip, scopeId = message.id, onReadingTap = onReadingTap, live = message.status == "running", allowRemote = false, moduleScripts = emptyList(), bridgeJson = bridgeJson, onBridgeSend = onBridgeSend, onBridgeDraft = onBridgeDraft, onBridgeVariables = onBridgeVariables, onBridgeToast = onBridgeToast, onBridgeSlash = onBridgeSlash, onGreeting = onGreeting)

            if (!generating && message.status != "running" && message.variants.size > 1) VariantSwitch(message, accent, onVariant)

            if (!user && !immersive) {
                val choices = remember(raw) { Regex("<w2g>([\\s\\S]*?)</w2g>").find(raw)?.groupValues?.get(1)?.lines()?.map(String::trim)?.filter(String::isNotBlank).orEmpty() }
                if (choices.isNotEmpty()) {
                    var expanded by rememberSaveable(message.id) { mutableStateOf(false) }
                    TextButton(onClick = { expanded = !expanded }) { Glyph("sliders"); Spacer(Modifier.width(8.dp)); Text(if (expanded) "收起行动选项" else "行动选项 · ${choices.size}") }
                    if (expanded) choices.forEach { choice -> OutlinedButton(onClick = { onChoice(choice.replace(Regex("^[A-Z][：:]\\s*"), "")) }, modifier = Modifier.fillMaxWidth()) { Text(choice) } }
                }
            }
            if (message.status == "partial" && !immersive) Text("生成已中断 · 内容已保留", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 16.dp))
        }
    }
}



@Composable
internal fun VariantSwitch(message: Message, accent: androidx.compose.ui.graphics.Color, onSwitch: (Int) -> Unit) {
    if (message.variants.size <= 1) return
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onSwitch(-1) }, modifier = Modifier.size(40.dp)) { Glyph("back", "上一个版本", tint = accent.copy(alpha = .7f)) }
        Text("${message.variantIndex + 1} / ${message.variants.size}", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(horizontal = 6.dp))
        IconButton(onClick = { onSwitch(1) }, modifier = Modifier.size(40.dp)) { Glyph("next", "下一个版本", tint = accent.copy(alpha = .7f)) }
    }
}

@Composable
internal fun PresetOptionsDialog(story: Story, preset: Preset, onClose: () -> Unit, onSettings: () -> Unit, onToggle: (PromptEntry, Boolean) -> Unit) {
    Dialog(onDismissRequest = onClose) {
        Surface(shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).padding(horizontal = 24.dp)) {
            TextButton(onClick = onClose, modifier = Modifier.align(Alignment.End)) { Text("完成") }
            Text("${preset.name} · 会话选项", fontFamily = RoomSerif, fontSize = 18.sp, color = Ink)
            Text("当前开启约 ${"%,d".format(PromptEngine.presetTokens(preset, story))} tokens（估算）", fontSize = 12.sp, color = Muted)
            LazyColumn(Modifier.testTag("preset-options")) {
            item { TextButton(onClick = onSettings) { Text("故事身份与预设"); Glyph("next", modifier = Modifier.size(16.dp)) } }
            val chatEntry = PromptEngine.chatModeEntry(preset)
            if (chatEntry != null && story.mode == "chat") item { Note("「聊天模式」默认开启；开启时文风、字数、视角、行动选项与总结类条目暂时停用。取消勾选后按预设原本的小说格式回复，系统会记住你的选择。") }
            val entries = preset.entries.filter { PromptEngine.isOption(it) && !(story.mode != "chat" && it.id == MEOWSSIAH_CHAT_ID) }
            if (entries.isEmpty()) item { Note("预设暂无选项，可在条目编辑中添加。") }
            entries.groupBy { it.group.ifBlank { "其他选项" } }.toList().sortedBy { (group, _) -> if (group == "聊天模式") 0 else 1 }.forEach { (group, rows) ->
                item { Text(group, color = Mauve, modifier = Modifier.padding(vertical = 8.dp)) }
                items(rows) { entry ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { onToggle(entry, entry.exclusive || !PromptEngine.enabled(entry, preset, story)) }, verticalAlignment = Alignment.CenterVertically) {
                        Text(entry.optionName, modifier = Modifier.weight(1f), fontSize = 14.sp, color = Ink)
                        if (entry.exclusive) RadioButton(selected = PromptEngine.enabled(entry, preset, story), onClick = { onToggle(entry, true) })
                        else Switch(checked = PromptEngine.enabled(entry, preset, story), onCheckedChange = { value -> onToggle(entry, value) })
                    }
                }
            }
        }
    }
    }
    }
}
