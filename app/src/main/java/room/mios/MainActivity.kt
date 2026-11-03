package room.mios

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.io.InputStream

private fun InputStream.readLimitedText(limit: Int): String = bufferedReader().use { reader ->
    val result = StringBuilder(); val buffer = CharArray(8192)
    while (true) { val count = reader.read(buffer); if (count < 0) break; require(result.length + count <= limit) { "文件过大，无法导入" }; result.append(buffer, 0, count) }
    result.toString()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        setContent { MioTheme { MioApp() } }
    }
}

@Composable fun MioApp(vm: MioViewModel = viewModel()) {
    val data by vm.data.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val ready by vm.ready.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val running by vm.runningStory.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var route by rememberSaveable { mutableStateOf("") }
    var storyId by rememberSaveable { mutableStateOf<String?>(null) }
    var character by remember { mutableStateOf<Character?>(null) }
    var persona by remember { mutableStateOf<Persona?>(null) }
    var preset by remember { mutableStateOf<Preset?>(null) }
    var confirmRestore by remember { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) vm.action { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(vm.exportData()) } ?: error("无法写入文件") }; vm.notice.value = "已导出本地数据，不包含 API 密钥" }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.action { confirmRestore = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.readLimitedText(20_000_000) ?: error("无法读取文件") } }
    }
    val presetImport = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.action { val raw = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.readLimitedText(2_000_000) ?: error("无法读取文件") }; vm.importPreset(raw) }
    }
    val cardImport = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.action {
            val bytes = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { stream -> val bytes = stream.readBytesLimited(20_000_000); bytes } ?: error("无法读取角色卡") }
            vm.importCharacter(bytes)
        }
    }
    LaunchedEffect(notice) { if (notice.isNotBlank()) { snackbar.showSnackbar(notice); vm.clearNotice() } }
    val story = data.stories.find { it.id == storyId }
    BackHandler(storyId != null || route.isNotBlank()) { if (route.isNotBlank()) route = "" else storyId = null }
    Scaffold(containerColor = Paper, snackbarHost = { SnackbarHost(snackbar) }, bottomBar = {
        if (storyId == null && route.isBlank()) NavigationBar(containerColor = Color(0xFFFCF9F7), tonalElevation = 0.dp) {
            listOf("最近聊天" to "chat", "联系人" to "people", "设置" to "settings").forEachIndexed { index, (label, icon) ->
                NavigationBarItem(selected = tab == index, onClick = { tab = index }, icon = { Glyph(icon) }, label = { Text(label) }, colors = NavigationBarItemDefaults.colors(indicatorColor = Lilac, selectedIconColor = Mauve, selectedTextColor = Mauve, unselectedIconColor = Muted, unselectedTextColor = Muted))
            }
        }
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (!ready) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else when {
                route == "ai" -> ChannelSettings(settings, vm) { route = "" }
                route == "parameters" || route == "memory" || route == "reading" -> SettingsEditor(route, settings, vm) { route = "" }
                route == "presets" -> Page("预设", "让每段故事，有自己的语气", { route = "" }, actions = { IconButton(onClick = { presetImport.launch(arrayOf("application/json", "text/*")) }) { Glyph("upload", "导入预设") }; IconButton(onClick = { preset = Preset(entries = defaultPreset().entries) }) { Glyph("plus", "新增预设") } }) {
                    item { Note("使用 SillyTavern prompts / prompt_order 编排；预设独立管理正则。网页扩展保留但不执行。") }
                    items(data.presets, key = { it.id }) { p -> MenuRow("book", p.name, "${p.entries.size} 个条目 · ${p.entries.count { PromptEngine.isOption(it) }} 个选项") { preset = p } }
                }
                route == "personas" -> Page("用户角色", "这一次，你是谁？", { route = "" }, actions = { IconButton(onClick = { persona = Persona() }) { Glyph("plus", "新增用户角色") } }) {
                    items(data.personas, key = { it.id }) { p ->
                        Column { Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { vm.activatePersona(p.id) }, verticalAlignment = Alignment.CenterVertically) { RadioButton(selected = data.activePersonaId == p.id, onClick = { vm.activatePersona(p.id) }); Avatar(p, 40); Spacer(Modifier.width(8.dp)); Text(if (data.activePersonaId == p.id) "已激活 · ${p.name}" else p.name) }; MenuRow("people", "编辑 ${p.name}", p.description.ifBlank { "添加你的故事身份" }) { persona = p } }
                    }
                    item { Note("激活身份用于新故事。已有故事可在房间设置中单独切换。") }
                }
                route == "story" && story != null -> StorySettings(story, data, vm, onBack = { route = "" }, onDelete = { vm.deleteStory(story.id); storyId = null; route = "" })
                story != null -> key(story.id) { ChatScreen(story, data, settings, vm, onBack = { storyId = null }, onSettings = { route = "story" }, onOpenStory = { id -> vm.openStory(id) { storyId = it } }) }
                tab == 0 -> HomeScreen(data, onOpen = { id -> vm.openStory(id) { storyId = it } }, onNew = { tab = 1 })
                tab == 1 -> ContactsScreen(data, onImport = { cardImport.launch(arrayOf("application/json", "image/png", "application/octet-stream")) }, onEdit = { character = it }, onChat = { c -> val existing = data.latestStory(c.id); if (existing != null) vm.openStory(existing.id) { storyId = it } else vm.newStory(c) { id -> storyId = id } })
                else -> SettingsHome(onOpen = { route = it }, onExport = { export.launch("mios-room-backup.json") }, onImport = { import.launch(arrayOf("application/json")) })
            }
        }
    }
    character?.let { c -> CharacterEditor(c, onClose = { character = null }, onSave = { vm.saveCharacter(it); character = null }) }
    persona?.let { p -> PersonaEditor(p, onClose = { persona = null }, onSave = { vm.savePersona(it); persona = null }) }
    preset?.let { p -> PresetEditor(p, onClose = { preset = null }, onSave = { vm.savePreset(it); preset = null }) }
    if (confirmRestore != null) AlertDialog(onDismissRequest = { confirmRestore = null }, title = { Text("恢复本地备份？") }, text = { Text("这会替换当前角色、聊天、预设与记忆。请先导出现有数据。API 密钥和设置不受影响。") }, confirmButton = { TextButton(enabled = running == null, onClick = { vm.restore(confirmRestore!!); confirmRestore = null }) { Text("替换并恢复") } }, dismissButton = { TextButton(onClick = { confirmRestore = null }) { Text("取消") } })
}

