package room.mios

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) android.webkit.WebView.setWebContentsDebuggingEnabled(true)
        if (android.os.Build.VERSION.SDK_INT >= 31) splashScreen.setOnExitAnimationListener { it.remove() }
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
    var coverTarget by remember { mutableStateOf<Character?>(null) }
    var avatarLibrary by rememberSaveable { mutableStateOf(false) }
    var persona by remember { mutableStateOf<Persona?>(null) }
    var preset by remember { mutableStateOf<Preset?>(null) }
    var confirmRestore by remember { mutableStateOf<java.io.File?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val bundledCovers = remember { context.assets.list("avatar-presets").orEmpty().sorted().mapNotNull { name -> runCatching { context.assets.open("avatar-presets/$name").use { android.util.Base64.encodeToString(it.readBytes(), android.util.Base64.NO_WRAP) } }.getOrNull() } }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.action { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { vm.exportData(it) } ?: error("无法写入文件") }; vm.notice.value = "已导出本地数据，不包含 API 密钥" }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.action { confirmRestore = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { stream -> java.io.File(context.cacheDir, "pending-backup-${newId()}").apply { outputStream().use { out -> val buffer = ByteArray(32768); var total = 0L; while (true) { val n = stream.read(buffer); if (n < 0) break; total += n; require(total <= BackupCodec.MAX_BYTES) { "备份超过 160 MB" }; out.write(buffer, 0, n) } } } } ?: error("无法读取文件") } }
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
    val coverImport = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.action {
            val bitmap = withContext(Dispatchers.IO) { val source = loadAvatarSource(context, uri); try { val out = java.io.ByteArrayOutputStream(); source.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, out); source.recycle(); out.toByteArray() } finally { if (!source.isRecycled) source.recycle() } }
            val encoded = android.util.Base64.encodeToString(bitmap, android.util.Base64.NO_WRAP)
            vm.updateData { it.copy(avatarLibrary = (it.avatarLibrary + encoded).distinct()) }
            vm.notice.value = "图片已加入本地图片库"
        }
    }
    LaunchedEffect(notice) { if (notice.isNotBlank()) { snackbar.showSnackbar(notice); vm.clearNotice() } }
    val story = data.stories.find { it.id == storyId }
    BackHandler(storyId != null || route.isNotBlank()) { if (route.isNotBlank()) route = "" else storyId = null }
    if (!ready) { RoomLoadingScreen(); return }
    Box(Modifier.fillMaxSize()) {
    val background = if (storyId == null && route.isBlank()) when (tab) {
        0 -> R.drawable.home_background
        1 -> if (!avatarLibrary) R.drawable.contacts_background else R.drawable.chat_background
        2 -> R.drawable.settings_background
        else -> R.drawable.chat_background
    } else R.drawable.chat_background
    if (storyId != null && route.isBlank()) ReadingBackgroundLayer(settings.activeReadingProfile(), settings.readingBackgrounds, Modifier.fillMaxSize()) else background.let { androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(it), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    Scaffold(containerColor = Color.Transparent, snackbarHost = { SnackbarHost(snackbar) }, bottomBar = {
        if (storyId == null && route.isBlank()) Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth().aspectRatio(3f), contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxWidth(.9f).fillMaxHeight(.56f).background(Color(0x65F4EEFF), CircleShape))
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.navigation_frame), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                Row(Modifier.fillMaxWidth().padding(horizontal = 36.dp).offset(y = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    listOf("最近聊天" to "chat", "联系人" to "people", "设置" to "settings").forEachIndexed { index, (label, icon) ->
                        val active = tab == index
                        val color by androidx.compose.animation.animateColorAsState(if (active) Color(0x75BBA2CD) else Color.Transparent, label = "navigation")
                        IconButton(onClick = { tab = index; avatarLibrary = false }, modifier = Modifier.size(48.dp)) {
                            Box(Modifier.size(32.dp).background(color, CircleShape), contentAlignment = Alignment.Center) { Glyph(icon, label, modifier = Modifier.size(21.dp), tint = Ink) }
                        }
                    }
                }
            }
        }
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                route == "chatAppearance" -> ChatAppearanceScreen(settings, vm) { route = "" }
                route == "plugins" -> PluginManagerScreen(settings, vm) { route = "" }
                route == "ai" -> ChannelSettings(settings, vm) { route = "" }
                route == "parameters" || route == "memory" || route == "reading" -> SettingsEditor(route, settings, vm) { route = "" }
                route == "presets" -> Page("预设", "让每段故事，有自己的语气", { route = "" }, actions = { IconButton(onClick = { presetImport.launch(arrayOf("application/json", "text/*")) }) { Glyph("upload", "导入预设") }; IconButton(onClick = { preset = Preset(entries = defaultPreset().entries) }) { Glyph("plus", "新增预设") } }) {
                    item { Note("使用 SillyTavern prompts / prompt_order 编排；预设独立管理正则。网页扩展保留但不执行。") }
                    item { Note("默认预设用于新会话；已有会话可在「切换预设」中单独选择。") }
                    items(data.presets, key = { it.id }) { p ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { MenuRow("book", p.name, "${if (data.defaultPresetId == p.id) "默认 · " else ""}${p.entries.size} 个条目 · ${p.entries.count { PromptEngine.isOption(it) }} 个选项") { preset = p } }
                            TextButton(modifier = Modifier.heightIn(min = 48.dp), onClick = { vm.updateData { it.copy(defaultPresetId = p.id) } }) { Text(if (data.defaultPresetId == p.id) "默认" else "设为默认") }
                        }
                    }
                }
                route == "personas" -> Page("用户角色", "这一次，你是谁？", { route = "" }, actions = { IconButton(onClick = { persona = Persona() }) { Glyph("plus", "新增用户角色") } }) {
                    items(data.personas, key = { it.id }) { p ->
                        Column { Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { vm.activatePersona(p.id) }, verticalAlignment = Alignment.CenterVertically) { RadioButton(selected = data.activePersonaId == p.id, onClick = { vm.activatePersona(p.id) }); Avatar(p, 40); Spacer(Modifier.width(8.dp)); Text(if (data.activePersonaId == p.id) "已激活 · ${p.name}" else p.name) }; MenuRow("people", "编辑 ${p.name}", p.description.ifBlank { "添加你的故事身份" }) { persona = p } }
                    }
                    item { Note("激活身份用于新故事。已有故事可在房间设置中单独切换。") }
                }
                route == "story" && story != null -> StorySettings(story, data, vm, onBack = { route = "" }, onDelete = { vm.deleteStory(story.id); storyId = null; route = "" })
                story != null -> key(story.id) { ChatScreen(story, data, settings, vm, onBack = { storyId = null }, onSettings = { route = "story" }, onOpenStory = { id -> vm.openStory(id) { storyId = it } }) }
                tab == 0 -> HomeScreen(data, settings.homeHero, vm::saveHomeHero, onOpen = { id -> vm.openStory(id) { storyId = it } }, onNew = { tab = 1 }, onStartChat = { c -> vm.newStory(c, mode = "chat", open = { storyId = it }) })
                tab == 1 && avatarLibrary -> AvatarLibraryScreen(data, bundledCovers, onBack = { avatarLibrary = false }, onImport = { coverImport.launch(arrayOf("image/*")) }, onChoose = { image -> coverTarget?.let { target -> vm.saveCharacter(target.copy(avatarPng = image)) }; coverTarget = null; avatarLibrary = false }, onDelete = { image -> vm.updateData { it.copy(avatarLibrary = it.avatarLibrary - image, characters = it.characters.map { c -> if (c.avatarPng == image) c.copy(avatarPng = "") else c }) } })
                tab == 1 -> ContactsScreen(data, bundledCovers, onImport = { cardImport.launch(arrayOf("application/json", "image/png", "application/octet-stream")) }, onEdit = { character = it }, onChat = { c -> val existing = data.latestStory(c.id); if (existing != null) vm.openStory(existing.id) { storyId = it } else vm.newStory(c) { id -> storyId = id } }, onOpenChat = { c -> val existing = latestSession(data.stories, c.id, chat = true); if (existing != null) vm.openStory(existing.id) { storyId = it } else vm.newStory(c, mode = "chat") { id -> storyId = id } }, onAvatarLibrary = { coverTarget = null; avatarLibrary = true }, onChooseCover = { c -> coverTarget = c; avatarLibrary = true }, onReorder = { order -> vm.updateData { it.copy(characterOrder = order) } }, onUpdate = { change -> vm.updateData(change) }, onStartChat = { c -> vm.newStory(c, mode = "chat", open = { storyId = it }) })
                else -> SettingsHome(onOpen = { route = it }, onExport = { export.launch("mios-room-backup.zip") }, onImport = { import.launch(arrayOf("application/json", "application/zip", "application/octet-stream")) })
            }
        }
    }
    }
    character?.let { c -> CharacterEditor(c, onClose = { character = null }, onSave = { vm.saveCharacter(it); character = null }) }
    persona?.let { p -> PersonaEditor(p, onClose = { persona = null }, onSave = { vm.savePersona(it); persona = null }) }
    preset?.let { p -> PresetEditor(p, onClose = { preset = null }, onSave = { vm.savePreset(it); preset = null }) }
    if (confirmRestore != null) AlertDialog(onDismissRequest = { confirmRestore?.delete(); confirmRestore = null }, title = { Text("恢复本地备份？") }, text = { Text("这会替换角色、图片、用户身份、聊天、草稿、预设与记忆。新版备份同时恢复外观、字体和渠道设置；旧版备份保留本机设置。请先导出现有数据。API 密钥不会导入或导出。") }, confirmButton = { TextButton(enabled = running == null, onClick = { vm.restore(confirmRestore!!); confirmRestore = null }) { Text("替换并恢复") } }, dismissButton = { TextButton(onClick = { confirmRestore?.delete(); confirmRestore = null }) { Text("取消") } })
}