@Composable fun Page(title: String, subtitle: String = "", onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = if (onBack == null) 24.dp else 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onClick = onBack) { Glyph("back", "返回") }
            Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.headlineMedium); if (subtitle.isNotBlank()) Text(subtitle, color = Muted, style = MaterialTheme.typography.bodyMedium) }
            actions()
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp, 16.dp, 24.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
    }
}
@Composable fun Note(text: String) { Text(text, style = MaterialTheme.typography.bodyMedium, color = Muted, modifier = Modifier.padding(vertical = 8.dp)) }
@Composable fun MenuRow(icon: String, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(44.dp).background(Lilac, RoundedCornerShape(14.dp)), contentAlignment = Alignment.Center) { Glyph(icon, tint = Mauve) }
            Column(Modifier.weight(1f)) { Text(title, fontSize = 16.sp); Text(subtitle, fontSize = 13.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            Glyph("next", tint = Muted)
        }
    }
}

@Composable fun HomeScreen(data: AppData, onOpen: (String) -> Unit, onNew: () -> Unit) {
    Page("Mio’s room", "留一点时间，给故事里的你。", actions = { IconButton(onClick = onNew) { Glyph("plus", "选择角色") } }) {
        item {
            Box(Modifier.fillMaxWidth().height(200.dp).background(Brush.linearGradient(listOf(Color(0xFFECE6EF), Color(0xFFF1E5E4), Color(0xFFF3EDE6))), RoundedCornerShape(28.dp))) {
                Botanical(Modifier.align(Alignment.BottomEnd).padding(end = 8.dp).width(105.dp).height(170.dp))
                Column(Modifier.padding(24.dp).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Glyph("leaf", tint = Mauve); Text("一隅 · 一段故事", fontSize = 12.sp, color = Mauve) }
                    Text("把日常放轻，\n让故事慢慢发生。", fontFamily = FontFamily.Serif, fontSize = 25.sp, lineHeight = 37.sp, color = Ink)
                    Text("YOUR LITTLE ROOM", fontSize = 10.sp, letterSpacing = 2.sp, color = Muted)
                }
            }
        }
        item { Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Text("最近的故事", fontSize = 19.sp, fontFamily = FontFamily.Serif); Text("${data.stories.size} 段相遇", fontSize = 12.sp, color = Muted) } }
        if (data.stories.isEmpty()) item { Note("这里还很安静。到联系人中创建一位角色，开始你的第一段故事。") }
        items(data.stories.sortedWith(compareByDescending<Story> { it.pinned }.thenByDescending { it.updated }), key = { it.id }) { story ->
            val character = data.characters.find { it.id == story.characterId } ?: return@items
            Surface(onClick = { onOpen(story.id) }, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Avatar(character)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(character.name, fontSize = 18.sp, fontFamily = FontFamily.Serif); Text(if (story.id == "sample") "示例" else if (story.pinned) "置顶" else "故事", fontSize = 11.sp, color = Mauve) }
                        Text(story.title, fontSize = 12.sp, color = Mauve)
                        Text(story.messages.lastOrNull()?.text?.replace('\n', ' ')?.ifBlank { "等待回复" } ?: "新的故事", color = Muted, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        item { Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { Glyph("moon", modifier = Modifier.size(14.dp), tint = Muted); Spacer(Modifier.width(8.dp)); Text("故事与记忆，安放在此刻。", fontSize = 12.sp, color = Muted) } }
    }
}
@Composable fun ContactsScreen(data: AppData, onImport: () -> Unit, onEdit: (Character) -> Unit, onChat: (Character) -> Unit) {
    Page("联系人", "每一次相遇，都有自己的故事。", actions = { IconButton(onClick = onImport) { Glyph("upload", "导入角色卡") }; IconButton(onClick = { onEdit(Character()) }) { Glyph("plus", "新建角色") } }) {
        item { Note("选择一位角色，开始独立的故事。角色资料和聊天记录都保存在本机。") }
        items(data.characters, key = { it.id }) { c ->
            Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) { Avatar(c, 64); Column(Modifier.weight(1f)) { Text(c.name, fontFamily = FontFamily.Serif, fontSize = 23.sp); Text(c.personality.ifBlank { "等待了解的故事角色" }, fontSize = 13.sp, color = Muted, maxLines = 2) }; IconButton(onClick = { onEdit(c) }) { Glyph("edit", "编辑 ${c.name}") } }
                    Text(c.description.ifBlank { "为这位角色写下第一段介绍。" }, color = Muted, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    OutlinedButton(onClick = { onChat(c) }, modifier = Modifier.fillMaxWidth()) { Glyph("chat"); Spacer(Modifier.width(8.dp)); Text(if (data.stories.any { it.characterId == c.id }) "继续会话" else "开启新故事") }
                }
            }
        }
    }
}
@Composable fun SettingsHome(onOpen: (String) -> Unit, onExport: () -> Unit, onImport: () -> Unit) {
    Page("设置", "让这里，成为你喜欢的样子。") {
        item { Surface(color = Sage.copy(alpha = .65f), shape = RoundedCornerShape(24.dp)) { Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) { Glyph("leaf", tint = Color(0xFF76806E)); Column { Text("你的私人房间", fontFamily = FontFamily.Serif, fontSize = 20.sp); Text("本地保存 · 仅调用 AI 时联网", fontSize = 13.sp, color = Muted) } } } }
        item { Text("AI 与故事", color = Muted, fontSize = 13.sp) }
        item { MenuRow("sparkles", "AI 连接", "DeepSeek / 自定义兼容接口") { onOpen("ai") } }
        item { MenuRow("sliders", "生成参数", "温度、回复长度与上下文预算") { onOpen("parameters") } }
        item { MenuRow("memory", "记忆模型", "智谱 Embedding-3 · 本地检索") { onOpen("memory") } }
        item { MenuRow("book", "提示词预设", "条目编排与会话选项") { onOpen("presets") } }
        item { MenuRow("people", "用户角色", "在故事中使用的身份") { onOpen("personas") } }
        item { Text("我的房间", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
        item { MenuRow("moon", "阅读外观", "字号与行距") { onOpen("reading") } }
        item { MenuRow("download", "导出本地备份", "角色、预设、聊天与记忆；不含密钥", onExport) }
        item { MenuRow("upload", "恢复备份", "从本机 JSON 文件恢复", onImport) }
        item { Note("Mio’s room  0.1.0\n原生 Android · 无账号 · 无遥测\n字体和图标随应用提供。") }
    }
}

@Composable fun ChatScreen(story: Story, data: AppData, settings: Settings, vm: MioViewModel, onBack: () -> Unit, onSettings: () -> Unit, onOpenStory: (String) -> Unit) {
    val character = data.characters.find { it.id == story.characterId } ?: return
    val persona = data.personas.find { it.id == story.personaId }
    val preset = data.presets.find { it.id == story.presetId } ?: data.presets.first()
    val running by vm.runningStory.collectAsStateWithLifecycle()
    val live by vm.liveText.collectAsStateWithLifecycle()
    var draft by rememberSaveable(story.id) { mutableStateOf(story.draft) }
    var options by rememberSaveable(story.id) { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Message?>(null) }
    var editing by remember { mutableStateOf<Message?>(null) }
    var deletion by remember { mutableStateOf<Message?>(null) }
    var conversations by remember { mutableStateOf(false) }
    fun flushDraft() { if (running != story.id && draft != story.draft) vm.updateStory(story.id) { it.copy(draft = draft) } }
    BackHandler { flushDraft(); onBack() }
    val list = rememberLazyListState()
    var follow by remember(story.id) { mutableStateOf(true) }
    LaunchedEffect(draft) { kotlinx.coroutines.delay(350); if (draft != story.draft) vm.updateStory(story.id) { it.copy(draft = draft) } }
    LaunchedEffect(story.draft) { if (story.draft.isEmpty() && running == story.id) draft = "" }
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) follow = !list.canScrollForward }
    LaunchedEffect(story.messages.size, live) { if (follow && story.messages.isNotEmpty()) list.scrollToItem(story.messages.lastIndex + 1) }
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { flushDraft(); onBack() }) { Glyph("back", "返回最近聊天") }; Avatar(character, 40)
            Column(Modifier.weight(1f).padding(start = 12.dp)) { Text(character.name, fontFamily = FontFamily.Serif, fontSize = 21.sp); Text(story.title, fontSize = 11.sp, color = Muted, maxLines = 1) }
            IconButton(onClick = { flushDraft(); conversations = true }) { Glyph("book", "会话管理") }
            IconButton(onClick = { flushDraft(); onSettings() }) { Glyph("settings", "故事设置与记忆") }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .5f))
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(28.dp, 24.dp, 28.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
            item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { Glyph("leaf", modifier = Modifier.size(16.dp), tint = Color(0xFF8B957F)); Spacer(Modifier.width(8.dp)); Text(if (story.id == "sample") "故事的开始 · 本地示例" else "故事的开始", fontSize = 12.sp, color = Muted) } }
            items(story.messages, key = { it.id }) { message ->
                Column(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (message.role == "user" && persona != null) { Avatar(persona, 28); Spacer(Modifier.width(8.dp)) }; Text(if (message.role == "user") persona?.name ?: "我" else character.name, color = if (message.role == "user") Color(0xFF78836F) else Mauve, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        IconButton(onClick = { selected = message }, modifier = Modifier.size(48.dp), enabled = running != story.id) { Glyph("more", "消息操作", modifier = Modifier.size(18.dp), tint = Muted) }
                    }
                    val text = if (message.status == "running" && running == story.id) live.ifBlank { message.text } else message.text
                    val readable = remember(text, preset.regexScripts, persona?.name, character.name, story.messages.size, message.edited) { TavernRegex.apply(text, preset.regexScripts, if (message.role == "user") 1 else 2, true, story.messages.lastIndex - story.messages.indexOf(message), edited = message.edited, macros = TavernMacros(mapOf("char" to character.name, "user" to (persona?.name ?: "我")))) }
                    Text(readable.ifBlank { if (message.status == "error") "未收到回复，请重试。" else "正在写下故事…" }, fontFamily = FontFamily.Serif, fontSize = settings.fontSize.sp, lineHeight = (settings.fontSize * settings.lineHeight).sp, color = Ink)
                    if (message.role == "assistant") {
                        val choices = Regex("<w2g>([\\s\\S]*?)</w2g>").find(text)?.groupValues?.get(1)?.lines()?.map(String::trim)?.filter(String::isNotBlank).orEmpty()
                        if (choices.isNotEmpty()) {
                            var expanded by remember(message.id) { mutableStateOf(false) }
                            TextButton(onClick = { expanded = !expanded }) { Glyph("sliders"); Spacer(Modifier.width(8.dp)); Text(if (expanded) "收起行动选项" else "行动选项 · ${choices.size}") }
                            if (expanded) choices.forEach { choice -> OutlinedButton(onClick = { draft = (draft + " " + choice.replace(Regex("^[A-Z][：:]\\s*"), "")).trim() }, modifier = Modifier.fillMaxWidth()) { Text(choice) } }
                        }
                    }
                    if (message.status == "partial") Text("生成已中断 · 内容已保留", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
        if (options) Surface(color = Color(0xFFF0EBF0)) {
            Column(Modifier.fillMaxWidth().heightIn(max = 220.dp).verticalScroll(rememberScrollState()).padding(16.dp)) {
                Text("${preset.name} · 会话选项", fontSize = 13.sp, color = Mauve)
                val entries = preset.entries.filter { PromptEngine.isOption(it) }
                if (entries.isEmpty()) Note("预设暂无选项，可在条目编辑中添加。")
                entries.groupBy { it.group.ifBlank { "其他选项" } }.forEach { (group, rows) ->
                    Text(group, color = Mauve, modifier = Modifier.padding(vertical = 8.dp))
                    rows.forEach { entry -> Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { vm.updateStory(story.id) { PromptEngine.toggle(it, preset, entry, if (entry.exclusive) true else !PromptEngine.enabled(entry, preset, it)) } }, verticalAlignment = Alignment.CenterVertically) { Text(entry.optionName, modifier = Modifier.weight(1f), fontSize = 14.sp); if (entry.exclusive) RadioButton(selected = PromptEngine.enabled(entry, preset, story), onClick = { vm.updateStory(story.id) { PromptEngine.toggle(it, preset, entry, true) } }) else Switch(checked = PromptEngine.enabled(entry, preset, story), onCheckedChange = { value -> vm.updateStory(story.id) { PromptEngine.toggle(it, preset, entry, value) } }) } }
                }

            }
        }
        Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.Bottom) {
                IconButton(onClick = { options = !options }) { Glyph("sliders", "会话选项", tint = if (options) Mauve else Muted) }
                OutlinedTextField(value = draft, onValueChange = { draft = it }, placeholder = { Text("写下你的回应…", fontSize = 14.sp) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(24.dp), maxLines = 5)
                IconButton(onClick = { if (running == story.id) vm.stop() else { follow = true; vm.send(story.id, draft) } }, enabled = running == story.id || (running == null && draft.isNotBlank())) { Glyph(if (running == story.id) "stop" else "send", if (running == story.id) "停止生成" else "发送", tint = Mauve) }
            }
        }
    }
    if (conversations) ConversationManager(character, story, data, vm, { conversations = false }, { id -> conversations = false; onOpenStory(id) }, { conversations = false; onBack() })
    selected?.let { message -> AlertDialog(onDismissRequest = { selected = null }, title = { Text("这段文字") }, text = { Column { TextButton(onClick = { editing = message; selected = null }) { Text("编辑") }; TextButton(onClick = { vm.remember(story.id, message); selected = null }) { Text("存为记忆") }; if (message.id == story.messages.lastOrNull()?.id && story.messages.any { it.role == "user" }) TextButton(onClick = { vm.send(story.id, "", regenerate = true); selected = null }) { Text("重新生成最后回复") }; TextButton(onClick = { deletion = message; selected = null }) { Text("删除", color = MaterialTheme.colorScheme.error) } } }, confirmButton = { TextButton(onClick = { selected = null }) { Text("关闭") } }) }
    editing?.let { message -> TextEditorDialog("编辑消息", message.text, onClose = { editing = null }, onSave = { vm.editMessage(story.id, message, it); editing = null }) }
    deletion?.let { message -> AlertDialog(onDismissRequest = { deletion = null }, title = { Text("删除这条消息？") }, text = { Text("关联记忆也会移除，避免回忆到已删除的内容。") }, confirmButton = { TextButton(onClick = { vm.editMessage(story.id, message, null); deletion = null }) { Text("删除") } }, dismissButton = { TextButton(onClick = { deletion = null }) { Text("取消") } }) }
}