@Composable private fun RoomLogo(modifier: Modifier = Modifier) {
    androidx.compose.foundation.Image(
        androidx.compose.ui.res.painterResource(R.drawable.room_logo), "Mio’s room",
        modifier.width(112.dp).height(38.dp), contentScale = ContentScale.Fit
    )
}

@Composable internal fun RoomLoadingScreen() {
    androidx.compose.foundation.Image(
        androidx.compose.ui.res.painterResource(R.drawable.loading_background),
        "正在打开你的小房间",
        Modifier.fillMaxSize(), contentScale = ContentScale.Crop
    )
}

@Composable fun Page(title: String, subtitle: String = "", onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}, branded: Boolean = false, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        if (branded && title != "Mio’s room") RoomLogo(Modifier.padding(start = 24.dp, top = 12.dp, bottom = 8.dp))
        Row(Modifier.fillMaxWidth().padding(start = if (onBack == null) 24.dp else 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onClick = onBack) { Glyph("back", "返回") }
            Column(Modifier.weight(1f)) { if (branded && title == "Mio’s room") RoomLogo(Modifier.padding(bottom = 8.dp)) else Text(title, style = MaterialTheme.typography.headlineMedium, color = Ink, fontWeight = if (title == "设置") androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.Normal); if (subtitle.isNotBlank()) Text(subtitle, color = Muted, style = MaterialTheme.typography.bodyMedium) }
            actions()
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(24.dp, 16.dp, 24.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
    }
}
@Composable fun Note(text: String) { Text(text, style = MaterialTheme.typography.bodyMedium, color = Muted, modifier = Modifier.padding(vertical = 8.dp)) }
@Composable fun MenuRow(icon: String, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = Color(0x99FFFAFF), contentColor = Ink, border = BorderStroke(.7.dp, Color.White.copy(alpha = .8f))) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(48.dp).background(Lilac.copy(alpha = .6f), RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) { Glyph(icon, tint = Ink) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) { Text(title, fontSize = 16.sp, color = Ink); Text(subtitle, fontSize = 13.sp, lineHeight = 20.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            Glyph("next", tint = Ink.copy(alpha = .65f), modifier = Modifier.size(18.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun HomeScreen(data: AppData, hero: HomeHeroPreferences, onHeroSave: (HomeHeroPreferences) -> Unit, onOpen: (String) -> Unit, onNew: () -> Unit, onStartChat: (Character) -> Unit = {}) {
    var chatPicker by remember { mutableStateOf(false) }
    androidx.compose.runtime.CompositionLocalProvider(LocalContentColor provides Color(0xFF50335F)) {
    val chats = remember(data.characters, data.stories) { data.stories.filter { it.mode == "chat" && data.characters.any { c -> c.id == it.characterId } }.sortedByDescending { maxOf(it.updated, it.lastOpened) } }
    Page("Mio’s room", "一个只属于你的角落", branded = true, actions = { IconButton(onClick = onNew) { Glyph("plus", "选择角色") } }) {
        item { HomeHeroCard(hero, onHeroSave) }

        item { Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Image(androidx.compose.ui.res.painterResource(R.drawable.recent_stories_title), "最近的故事", Modifier.width(104.dp).height(32.dp), contentScale = ContentScale.Fit); Text("${data.stories.count { it.mode != "chat" }} 段相遇", fontSize = 12.sp, color = Muted) } }
        if (data.stories.isEmpty()) item { Note("这里还很安静。到联系人中创建一位角色，开始你的第一段故事。") }
        if (data.stories.isNotEmpty()) item {
            val recent = data.stories.filter { it.mode != "chat" }.sortedWith(compareByDescending<Story> { it.pinned }.thenByDescending { maxOf(it.updated, it.lastOpened) }).filter { s -> data.characters.any { it.id == s.characterId } }
            val pager = rememberPagerState { recent.size }
            Column {
            HorizontalPager(state = pager, modifier = Modifier.testTag("recent-stories"), pageSpacing = 12.dp, verticalAlignment = Alignment.Top, key = { recent[it].id }) { page ->
            val story = recent[page]
            val character = data.characters.first { it.id == story.characterId }
            val portrait = character
            val coverBitmap = remember(portrait.avatarPng) { runCatching { val bytes = java.util.Base64.getDecoder().decode(portrait.avatarPng); android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull() }
            Surface(shape = RoundedCornerShape(22.dp), color = Color(0x70F8F5FF), border = BorderStroke(.6.dp, Color.White.copy(alpha = .65f))) {
                Column(Modifier.fillMaxWidth().padding(7.dp)) {
                    Box(Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(topStart = 17.dp, topEnd = 17.dp))) {
                        coverBitmap?.let { androidx.compose.foundation.Image(it, character.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x36503A64)))))
                    }
                    Row(Modifier.padding(start = 8.dp, end = 8.dp).offset(y = (-13).dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.border(3.dp, Color(0xCCF9F5FF), CircleShape).padding(3.dp)) { Avatar(portrait, 58) }
                        Column(Modifier.weight(1f).padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) { Text(character.name, fontSize = 16.sp, fontFamily = RoomSerif, color = Color(0xFF50335F)); if (story.pinned) Text("置顶", fontSize = 9.sp, color = Mauve) }
                            Text(story.title, fontSize = 13.sp, color = Color(0xFF654573), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(story.messages.lastOrNull()?.text?.replace('\n', ' ')?.ifBlank { "等待回复" } ?: "新的故事", color = Color(0xFF756780), fontSize = 11.sp, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                            .background(
                                Brush.horizontalGradient(listOf(Color(0xFFE4CDEB).copy(alpha = 0f), Color(0xFFE4CDEB).copy(alpha = .6f))),
                                RoundedCornerShape(24.dp)
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = { onOpen(story.id) },
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = CircleShape,
                            colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFF765784)),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Text("继续故事", fontSize = 14.sp, letterSpacing = 1.sp)
                            Spacer(Modifier.width(8.dp))
                            Glyph("next", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

            if (recent.size > 1) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.Center) { Text("${pager.currentPage + 1} / ${recent.size}", color = Muted, fontSize = 11.sp) }
            }
        }

        item {
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("最近聊天", fontFamily = RoomSerif, fontSize = 22.sp, color = Ink)
                    Surface(shape = CircleShape, color = Color(0x66E6D6F2)) { Text("${chats.size} 段对话", modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), fontSize = 11.sp, color = Mauve) }
                }
                IconButton(onClick = { chatPicker = true }) { Glyph("plus", "开始聊天") }
            }
        }
        if (chats.isEmpty()) item { Note("还没有聊天记录。点上面的 ＋ 选一位角色，用聊天的节奏说话。") } else item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                chats.take(12).forEach { s ->
                    val c = data.characters.first { it.id == s.characterId }
                    val preview = s.messages.lastOrNull()?.let { ChatBubbles.preview(it.text) }?.ifBlank { null } ?: "还没有消息"
                    Surface(onClick = { onOpen(s.id) }, shape = RoundedCornerShape(20.dp), color = Color(0xB3FFFFFF), border = BorderStroke(.6.dp, Color.White.copy(alpha = .9f)), modifier = Modifier.width(236.dp)) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Avatar(c, 40)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(c.name, fontFamily = RoomSerif, fontSize = 15.sp, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(preview, fontSize = 11.sp, lineHeight = 16.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        item { Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) { Glyph("moon", modifier = Modifier.size(14.dp), tint = Muted); Spacer(Modifier.width(8.dp)); Text("故事与记忆，安放在此刻。", fontSize = 12.sp, color = Muted) } }
    }
    }
    if (chatPicker) ModalBottomSheet(onDismissRequest = { chatPicker = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().heightIn(max = 520.dp).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text("和谁聊天", fontFamily = RoomSerif, fontSize = 20.sp, color = Ink, modifier = Modifier.padding(bottom = 4.dp))
            Note("「聊天角色」是专门为聊天模式准备的角色。聊天会话会自动使用 Meowssiah 预设并开启聊天格式。")
            val chatCards = data.characters.filter { it.chatCharacter }
            val otherCards = data.characters.filterNot { it.chatCharacter }
            if (chatCards.isNotEmpty()) {
                Text("聊天角色", color = Mauve, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                chatCards.forEach { c -> MenuRow("chat", c.name, c.personality.ifBlank { "开始一段聊天" }) { chatPicker = false; onStartChat(c) } }
            }
            if (otherCards.isNotEmpty()) {
                if (chatCards.isNotEmpty()) Text("其他角色", color = Mauve, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                otherCards.forEach { c -> MenuRow("chat", c.name, c.personality.ifBlank { "开始一段聊天" }) { chatPicker = false; onStartChat(c) } }
            }
        }
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ContactsScreen(data: AppData, bundledCovers: List<String>, onImport: () -> Unit, onEdit: (Character) -> Unit, onChat: (Character) -> Unit, onOpenChat: (Character) -> Unit, onAvatarLibrary: () -> Unit, onChooseCover: (Character) -> Unit, onReorder: (List<String>) -> Unit, onUpdate: ((AppData) -> AppData) -> Unit, onStartChat: (Character) -> Unit = {}) {
    var filter by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var roster by rememberSaveable { mutableStateOf("all") }
    var toolsMenu by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var menuFor by remember { mutableStateOf<Character?>(null) }; var touch by remember { mutableStateOf(Offset.Zero) }; val density = androidx.compose.ui.platform.LocalDensity.current
    var manageTags by remember { mutableStateOf(false) }
    var addTagDialog by remember { mutableStateOf(false) }
    var newTag by remember { mutableStateOf("") }
    var batchMenu by remember { mutableStateOf(false) }
    var sortMode by remember(data.characterSort) { mutableStateOf(data.characterSort) }
    val haptics = LocalHapticFeedback.current
    val chatCharacters = data.characters.filter { it.chatCharacter }
    val rosterCharacters = if (roster == "chat") chatCharacters else data.characters
    val allTags = (data.characterTags + rosterCharacters.flatMap { it.tags }).distinct().sorted()
    val ordered = when (sortMode) {
        "name" -> rosterCharacters.sortedBy { it.name.lowercase() }
        "manual" -> rosterCharacters.sortedBy { data.characterOrder.indexOf(it.id).let { i -> if (i < 0) Int.MAX_VALUE else i } }
        else -> rosterCharacters.reversed()
    }.filter { (filter.isBlank() || filter in it.tags) && (query.isBlank() || listOf(it.name, it.description, it.personality, it.tags.joinToString(" ")).any { value -> value.contains(query.trim(), ignoreCase = true) }) }
    Column(Modifier.fillMaxSize()) {
        RoomLogo(Modifier.padding(start = 24.dp, top = 12.dp, bottom = 12.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (roster == "chat") "聊天角色" else "角色", fontFamily = RoomSerif, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 34.sp, color = Ink)
                Text(
                    if (roster == "chat") "${chatCharacters.size} 位聊天角色 · ${data.stories.count { it.mode == "chat" }} 段聊天"
                    else "${data.characters.size} 位伙伴，${data.stories.count { it.mode != "chat" }} 段故事 · ${data.stories.count { it.mode == "chat" }} 段聊天",
                    color = Muted, fontSize = 13.sp
                )
            }
            OutlinedButton(onClick = { onEdit(Character(chatCharacter = roster == "chat")) }, shape = CircleShape, border = BorderStroke(1.dp, Color.White.copy(alpha = .9f)), colors = ButtonDefaults.outlinedButtonColors(containerColor = Color(0x70E6C9F3), contentColor = Ink), modifier = Modifier.heightIn(min = 48.dp)) {
                Glyph("plus"); Spacer(Modifier.width(8.dp)); Text("新建", fontSize = 16.sp)
            }
        }
        Surface(shape = RoundedCornerShape(18.dp), color = Color(0x66FFFFFF), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("all" to "角色 ${data.characters.size}", "chat" to "聊天角色 ${chatCharacters.size}").forEach { (key, label) ->
                    Surface(shape = RoundedCornerShape(14.dp), color = if (roster == key) Color(0xFFEADCF3) else Color.Transparent, modifier = Modifier.weight(1f).clickable { if (roster != key) { roster = key; filter = ""; selected = emptySet() } }) {
                        Text(label, color = if (roster == key) Color(0xFF5C4670) else Muted, fontSize = 14.sp, modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    }
                }
            }
        }
        OutlinedTextField(value = query, onValueChange = { query = it }, singleLine = true,
            placeholder = { Text("寻找房间里的伙伴", fontSize = 14.sp) },
            leadingIcon = { Glyph("search", "搜索角色", tint = Mauve.copy(alpha = .65f)) },
            trailingIcon = { IconButton(onClick = { manageTags = true }) { Glyph("sliders", "管理标签") } },
            shape = RoundedCornerShape(24.dp), colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Color(0x65FFFAFF), focusedContainerColor = Color(0x99FFFAFF), unfocusedBorderColor = Color.White.copy(alpha = .9f), focusedBorderColor = Mauve.copy(alpha = .4f), focusedTextColor = Ink, unfocusedTextColor = Ink),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                (listOf("" to "全部 ${rosterCharacters.size}", "收藏" to "收藏") + allTags.filterNot { it == "收藏" }.map { it to it }).forEach { (tag, label) ->
                    FilterChip(selected = filter == tag, onClick = { filter = tag }, label = { Text(label, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 8.dp)) }, shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(containerColor = Color.Transparent, labelColor = Ink, selectedContainerColor = Color(0x85E3C7F1), selectedLabelColor = Ink),
                        border = FilterChipDefaults.filterChipBorder(enabled = true, selected = filter == tag, borderColor = Color.Transparent, selectedBorderColor = Color.White.copy(alpha = .9f)), modifier = Modifier.heightIn(min = 48.dp))
                }
            }
            Box {
                IconButton(onClick = { toolsMenu = true }) { Glyph("more", "角色管理") }
                DropdownMenu(expanded = toolsMenu, onDismissRequest = { toolsMenu = false }) {
                    DropdownMenuItem(text = { Text("管理标签") }, onClick = { toolsMenu = false; manageTags = true })
                    DropdownMenuItem(text = { Text("导入角色卡") }, onClick = { toolsMenu = false; onImport() })
                    DropdownMenuItem(text = { Text("图片库") }, onClick = { toolsMenu = false; onAvatarLibrary() })
                    listOf("recent" to "最近添加", "name" to "按名称", "manual" to "手动排序").forEach { (key, label) -> DropdownMenuItem(text = { Text(if (sortMode == key) "✓ $label" else label) }, onClick = { sortMode = key; onUpdate { it.copy(characterSort = key) }; toolsMenu = false }) }
                    DropdownMenuItem(text = { Text(if (selected.isEmpty()) "选择角色" else "取消选择") }, onClick = { selected = if (selected.isEmpty()) ordered.map { it.id }.toSet() else emptySet(); toolsMenu = false })
                }
            }
        }
        if (selected.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("已选 ${selected.size} 位", color = Mauve, modifier = Modifier.weight(1f))
            Box {
                TextButton(onClick = { batchMenu = true }) { Text("批量标签"); Glyph("sliders") }
                DropdownMenu(expanded = batchMenu, onDismissRequest = { batchMenu = false }) {
                    allTags.forEach { tag ->
                        DropdownMenuItem(text = { Text("添加标签：$tag") }, onClick = { onUpdate { d -> d.copy(characters = d.characters.map { if (it.id in selected) it.copy(tags = (it.tags + tag).distinct()) else it }) }; batchMenu = false })
                        DropdownMenuItem(text = { Text("移除标签：$tag") }, onClick = { onUpdate { d -> d.copy(characters = d.characters.map { if (it.id in selected) it.copy(tags = it.tags - tag) else it }) }; batchMenu = false })
                    }
                    DropdownMenuItem(text = { Text("新建标签") }, onClick = { batchMenu = false; addTagDialog = true })
                }
            }
            TextButton(onClick = { selected = emptySet() }) { Text("取消") }
        }
        LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            gridItems(ordered, key = { it.id }) { c ->
                val image = c.avatarPng
                val books = data.stories.count { it.characterId == c.id && it.mode != "chat" }
                val chats = data.stories.count { it.characterId == c.id && it.mode == "chat" }
                val interaction = remember(c.id) { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val scale by androidx.compose.animation.core.animateFloatAsState(if (pressed) .975f else 1f, label = "card-scale")

                Box {
                Surface(onClick = { if (selected.isNotEmpty()) selected = if (c.id in selected) selected - c.id else selected + c.id else if (c.chatCharacter) onOpenChat(c) else onChat(c) },  interactionSource = interaction, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.shadow(if (pressed) 2.dp else 6.dp, RoundedCornerShape(20.dp), ambientColor = Color(0xFFD5B4D8), spotColor = Color(0xFFCFA5D2)).fillMaxWidth().aspectRatio(.55f).graphicsLayer { scaleX = scale; scaleY = scale }) {
                    Box(Modifier.fillMaxSize().pointerInput(c.id) { awaitPointerEventScope { while (true) { val event = awaitPointerEvent(); event.changes.firstOrNull()?.let { if (it.pressed) touch = it.position } } } }.combinedClickable(interactionSource = interaction, indication = null, onClick = { if (selected.isNotEmpty()) selected = if (c.id in selected) selected - c.id else selected + c.id else if (c.chatCharacter) onOpenChat(c) else onChat(c) }, onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menuFor = c })) {
                        if (image.isNotBlank()) {
                            val bmp = remember(image) { runCatching { val bytes = java.util.Base64.getDecoder().decode(image); android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull() }
                            bmp?.let { androidx.compose.foundation.Image(it, c.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        } else Box(Modifier.fillMaxSize().background(listOf(Lilac, Sage, Blush)[c.tint.mod(3)]), contentAlignment = Alignment.Center) { Text(c.initials.ifBlank { c.name.take(1) }, fontFamily = RoomSerif, fontSize = 52.sp, color = Mauve) }
                        IconButton(onClick = { onUpdate { d -> d.copy(characters = d.characters.map { if (it.id == c.id) it.copy(tags = if ("收藏" in it.tags) it.tags - "收藏" else it.tags + "收藏") else it }) } }, modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).background(Color(0x70FFF9FF), CircleShape)) { Glyph(if ("收藏" in c.tags) "bookmarkFilled" else "bookmark", if ("收藏" in c.tags) "取消收藏 ${c.name}" else "收藏 ${c.name}") }
                        if (c.chatCharacter) Surface(shape = CircleShape, color = Color(0xE8EADCF3), modifier = Modifier.align(Alignment.TopStart).padding(10.dp)) { Text("聊天角色", color = Color(0xFF5C4670), fontSize = 10.sp, modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)) }
                        Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), color = Color(0xDEFFF9FF), shape = RoundedCornerShape(18.dp), border = BorderStroke(.7.dp, Color.White.copy(alpha = .85f))) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(c.name, color = Ink, fontFamily = RoomSerif, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 23.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(c.description.ifBlank { c.personality.ifBlank { "留一段介绍给初次相遇" } }, color = Ink, fontSize = 12.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                HorizontalDivider(color = Mauve.copy(alpha = .12f), modifier = Modifier.padding(vertical = 2.dp))
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { Glyph("book", modifier = Modifier.size(14.dp), tint = Mauve.copy(alpha = .7f)); Text("$books 故事 · $chats 聊天", fontSize = 11.sp, color = Mauve) }
                            }
                        }
                    }
                }
                if (menuFor?.id == c.id) androidx.compose.ui.window.Popup(
                    popupPositionProvider = object : androidx.compose.ui.window.PopupPositionProvider {
                        override fun calculatePosition(anchorBounds: androidx.compose.ui.unit.IntRect, windowSize: androidx.compose.ui.unit.IntSize, layoutDirection: androidx.compose.ui.unit.LayoutDirection, popupContentSize: androidx.compose.ui.unit.IntSize): androidx.compose.ui.unit.IntOffset {
                            val margin = with(density) { 12.dp.roundToPx() }; val gap = with(density) { 20.dp.roundToPx() }
                            val x = (anchorBounds.left + touch.x.toInt() - popupContentSize.width / 2).coerceIn(margin, (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin))
                            val fingerY = anchorBounds.top + touch.y.toInt()
                            val y = (if (fingerY - popupContentSize.height - gap > margin) fingerY - popupContentSize.height - gap else fingerY + gap).coerceIn(margin, (windowSize.height - popupContentSize.height - margin).coerceAtLeast(margin))
                            return androidx.compose.ui.unit.IntOffset(x, y)
                        }
                    }, onDismissRequest = { menuFor = null }, properties = androidx.compose.ui.window.PopupProperties(focusable = true)
                ) {
                    Surface(shape = RoundedCornerShape(26.dp), color = Color(0xE8F3EDF4), border = BorderStroke(1.dp, Color.White.copy(alpha = .85f)), shadowElevation = 12.dp) {
                        Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            IconButton(onClick = { menuFor = null; onStartChat(c) }) { Glyph("chat", "开始聊天") }
                            IconButton(onClick = { menuFor = null; onEdit(c) }) { Glyph("edit", "编辑角色") }
                            IconButton(onClick = { menuFor = null; onChooseCover(c) }) { Glyph("image", "更换封面") }
                            IconButton(onClick = { sortMode = "manual"; val allIds = data.characters.map { it.id }; onUpdate { it.copy(characterSort = "manual", characterOrder = listOf(c.id) + allIds.filterNot { id -> id == c.id }) }; menuFor = null }) { Glyph("up", "移到最前") }
                            IconButton(onClick = { selected = setOf(c.id); manageTags = true; menuFor = null }) { Glyph("sliders", "管理标签") }
                        }
                    }
                }
                if (c.id in selected) Box(Modifier.align(Alignment.TopEnd).padding(7.dp).size(24.dp).background(Mauve, CircleShape), contentAlignment = Alignment.Center) { Glyph("check", tint = Color.White, modifier = Modifier.size(16.dp)) }
                }
            }
            item(key = "new-character") {
                Surface(onClick = { onEdit(Character(chatCharacter = roster == "chat")) }, modifier = Modifier.fillMaxWidth().aspectRatio(.55f).then(Modifier.drawBehind { drawRoundRect(color = Color(0x99B293CA), cornerRadius = androidx.compose.ui.geometry.CornerRadius(20.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 3.dp.toPx())))) }), color = Color(0x30FFFAFF), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        Glyph("plus", modifier = Modifier.size(40.dp), tint = Color(0xFFB293CA))
                        Spacer(Modifier.height(20.dp))
                        Text(if (roster == "chat") "新的聊天角色" else "新的伙伴", color = Ink, fontFamily = RoomSerif, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 20.sp)
                        Text(if (roster == "chat") "专门用来发消息" else "为房间添一段相遇", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
            item(key = "footer", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                Text(
                    when {
                        ordered.isNotEmpty() -> "每一张角色卡，都是一个故事的入口。"
                        roster == "chat" -> "还没有聊天角色。新建时打开「聊天专用角色」，或在角色档案里勾选。"
                        data.characters.isNotEmpty() -> "没有找到符合条件的伙伴"
                        else -> "每一张角色卡，都是一个故事的入口。"
                    },
                    color = Muted, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }
    if (manageTags) AlertDialog(onDismissRequest = { manageTags = false }, title = { Text("标签管理") }, text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${allTags.size} 个标签 · ${selected.size} 位已选角色", color = Muted, fontSize = 13.sp)
        allTags.forEach { tag -> Surface(color = Color(0x70EDE7F1), shape = RoundedCornerShape(16.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                if (selected.isNotEmpty()) Checkbox(checked = data.characters.filter { it.id in selected }.all { tag in it.tags }, onCheckedChange = { checked -> onUpdate { d -> d.copy(characters = d.characters.map { if (it.id in selected) it.copy(tags = if (checked) (it.tags + tag).distinct() else it.tags - tag) else it }) } })
                Column(Modifier.weight(1f).padding(8.dp)) { Text(tag, color = Ink); Text("${data.characters.count { tag in it.tags }} 位伙伴", fontSize = 11.sp, color = Muted) }
                IconButton(onClick = { onUpdate { d -> d.copy(characterTags = d.characterTags - tag, characters = d.characters.map { it.copy(tags = it.tags - tag) }) }; if (filter == tag) filter = "" }) { Glyph("delete", "删除标签 $tag", tint = Muted, modifier = Modifier.size(18.dp)) }
            }
        } }
        OutlinedButton(onClick = { addTagDialog = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("新建标签") }
    } }, confirmButton = { TextButton(onClick = { manageTags = false }) { Text("完成") } })
    if (addTagDialog) AlertDialog(onDismissRequest = { addTagDialog = false }, title = { Text(if (selected.isNotEmpty()) "新建并应用标签" else "新建标签") }, text = { OutlinedTextField(value = newTag, onValueChange = { newTag = it.take(24) }, singleLine = true, label = { Text("标签名称") }) }, confirmButton = { TextButton(enabled = newTag.isNotBlank(), onClick = { val tag = newTag.trim(); val targets = selected; onUpdate { d -> d.copy(characterTags = (d.characterTags + tag).distinct(), characters = d.characters.map { if (it.id in selected) it.copy(tags = (it.tags + tag).distinct()) else it }) }; newTag = ""; addTagDialog = false }) { Text("保存") } }, dismissButton = { TextButton(onClick = { addTagDialog = false }) { Text("取消") } })
}
@Composable private fun AvatarLibraryScreen(data: AppData, bundledCovers: List<String>, onBack: () -> Unit, onImport: () -> Unit, onChoose: (String) -> Unit, onDelete: (String) -> Unit) {
    var deleting by remember { mutableStateOf<String?>(null) }
    val images = (bundledCovers + data.avatarLibrary).distinct()
    Page("图片库", "本机封面 · ${images.size} 张", onBack, actions = { IconButton(onClick = onImport) { Glyph("upload", "导入图片") } }) {
        if (images.isEmpty()) item { Note("图片库为空。导入图片后，可在联系人卡片中使用。") }
        items(images, key = { it.hashCode() }) { image ->
            val bmp = remember(image) { runCatching { val bytes = java.util.Base64.getDecoder().decode(image); android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull() }
            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface) {
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    bmp?.let { androidx.compose.foundation.Image(it, "封面预览", Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop) }
                    Column(Modifier.weight(1f).clickable { onChoose(image) }) { Text(if (image in bundledCovers) "预设封面" else "导入封面", fontSize = 15.sp); Text("点击应用 · ${data.characters.count { it.avatarPng == image }} 位使用", fontSize = 12.sp, color = Muted) }
                    IconButton(onClick = { onChoose(image) }) { Glyph("check", "应用这张封面") }
                    if (image !in bundledCovers) IconButton(onClick = { deleting = image }) { Glyph("delete", "删除图片") }
                }
            }
        }
    }
    deleting?.let { image -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除这张图片？") }, text = { Text("使用中的角色封面会恢复为默认图片。") }, confirmButton = { TextButton(onClick = { onDelete(image); deleting = null }) { Text("删除") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } }) }
}
@Composable fun SettingsHome(onOpen: (String) -> Unit, onExport: () -> Unit, onImport: () -> Unit) {
    val context = LocalContext.current
    val version = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    Page("设置", "让这里，成为你喜欢的样子。", branded = true) {
        item { Text("AI 与故事", color = Muted, fontSize = 13.sp) }
        item { MenuRow("sparkles", "AI 连接", "DeepSeek / 自定义兼容接口") { onOpen("ai") } }
        item { MenuRow("sliders", "生成参数", "温度、回复长度与上下文预算") { onOpen("parameters") } }
        item { MenuRow("memory", "记忆模型", "分段整理 · 证据校验 · 混合召回") { onOpen("memory") } }
        item { MenuRow("book", "提示词预设", "条目编排与会话选项") { onOpen("presets") } }
        item { MenuRow("people", "用户角色", "在故事中使用的身份") { onOpen("personas") } }
        item { Text("我的房间", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
        item { MenuRow("sliders", "插件管理", "卡片脚本、变量与远程素材") { onOpen("plugins") } }
        item { MenuRow("moon", "阅读外观", "字号与行距") { onOpen("reading") } }
        item { MenuRow("chat", "聊天外观", "背景、气泡与聊天预设") { onOpen("chatAppearance") } }
        item { MenuRow("download", "导出本地备份", "角色、预设、聊天与记忆；不含密钥", onExport) }
        item { MenuRow("upload", "恢复备份", "从本机 JSON 文件恢复", onImport) }
        item { Text(version, color = Mauve.copy(alpha = .7f), fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Light, letterSpacing = 1.sp, modifier = Modifier.padding(vertical = 16.dp)) }
    }
}







