package room.mios

import androidx.compose.ui.input.nestedscroll.*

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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.withStyle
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
    var exportChoice by rememberSaveable { mutableStateOf<String?>(null) }
    var exportPending by rememberSaveable { mutableStateOf<String?>(null) }
    val exportContext = LocalContext.current
    fun saveCard(uri: android.net.Uri?, png: Boolean) {
        val id = exportPending
        exportPending = null
        if (uri != null && id != null) vm.action {
            val card = vm.fullCharacter(data.characters.first { it.id == id })
            withContext(Dispatchers.IO) { exportContext.writeCharacterCard(uri, card, png) }
            vm.notice.value = "角色卡已导出"
        }
    }
    val jsonCardWriter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { saveCard(it, false) }
    val pngCardWriter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { saveCard(it, true) }
    data.characters.firstOrNull { it.id == exportChoice }?.let { card ->
        AlertDialog(onDismissRequest = { exportChoice = null }, title = { Text("导出角色卡") },
            text = { Column {
                Text("包含角色设定、开场白、角色世界书和正则。聊天记录不会导出。")
                TextButton({ exportPending = card.id; exportChoice = null; jsonCardWriter.launch(card.name + ".json") }) { Text("导出 JSON") }
                TextButton({ exportPending = card.id; exportChoice = null; pngCardWriter.launch(card.name + ".png") }) { Text("导出 Character Card V3 PNG") }
            } }, confirmButton = { TextButton({ exportChoice = null }) { Text("取消") } })
    }
    var cardsExpanded by rememberSaveable { mutableStateOf(false) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var route by rememberSaveable { mutableStateOf("") }
    var storyId by rememberSaveable { mutableStateOf<String?>(null) }
    var character by remember { mutableStateOf<Character?>(null) }
    var coverTarget by remember { mutableStateOf<Character?>(null) }
    var avatarLibrary by rememberSaveable { mutableStateOf(false) }
    var removingPersona by remember { mutableStateOf<Persona?>(null) }
    var persona by remember { mutableStateOf<Persona?>(null) }
    var preset by remember { mutableStateOf<Preset?>(null) }
    var confirmRestore by remember { mutableStateOf<java.io.File?>(null) }
    var restoring by remember { mutableStateOf(false) }
    var restoreError by remember { mutableStateOf<String?>(null) }
    var backupPassword by remember { mutableStateOf("") }
    var baiduExport by rememberSaveable { mutableStateOf(false) }
    var savedBackup by remember { mutableStateOf<android.net.Uri?>(null) }
    var exportPrompt by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val bundledCovers = remember { context.assets.list("avatar-presets").orEmpty().sorted().mapNotNull { name -> runCatching { context.assets.open("avatar-presets/$name").use { android.util.Base64.encodeToString(it.readBytes(), android.util.Base64.NO_WRAP) } }.getOrNull() } }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val password = backupPassword
        backupPassword = ""
        if (uri != null) vm.action { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.use { vm.exportData(it, password) } ?: error("无法写入文件") }; if (baiduExport) {
            try { context.startActivity(backupShareIntent(uri).setPackage("com.baidu.netdisk")); vm.notice.value = "本地备份已保存，上传结果请在百度网盘确认" }
            catch (_: android.content.ActivityNotFoundException) { savedBackup = uri }
            catch (_: SecurityException) { savedBackup = uri }
        } else savedBackup = uri }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.action { confirmRestore = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.use { stream -> java.io.File(context.cacheDir, "pending-backup-${newId()}").apply { try { outputStream().use { out -> stream.copyTo(out) } } catch (e: Exception) { delete(); throw e } } } ?: error("无法读取文件") } }
    }
    val presetImport = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.action { val raw = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)?.readLimitedText(TavernPresets.MAX_CHARS) ?: error("无法读取文件") }; vm.importPreset(raw) }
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
    val candidate by vm.candidate.collectAsStateWithLifecycle()
    val story = data.stories.find { it.id == storyId }?.let { current ->
        candidate?.takeIf { it.first == current.id }?.let { current.previewReply(it.second) } ?: current
    }
    val rosterState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    fun closeGallery() { avatarLibrary = false; coverTarget = null }
    BackHandler(tab == 1 && avatarLibrary) { closeGallery() }
    BackHandler(storyId != null || route.isNotBlank()) { if (route in listOf("reading", "chatAppearance", "homeAppearance")) route = "appearance" else if (route.isNotBlank()) route = "" else storyId = null }
    if (!ready) { RoomLoadingScreen(); return }
    Box(Modifier.fillMaxSize()) {
    val background = if (storyId == null && route.isBlank()) when (tab) {
        0 -> R.drawable.home_background
        1 -> if (!avatarLibrary) R.drawable.contacts_background else R.drawable.chat_background
        2 -> R.drawable.settings_background
        else -> R.drawable.chat_background
    } else R.drawable.chat_background
    if (storyId == null && route.isBlank() && tab == 0) HomeBackground(settings.homeAppearance, Modifier.fillMaxSize())
    else if (storyId != null && route.isBlank()) ReadingBackgroundLayer(settings.activeReadingProfile(), settings.readingBackgrounds, Modifier.fillMaxSize()) else background.let { androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(it), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    Scaffold(containerColor = Color.Transparent, snackbarHost = { SnackbarHost(snackbar) }, bottomBar = {
        if (storyId == null && route.isBlank()) RosterChrome(tab != 1 || !cardsExpanded, Alignment.Top) {
            Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxWidth().aspectRatio(3f), contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxWidth(.9f).fillMaxHeight(.56f).background(Color(0x65F4EEFF), CircleShape))
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(R.drawable.navigation_frame), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                Row(Modifier.fillMaxWidth().padding(horizontal = 36.dp).offset(y = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                    listOf("最近聊天" to "chat", "联系人" to "people", "设置" to "settings").forEachIndexed { index, (label, icon) ->
                        val active = tab == index
                        val color by androidx.compose.animation.animateColorAsState(if (active) Color(0x75BBA2CD) else Color.Transparent, label = "navigation")
                        Column(Modifier.weight(1f).heightIn(min = 48.dp).clickable { tab = index; closeGallery() }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(32.dp).background(color, CircleShape), contentAlignment = Alignment.Center) { Glyph(icon, label, modifier = Modifier.size(21.dp), tint = Ink) }
                            Text(if (index == 0) "最近" else if (index == 1) "角色" else "设置", fontSize = 12.sp, color = if (active) Ink else Muted, maxLines = 1)
                        }
                    }
                }
            }
            }
        }
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                route == "appearance" -> Page("外观设置", "选择要调整的模式", { route = "" }) {
                    item { MenuRow("settings", "首页外观", "配色与背景") { route = "homeAppearance" } }
                    item { MenuRow("moon", "阅读外观", settings.activeReadingProfile().name) { route = "reading" } }
                    item { MenuRow("chat", "聊天外观", settings.activeChatProfile().name) { route = "chatAppearance" } }
                }
                route == "homeAppearance" -> HomeAppearanceScreen(settings.homeAppearance, vm::saveHomeAppearance) { route = "appearance" }
                route == "reading" -> ReadingAppearanceScreen(settings, vm, { route = "appearance" })
                route == "chatAppearance" -> ChatAppearanceScreen(settings, vm) { route = "appearance" }
                route == "worldBooks" -> GlobalBooksScreen(data.globalWorldBooks, vm) { route = "" }
                route == "plugins" -> PluginManagerScreen(settings, vm) { route = "" }
                route == "ai" -> ChannelSettings(settings, vm) { route = "" }
                route == "parameters" -> SettingsEditor(route, settings, vm) { route = "" }
                route == "presets" -> Page("预设", "选择或管理提示词预设", { route = "" }, actions = { IconButton(onClick = { presetImport.launch(arrayOf("application/json", "text/*")) }) { Glyph("upload", "导入预设") }; IconButton(onClick = { preset = Preset(entries = defaultPreset().entries) }) { Glyph("plus", "新增预设") } }) {
                    items(data.presets, key = { it.id }) { p ->
                        val selected = data.lastPresetId == p.id
                        Surface(shape = RoundedCornerShape(18.dp)) {
                            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = selected, onClick = { vm.selectPreset(null, p.id) })
                                Column(Modifier.weight(1f).clickable { vm.selectPreset(null, p.id) }.padding(vertical = 14.dp)) {
                                    Text(p.name, style = MaterialTheme.typography.titleMedium, color = Ink)
                                    Text(listOfNotNull("最近选择".takeIf { selected }, "${p.entries.size} 个条目", "${p.entries.count { PromptEngine.isOption(it) }} 个选项", "约 ${"%,d".format(PromptEngine.presetTokens(p))} tokens").joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = Muted)
                                }
                                IconButton(onClick = { preset = p }) { Glyph("edit", "编辑预设：${p.name}") }
                                PresetActions(p, data.rememberedOptions[p.id].orEmpty(), vm)
                            }
                        }
                    }
                }
                route == "personas" && story != null -> PersonaPickerScreen(story, data, vm) { route = "" }
                route == "personas" -> Page("用户角色", "这一次，你是谁？", { route = "" }, actions = { IconButton(onClick = { persona = Persona() }) { Glyph("plus", "新增用户角色") } }) {
                    items(data.personas, key = { it.id }) { p ->
                        Column { Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { vm.activatePersona(p.id) }, verticalAlignment = Alignment.CenterVertically) { RadioButton(selected = data.effectivePersonaId() == p.id, onClick = { vm.activatePersona(p.id) }); Avatar(p, 40); Spacer(Modifier.width(8.dp)); Text(if (data.effectivePersonaId() == p.id) "已激活 · ${p.name}" else p.name) }
                            MenuRow("people", "编辑 ${p.name}", p.description.ifBlank { "添加你的故事身份" }) { persona = p }; TextButton(enabled = data.personas.size > 1, onClick = { removingPersona = p }) { Text("删除身份") } }
                    }
                    item { Note(if (story == null) "激活身份用于新故事。" else "选择身份后，返回即可继续当前会话。") }
                }
                story != null -> key(story.id) { ChatScreen(story, data, settings, vm, onConfigure = { route = "ai" }, onBack = { storyId = null }, onPersonas = { route = "personas" }, onOpenStory = { id -> vm.openStory(id) { storyId = it } }) }
                tab == 0 -> HomeScreen(data, settings.homeHero, vm::saveHomeHero, onExportCard = { exportChoice = it }, loadCharacter = vm::fullCharacter, onOpen = { id -> vm.openStory(id) { storyId = it } }, onNew = { tab = 1 }, onHideRecent = vm::hideRecent, onUnpin = { id -> vm.updateStory(id) { it.copy(pinned = false) } }, accent = settings.homeAppearance.accentColor(), onStartChat = { c -> vm.newStory(c, mode = "chat", open = { storyId = it }) })
                tab == 1 && avatarLibrary -> AvatarLibraryScreen(data, bundledCovers, target = coverTarget, onBack = { closeGallery() }, onImport = { coverImport.launch(arrayOf("image/*")) }, onChoose = { id, image -> vm.setCardCover(id, image) { closeGallery() } }, onDelete = { image -> vm.removeCover(image) })
                tab == 1 -> rosterState.SaveableStateProvider("contacts") { ContactsScreen(data, bundledCovers, onExportCard = { exportChoice = it }, loadCharacter = vm::fullCharacter, onDelete = { vm.deleteCharacters(setOf(it.id)) }, expanded = cardsExpanded, onToggleExpanded = { cardsExpanded = !cardsExpanded }, onImport = { cardImport.launch(arrayOf("application/json", "image/png", "application/octet-stream")) }, onEdit = { selected -> vm.action { character = vm.fullCharacter(selected) } }, onChat = { c -> val existing = data.latestStory(c.id); if (existing != null) vm.openStory(existing.id) { storyId = it } else vm.newStory(c) { id -> storyId = id } }, onOpenChat = { c -> val existing = latestSession(data.stories, c.id, chat = true); if (existing != null) vm.openStory(existing.id) { storyId = it } else vm.newStory(c, mode = "chat") { id -> storyId = id } }, onAvatarLibrary = { coverTarget = null; avatarLibrary = true }, onChooseCover = { c -> coverTarget = c; avatarLibrary = true }, onReorder = { order -> vm.updateData { it.copy(characterOrder = order) } }, onUpdate = { change -> vm.updateData(change) }, onStartChat = { c -> vm.newStory(c, mode = "chat", open = { storyId = it }) }) }
                else -> SettingsHome(onOpen = { route = it }, onExport = { baiduExport = false; backupPassword = ""; exportPrompt = true }, onCloud = { baiduExport = true; backupPassword = ""; exportPrompt = true }, onImport = { import.launch(arrayOf("application/json", "application/zip", "application/octet-stream")) })
            }
        }
    }
    }
    character?.let { c -> CharacterEditor(c, generateOpening = vm::generateOpening, onCopyGlobal = vm::copyGlobalBook, onClose = { character = null }, onSave = { vm.saveCharacter(it) { if (character == c) character = null } }) }
    removingPersona?.let { p ->
        AlertDialog(onDismissRequest = { removingPersona = null }, title = { Text("删除「${p.name}」？") }, text = { Text("使用此身份的会话将切换到其他身份。") },
            confirmButton = { TextButton(onClick = {
                vm.updateData { d ->
                    val keep = d.personas.filterNot { it.id == p.id }
                    val next = keep.firstOrNull { it.id == d.activePersonaId } ?: keep.first()
                    d.copy(personas = keep, activePersonaId = next.id, personaBindings = d.personaBindings.filterValues { it != p.id }, stories = d.stories.map { if (it.personaId == p.id) it.copy(personaId = next.id) else it })
                }
                removingPersona = null
            }) { Text("删除") } }, dismissButton = { TextButton(onClick = { removingPersona = null }) { Text("取消") } })
    }
    persona?.let { p -> PersonaEditor(p, onClose = { persona = null }, onSave = { vm.savePersona(it) { if (persona == p) persona = null } }) }
    preset?.let { p -> PresetEditor(p, data.favoritePrompts, vm::toggleFavoritePrompt, vm::editFavoritePrompt, onClose = { preset = null }, onSave = { vm.savePreset(it) { if (preset == p) preset = null } }) }
    savedBackup?.let { uri ->
        AlertDialog(onDismissRequest = { savedBackup = null }, title = { Text("备份已保存") },
            text = { Text("可将这份 ZIP 上传到自己的网盘。若列表里没有百度网盘，请在网盘中选择刚保存的文件上传。上传进度以网盘为准。") },
            confirmButton = { TextButton(onClick = {
                val send = backupShareIntent(uri)
                try {
                    context.startActivity(android.content.Intent.createChooser(send, "选择网盘或其他保存位置"))
                    savedBackup = null
                } catch (_: android.content.ActivityNotFoundException) {
                    vm.notice.value = "请在网盘中选择刚保存的 ZIP 上传"
                    savedBackup = null
                }
            }) { Text("选择网盘") } },
            dismissButton = { TextButton(onClick = { savedBackup = null }) { Text("完成") } })
    }
    if (exportPrompt || confirmRestore != null) {
        fun dismissBackup() { if (restoring) return; restoreError = null; confirmRestore?.delete(); confirmRestore = null; exportPrompt = false; backupPassword = "" }
        AlertDialog(onDismissRequest = { dismissBackup() }, title = { Text(if (exportPrompt && baiduExport) "导出并分享到百度网盘" else if (exportPrompt) "导出本地备份" else "恢复本地备份") },
            text = { Column {
                Text(if (exportPrompt) "密码至少 8 位，仅保护卡片本地状态。聊天和图片未加密，请妥善保管。API 密钥不导出。" else "将替换本机数据，不覆盖本机 API 密钥。请输入导出密码；旧版备份可留空。")
                restoreError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                OutlinedTextField(backupPassword, { backupPassword = it; restoreError = null }, enabled = !restoring, label = { Text("备份密码") }, singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Password))
            } }, confirmButton = { TextButton(enabled = !restoring && running == null && (!exportPrompt || backupPassword.length >= 8), onClick = {
                if (exportPrompt) { exportPrompt = false; export.launch("mios-room-" + java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS")) + ".zip") }
                else {
                    restoring = true
                    vm.restore(requireNotNull(confirmRestore), backupPassword) { error ->
                        restoring = false; restoreError = error; backupPassword = ""
                        if (error == null || confirmRestore?.exists() != true) { confirmRestore = null; restoreError = null }
                    }
                }
            }) { Text(if (exportPrompt) "选择保存位置" else if (restoring) "恢复中…" else "替换并恢复") } },
            dismissButton = { TextButton(onClick = { dismissBackup() }) { Text("取消") } })
    }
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

@Composable private fun RosterSearchField(query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(value = query, onValueChange = onQuery, singleLine = true,
        placeholder = { Text("寻找房间里的伙伴", fontSize = 14.sp) },
        shape = RoundedCornerShape(24.dp),
        colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Color(0x65FFFAFF), focusedContainerColor = Color(0x99FFFAFF), unfocusedBorderColor = Color.White.copy(alpha = .9f), focusedBorderColor = Mauve.copy(alpha = .4f), focusedTextColor = Ink, unfocusedTextColor = Ink),
        modifier = modifier,
        trailingIcon = if (query.isEmpty()) null else { { IconButton(onClick = { onQuery("") }) { Glyph("close", "清空搜索") } } })
}

@Composable private fun RosterTab(label: String, count: Int, active: Boolean, onClick: () -> Unit) {
    Box(Modifier.height(48.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontSize = 12.sp, letterSpacing = 1.8.sp, color = if (active) Ink else Muted)) { append(label) }
                withStyle(SpanStyle(fontSize = 11.sp, letterSpacing = .2.sp, color = if (active) Mauve else Muted.copy(alpha = .7f))) { append(" · $count") }
            },
            fontWeight = if (active) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal
        )
        if (active) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).width(18.dp).height(2.dp).background(Mauve, CircleShape))
    }
}

@Composable private fun SheetAction(icon: String, label: String, danger: Boolean = false, description: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp))
            .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
            .clickable(onClick = onClick).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Glyph(icon, tint = if (danger) Color(0xFFA34E58) else Mauve.copy(alpha = .85f))
        Spacer(Modifier.width(14.dp))
        Text(label, fontSize = 15.sp, color = if (danger) Color(0xFFA34E58) else Ink)
    }
}

@Composable fun MenuRow(icon: String, title: String, subtitle: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = Color(0x99FFFAFF), contentColor = Ink, border = BorderStroke(.7.dp, Color.White.copy(alpha = .8f))) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(48.dp).background(Lilac.copy(alpha = .6f), RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) { Glyph(icon, tint = Ink) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) { Text(title, fontSize = 16.sp, color = Ink); Text(subtitle, fontSize = 13.sp, lineHeight = 20.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            Glyph("next", tint = Ink.copy(alpha = .65f), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable private fun rememberCharacterCover(character: Character, loadCharacter: suspend (Character) -> Character): androidx.compose.ui.graphics.ImageBitmap? {
    return key(character.id, character.directoryRevision, character.avatarPng) {
        produceState<androidx.compose.ui.graphics.ImageBitmap?>(null) {
            value = withContext(Dispatchers.IO) {
                val image = loadCharacter(character).avatarPng
                val bytes = runCatching { java.util.Base64.getDecoder().decode(image) }.getOrNull()
                bytes?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
            }
        }.value
    }
}

@Composable private fun CoverAvatar(character: Character, size: Int, bitmap: androidx.compose.ui.graphics.ImageBitmap?) {
    if (bitmap != null) {
        Image(bitmap, character.name, Modifier.size(size.dp).clip(CircleShape), contentScale = ContentScale.Crop)
    } else {
        Avatar(character.copy(avatarPng = ""), size)
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun HomeScreen(data: AppData, hero: HomeHeroPreferences, onHeroSave: (HomeHeroPreferences) -> Unit, onOpen: (String) -> Unit, onNew: () -> Unit, onUnpin: (String) -> Unit, onHideRecent: (Story) -> Unit, onStartChat: (Character) -> Unit = {}, accent: Color = Mauve, loadCharacter: suspend (Character) -> Character = { it }, onExportCard: (String) -> Unit = {}) {
    var chatPicker by remember { mutableStateOf(false) }
    androidx.compose.runtime.CompositionLocalProvider(LocalContentColor provides Color(0xFF50335F)) {
    var menuStory by remember { mutableStateOf<Story?>(null) }
    var removeCard by remember { mutableStateOf<Story?>(null) }
    val visible = remember(data.characters, data.stories) {
        val characters = data.characters.associateBy { it.id }
        val ordered = data.stories.sortedByDescending { maxOf(it.updated, it.lastOpened) }
        val latest = ordered.distinctBy { it.characterId }.associateBy { it.characterId }
        ordered.distinctBy { it.characterId to (it.mode == "chat") }.filter { story ->
            val c = characters[story.characterId] ?: return@filter false
            val activity = latest.getValue(c.id)
            val hiddenAt = if (story.mode == "chat") c.hiddenRecentChatAt else c.hiddenRecentBookAt
            hiddenAt == 0L || maxOf(activity.updated, activity.lastOpened) > hiddenAt
        }
    }
    val chats = visible.filter { it.mode == "chat" }
    val recent = visible.filter { it.mode != "chat" }.sortedByDescending { it.pinned }
    menuStory?.let { story ->
        AlertDialog(onDismissRequest = { menuStory = null }, title = { Text("角色操作") },
            text = { Column {
                TextButton({ menuStory = null; onExportCard(story.characterId) }) { Text("导出角色卡") }
                TextButton({ menuStory = null; removeCard = story }) { Text("从最近列表移除") }
            } }, confirmButton = { TextButton({ menuStory = null }) { Text("取消") } })
    }
    removeCard?.let { story ->
        AlertDialog(onDismissRequest = { removeCard = null }, title = { Text("从最近列表移除？") },
            text = { Text("会话记录会保留。下次打开该角色的会话，卡片会再次出现。") },
            confirmButton = { TextButton(onClick = { onHideRecent(story); removeCard = null }) { Text("移除") } },
            dismissButton = { TextButton(onClick = { removeCard = null }) { Text("取消") } })
    }
    Page("Mio’s room", "一个只属于你的角落", branded = true, actions = { TextButton(onClick = onNew) { Text("选角色") } }) {
        item { HomeHeroCard(hero, onHeroSave) }

        item { Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { Image(androidx.compose.ui.res.painterResource(R.drawable.recent_stories_title), "最近的故事", Modifier.width(104.dp).height(32.dp), contentScale = ContentScale.Fit); Text("${recent.size} 段相遇", fontSize = 12.sp, color = Muted) } }
        if (recent.isEmpty()) item { OutlinedButton(onClick = onNew, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("选一位角色，开始第一段故事") } }
        if (recent.isNotEmpty()) item {
            val pager = rememberPagerState { recent.size }
            Column {
            HorizontalPager(state = pager, modifier = Modifier.testTag("recent-stories"), pageSpacing = 12.dp, verticalAlignment = Alignment.Top, key = { recent[it].id }) { page ->
            val story = recent[page]
            val character = data.characters.first { it.id == story.characterId }
            val coverBitmap = rememberCharacterCover(character, loadCharacter)
            Surface(modifier = Modifier.combinedClickable(onClick = { onOpen(story.id) }, onLongClick = { menuStory = story }), shape = RoundedCornerShape(22.dp), color = Color(0x70F8F5FF), border = BorderStroke(.6.dp, Color.White.copy(alpha = .65f))) {
                Column(Modifier.fillMaxWidth().padding(7.dp)) {
                    Box(Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(topStart = 17.dp, topEnd = 17.dp))) {
                        coverBitmap?.let { androidx.compose.foundation.Image(it, character.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x36503A64)))))
                    }
                    Row(Modifier.padding(start = 8.dp, end = 8.dp).offset(y = (-13).dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.border(3.dp, Color(0xCCF9F5FF), CircleShape).padding(3.dp)) { CoverAvatar(character, 58, coverBitmap) }
                        Column(Modifier.weight(1f).padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) { Text(character.name, fontSize = 16.sp, fontFamily = RoomSerif, color = Color(0xFF50335F)); if (story.pinned) Text("置顶", fontSize = 9.sp, color = accent) }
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
                        if (story.pinned) {
                            TextButton(onClick = { onUnpin(story.id) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("取消置顶") }
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(
                            onClick = { onOpen(story.id) },
                            modifier = Modifier.heightIn(min = 48.dp),
                            shape = CircleShape,
                            colors = ButtonDefaults.textButtonColors(contentColor = accent),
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
                    Image(androidx.compose.ui.res.painterResource(R.drawable.recent_chats_title), "最近聊天", Modifier.width(88.dp).height(32.dp), contentScale = ContentScale.Fit)
                    Surface(shape = CircleShape, color = accent.copy(alpha = .16f)) { Text("${chats.size} 段对话", modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), fontSize = 11.sp, color = accent) }
                }
                TextButton(onClick = { chatPicker = true }) { Text("新聊天") }
            }
        }
        if (chats.isEmpty()) item { Note("还没有聊天记录。点上面的 ＋ 选一位角色，用聊天的节奏说话。") } else item {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                chats.take(12).forEach { s ->
                    val c = data.characters.first { it.id == s.characterId }
                    val preview = s.messages.lastOrNull()?.let { ChatBubbles.preview(it.text) }?.ifBlank { null } ?: "还没有消息"
                    Surface(shape = RoundedCornerShape(20.dp), color = Color(0xB3FFFFFF), border = BorderStroke(.6.dp, Color.White.copy(alpha = .9f)), modifier = Modifier.width(236.dp).combinedClickable(onClick = { onOpen(s.id) }, onLongClick = { menuStory = s })) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CoverAvatar(c, 40, rememberCharacterCover(c, loadCharacter))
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
            val otherCards = data.characters.filterNot { it.chatCharacter || it.id == RETIRED_DAYAN }
            if (chatCards.isNotEmpty()) {
                Text("聊天角色", color = accent, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                chatCards.forEach { c -> MenuRow("chat", c.name, c.personality.ifBlank { "开始一段聊天" }) { chatPicker = false; onStartChat(c) } }
            }
            if (otherCards.isNotEmpty()) {
                if (chatCards.isNotEmpty()) Text("其他角色", color = accent, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                otherCards.forEach { c -> MenuRow("chat", c.name, c.personality.ifBlank { "开始一段聊天" }) { chatPicker = false; onStartChat(c) } }
            }
        }
    }
}
@Composable private fun RosterChrome(visible: Boolean, anchor: Alignment.Vertical, content: @Composable () -> Unit) {
    AnimatedVisibility(visible, enter = expandVertically(tween(200), expandFrom = anchor),
        exit = shrinkVertically(tween(200), shrinkTowards = anchor)) { content() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun ContactsScreen(data: AppData, bundledCovers: List<String>, onDelete: (Character) -> Unit = {}, expanded: Boolean, onToggleExpanded: () -> Unit, onImport: () -> Unit, onEdit: (Character) -> Unit, onChat: (Character) -> Unit, onOpenChat: (Character) -> Unit, onAvatarLibrary: () -> Unit, onChooseCover: (Character) -> Unit, onReorder: (List<String>) -> Unit, onUpdate: ((AppData) -> AppData) -> Unit, onStartChat: (Character) -> Unit = {}, loadCharacter: suspend (Character) -> Character = { it }, onExportCard: (String) -> Unit = {}) {
    var filter by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var roster by rememberSaveable { mutableStateOf("all") }
    var dockSheet by remember { mutableStateOf(false) }
    var selected by remember(roster, filter, query) { mutableStateOf(setOf<String>()) }
    var selecting by remember(roster, filter, query) { mutableStateOf(false) }
    val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    var compactMenu by remember { mutableStateOf(false) }
    var compactTags by remember { mutableStateOf(false) }
    val threshold = with(androidx.compose.ui.platform.LocalDensity.current) { 24.dp.toPx() }
    val currentExpanded by rememberUpdatedState(expanded)
    val toggleExpanded by rememberUpdatedState(onToggleExpanded)
    val scroll = remember(grid, threshold) {
        object : NestedScrollConnection {
            var distance = 0f
            var requested: Boolean? = null
            private fun request(target: Boolean) {
                if (requested == target) return
                requested = target
                toggleExpanded()
            }
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (requested == currentExpanded) requested = null
                if (!currentExpanded && source == NestedScrollSource.UserInput) {
                    distance = (distance - available.y).coerceAtLeast(0f)
                    if (distance >= threshold) {
                        distance = 0f
                        request(true)
                    }
                }
                return Offset.Zero
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (currentExpanded && consumed.y + available.y > 0f && !grid.canScrollBackward) {
                    compactMenu = false
                    compactTags = false
                    request(false)
                }
                return Offset.Zero
            }
            override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                distance = 0f
                return androidx.compose.ui.unit.Velocity.Zero
            }
        }
    }
    var removing by remember { mutableStateOf<Character?>(null) }
    removing?.let { card ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text("删除「${card.name}」？") },
            text = { Text("该角色的所有会话、存档、收藏和记忆也会一起删除。") },
            confirmButton = { TextButton(onClick = { onDelete(card); removing = null }) { Text("删除") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("取消") } })
    }
    var menuFor by remember { mutableStateOf<Character?>(null) }
    var manageTags by remember { mutableStateOf(false) }
    var batchMenu by remember { mutableStateOf(false) }
    var sortMode by remember(data.characterSort) { mutableStateOf(data.characterSort) }
    val haptics = LocalHapticFeedback.current
    val (chatCharacters, roleplayCharacters) = remember(data.characters) {
        data.characters.filterNot { it.id == RETIRED_DAYAN }.partition { it.chatCharacter }
    }
    var showCounts by rememberSaveable { mutableStateOf(false) }
    val rosterCharacters = if (roster == "chat") chatCharacters else roleplayCharacters
    val allTags = listOf("男性向", "女性向")
    val ordered = remember(rosterCharacters, sortMode, data.characterOrder, filter, query) {
        val search = query.trim()
        when (sortMode) {
        "name" -> rosterCharacters.sortedBy { it.name.lowercase() }
        "manual" -> rosterCharacters.sortedBy { data.characterOrder.indexOf(it.id).let { i -> if (i < 0) Int.MAX_VALUE else i } }
        else -> rosterCharacters.reversed()
        }.filter { (filter.isBlank() || filter in it.tags) && (search.isBlank() || listOf(it.name, it.description, it.personality, it.tags.joinToString(" ")).any { value -> value.contains(search, ignoreCase = true) }) }
    }
    fun leaveCompact() {
        compactMenu = false
        compactTags = false
        onToggleExpanded()
    }
    BackHandler(expanded) { leaveCompact() }
    BackHandler(selecting) { selecting = false; selected = emptySet() }
    val visibleIds = remember(ordered) { ordered.map { it.id }.toSet() }
    val checkedIds = selected.intersect(visibleIds)
    var batchRequest by remember { mutableStateOf<Triple<Set<String>, String, Boolean>?>(null) }
    batchRequest?.let { (ids, tag, add) ->
        val verb = if (add) "添加" else "移除"
        val targets = ordered.filter { it.id in ids }
        AlertDialog(onDismissRequest = { batchRequest = null }, title = { Text("为 ${targets.size} 位角色${verb}「$tag」？") },
            text = { Text(targets.joinToString("、", limit = 8, truncated = "…") { it.name }) },
            dismissButton = { TextButton(onClick = { batchRequest = null }) { Text("取消") } },
            confirmButton = { TextButton(enabled = targets.size == ids.size && ids.isNotEmpty(), onClick = {
                batchRequest = null
                onUpdate { d -> d.copy(characters = d.characters.map { card ->
                    if (card.id !in ids) card else card.copy(tags = if (add) (card.tags + tag).distinct() else card.tags - tag)
                }) }
            }) { Text("确认$verb") } })
    }
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        RosterChrome(!expanded, Alignment.Top) {
            Column {
            Column(Modifier.fillMaxWidth().drawBehind {
                drawRect(Brush.verticalGradient(
                    colorStops = arrayOf(
                        0f to Color(0x8CFAF6FC),
                        0.62f to Color(0x40FAF6FC),
                        1f to Color.Transparent
                    )
                ))
            }) {
                Row(Modifier.fillMaxWidth().padding(start = 22.dp, end = 10.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("联系人", fontFamily = RoomSerif, fontSize = 26.sp, color = Mauve,
                            modifier = Modifier.heightIn(min = 48.dp).clickable(
                                onClickLabel = if (showCounts) "收起角色数量" else "查看角色数量"
                            ) { showCounts = !showCounts }.padding(vertical = 6.dp))
                        if (showCounts) Text("总角色 ${roleplayCharacters.size + chatCharacters.size} · 角色扮演卡 ${roleplayCharacters.size} · 聊天角色 ${chatCharacters.size}", fontSize = 12.sp, color = Muted)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    RosterTab("角色扮演", roleplayCharacters.size, roster == "all") {
                        if (roster != "all") { roster = "all"; filter = ""; selected = emptySet() }
                    }
                    RosterTab("聊天模式", chatCharacters.size, roster == "chat") {
                        if (roster != "chat") { roster = "chat"; filter = ""; selected = emptySet() }
                    }
                }
            }
            RosterSearchField(query, { query = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    (listOf("" to "全部 ${rosterCharacters.size}", "收藏" to "收藏") + allTags.filterNot { it == "收藏" }.map { it to it }).forEach { (tag, label) ->
                        FilterChip(selected = filter == tag, onClick = { filter = tag }, label = { Text(label, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 8.dp)) }, shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(containerColor = Color.Transparent, labelColor = Ink, selectedContainerColor = Color(0x85E3C7F1), selectedLabelColor = Ink),
                            border = FilterChipDefaults.filterChipBorder(enabled = true, selected = filter == tag, borderColor = Color.Transparent, selectedBorderColor = Color.White.copy(alpha = .9f)), modifier = Modifier.heightIn(min = 48.dp))
                    }
                }
            }
        }
        }
        if (selecting) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("已选 ${checkedIds.size} 位", color = Mauve, modifier = Modifier.weight(1f))
            TextButton(onClick = { selected = if (checkedIds == visibleIds) emptySet() else visibleIds }, enabled = visibleIds.isNotEmpty()) { Text(if (checkedIds == visibleIds && checkedIds.isNotEmpty()) "清空" else "全选") }
            Box {
                TextButton(enabled = checkedIds.isNotEmpty(), onClick = { batchMenu = true }) { Text("批量标签"); Glyph("sliders") }
                DropdownMenu(expanded = batchMenu, onDismissRequest = { batchMenu = false }) {
                    allTags.forEach { tag ->
                        listOf(true, false).forEach { add ->
                            val verb = if (add) "添加" else "移除"
                            DropdownMenuItem(text = { Text("$verb 标签：$tag") }, onClick = {
                                batchMenu = false
                                batchRequest = Triple(checkedIds, tag, add)
                            })
                        }
                    }
                }
            }
            TextButton(onClick = { selecting = false; selected = emptySet() }) { Text("取消") }
        }
        LazyVerticalGrid(GridCells.Fixed(if (roster == "chat") 1 else 2), Modifier.fillMaxSize().testTag("character-grid").nestedScroll(scroll), state = grid, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = if (expanded) 80.dp else 108.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(if (roster == "chat") 0.dp else 14.dp)) {
            gridItems(ordered, key = { it.id }) { c ->
                val interaction = remember(c.id) { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val scale by androidx.compose.animation.core.animateFloatAsState(if (pressed) .975f else 1f, label = "card-scale")
                val isSelected = c.id in selected
                fun toggleOrOpen() {
                    if (selecting) selected = if (isSelected) selected - c.id else selected + c.id
                    else if (c.chatCharacter) onOpenChat(c) else onChat(c)
                }
                if (roster == "chat") {
                    val first = c.id == ordered.first().id
                    val last = c.id == ordered.last().id
                    val shape = RoundedCornerShape(
                        topStart = if (first) 22.dp else 0.dp, topEnd = if (first) 22.dp else 0.dp,
                        bottomStart = if (last) 22.dp else 0.dp, bottomEnd = if (last) 22.dp else 0.dp)
                    Column(Modifier.fillMaxWidth().clip(shape).background(Color.White.copy(alpha = .52f))
                        .border(BorderStroke(.7.dp, Color.White.copy(alpha = .72f)), shape)
                        .combinedClickable(onClick = { if (!selecting) onOpenChat(c) else selected = if (isSelected) selected - c.id else selected + c.id },
                            onLongClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                menuFor = c
                            })) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(start = 14.dp, end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            CoverAvatar(c, 44, rememberCharacterCover(c, loadCharacter))
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(c.name, color = Ink, fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val detail = c.rosterSummary()
                                if (detail.isNotEmpty()) Text(detail, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (isSelected) Box(Modifier.padding(end = 12.dp).size(22.dp).background(Mauve, CircleShape), contentAlignment = Alignment.Center) { Glyph("check", tint = Color.White, modifier = Modifier.size(14.dp)) }
                            else if ("收藏" in c.tags) Glyph("bookmarkFilled", "已收藏", Modifier.size(15.dp), tint = Mauve.copy(alpha = .55f))
                        }
                        if (!last) HorizontalDivider(Modifier.padding(start = 70.dp), color = Mauve.copy(alpha = .13f))
                    }
                } else {
                    val shape = RoundedCornerShape(24.dp)
                    val detail = c.rosterSummary()
                    Box(
                        Modifier
                            .shadow(9.dp, shape, ambientColor = Color(0x40C7A6D3), spotColor = Color(0x30B99BD0))
                            .clip(shape)
                            .background(Color.White.copy(alpha = .36f))
                            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = .20f), Color.Transparent)))
                            .border(BorderStroke(.8.dp, Color.White.copy(alpha = if (isSelected) 1f else .78f)), shape)
                            .graphicsLayer { scaleX = scale; scaleY = scale }
                            .combinedClickable(interactionSource = interaction, indication = null,
                                onClick = { toggleOrOpen() },
                                onLongClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    menuFor = c
                                })
                    ) {
                        Column(Modifier.padding(6.dp)) {
                            Box(Modifier.fillMaxWidth().aspectRatio(.92f).clip(RoundedCornerShape(19.dp))) {
                                val bmp = rememberCharacterCover(c, loadCharacter)
                                if (bmp != null) androidx.compose.foundation.Image(bmp, c.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                else Box(Modifier.fillMaxSize().background(listOf(Lilac, Sage, Blush)[c.tint.mod(3)]), contentAlignment = Alignment.Center) {
                                    Text(c.initials.ifBlank { c.name.take(1) }, fontFamily = RoomSerif, fontSize = 46.sp, color = Mauve)
                                }
                                if (c.chatCharacter) Surface(shape = CircleShape, color = Color(0xD9F4F0E7), border = BorderStroke(.6.dp, Color.White.copy(alpha = .9f)), modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
                                    Text("CHAT", fontSize = 8.sp, letterSpacing = 1.4.sp, color = Color(0xFF5F6B57), modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                                }
                            }
                            Row(Modifier.fillMaxWidth().padding(start = 9.dp, end = 9.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(c.name, fontFamily = RoomSerif, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, fontSize = 19.sp, color = Ink,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                if ("收藏" in c.tags) { Spacer(Modifier.width(5.dp)); Glyph("bookmarkFilled", "已收藏", Modifier.size(12.dp), tint = Mauve.copy(alpha = .55f)) }
                            }
                            Text(detail.ifBlank { "还没有简介" }, fontSize = 11.sp, lineHeight = 15.sp,
                                color = if (detail.isBlank()) Muted.copy(alpha = .55f) else Muted,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 9.dp, end = 9.dp, top = 2.dp, bottom = 8.dp))
                        }
                        if (isSelected) Box(Modifier.align(Alignment.TopEnd).padding(12.dp).size(22.dp).background(Mauve, CircleShape), contentAlignment = Alignment.Center) {
                            Glyph("check", tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
            if (ordered.isEmpty()) item(key = "footer", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                Text(
                    when {
                        filter == "收藏" && query.isBlank() -> "长按角色，选择「加入收藏」后会显示在这里"
                        filter.isNotBlank() || query.isNotBlank() -> "没有找到符合条件的伙伴"
                        roster == "chat" -> "还没有聊天角色。新建时打开「聊天专用角色」，或在角色档案里勾选。"
                        data.characters.isNotEmpty() -> "没有找到符合条件的伙伴"
                        else -> "还没有角色卡"
                    },
                    color = Muted, fontSize = 12.sp, modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }
        if (!expanded) Box(Modifier.align(Alignment.BottomEnd).padding(end = 18.dp, bottom = 18.dp)) {
            Surface(shape = CircleShape, color = Color.White.copy(alpha = .42f), border = BorderStroke(.8.dp, Color.White.copy(alpha = .85f)), shadowElevation = 10.dp) {
                IconButton(onClick = { dockSheet = true }, modifier = Modifier.size(56.dp)) { Glyph("plus", "角色操作", tint = Mauve) }
            }
        }
        if (expanded) Box(Modifier.align(Alignment.BottomEnd).imePadding().padding(16.dp)) {
            Surface(shape = CircleShape, color = Paper, shadowElevation = 4.dp) {
                IconButton(onClick = { compactMenu = true }) { Glyph("more", "角色工具", tint = Mauve) }
            }
            DropdownMenu(expanded = compactMenu, onDismissRequest = { compactMenu = false }) {
                DropdownMenuItem(text = { Text(if (filter.isBlank()) "筛选标签" else "筛选标签 · $filter") }, leadingIcon = { Glyph("sliders") }, onClick = { compactMenu = false; compactTags = true })
                HorizontalDivider()
                DropdownMenuItem(text = { Text(if (roster == "chat") "新建聊天角色卡" else "新建角色卡") }, leadingIcon = { Glyph("plus") }, onClick = { compactMenu = false; onEdit(Character(chatCharacter = roster == "chat")) })
                DropdownMenuItem(text = { Text("导入角色卡") }, leadingIcon = { Glyph("upload") }, onClick = { compactMenu = false; onImport() })
                HorizontalDivider()
                DropdownMenuItem(text = { Text("退出全屏") }, onClick = ::leaveCompact)
            }
            DropdownMenu(expanded = compactTags, onDismissRequest = { compactTags = false }) {
                (listOf("", "收藏") + allTags + rosterCharacters.flatMap { it.tags }).distinct().forEach { tag ->
                    DropdownMenuItem(text = { Text(tag.ifBlank { "全部角色" }) }, trailingIcon = { if (filter == tag) Glyph("check") },
                        onClick = { filter = tag; compactTags = false })
                }
            }
        }
    }
    if (dockSheet) ModalBottomSheet(onDismissRequest = { dockSheet = false }, containerColor = Color(0xFFFCF8FE), sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
            Text("角色", fontFamily = RoomSerif, fontSize = 20.sp, color = Ink, modifier = Modifier.padding(start = 8.dp, bottom = 6.dp))
            SheetAction("plus", "新建角色卡") { dockSheet = false; onEdit(Character()) }
            SheetAction("chat", "新建聊天角色卡") { dockSheet = false; onEdit(Character(chatCharacter = true)) }
            SheetAction("upload", "导入角色卡") { dockSheet = false; onImport() }
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = Mauve.copy(alpha = .1f))
            SheetAction("image", "图片库") { dockSheet = false; onAvatarLibrary() }
            SheetAction("sliders", "管理标签") { dockSheet = false; manageTags = true }
            SheetAction("expand", "全屏浏览", description = "全屏浏览角色") { dockSheet = false; onToggleExpanded() }
            SheetAction("check", if (!selecting) "选择角色" else "取消选择") { dockSheet = false; selecting = !selecting; selected = emptySet() }
            HorizontalDivider(Modifier.padding(vertical = 6.dp), color = Mauve.copy(alpha = .1f))
            Text("排序", fontSize = 12.sp, color = Muted, modifier = Modifier.padding(start = 8.dp, top = 4.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("recent" to "最近添加", "name" to "按名称", "manual" to "手动排序").forEach { (key, label) ->
                    FilterChip(selected = sortMode == key, onClick = { sortMode = key; onUpdate { it.copy(characterSort = key) } }, label = { Text(label) }, shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(containerColor = Color.Transparent, selectedContainerColor = Color(0x85E3C7F1), labelColor = Ink, selectedLabelColor = Ink),
                        border = FilterChipDefaults.filterChipBorder(enabled = true, selected = sortMode == key, borderColor = Color.White.copy(alpha = .7f), selectedBorderColor = Color.White),
                        modifier = Modifier.heightIn(min = 48.dp))
                }
            }
        }
    }
    menuFor?.let { c ->
        ModalBottomSheet(onDismissRequest = { menuFor = null }, containerColor = Color(0xFFFCF8FE), sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, bottom = 14.dp)) {
                    CoverAvatar(c, 52, rememberCharacterCover(c, loadCharacter))
                    Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(c.name, fontFamily = RoomSerif, fontSize = 21.sp, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(c.rosterSummary().ifBlank { "长按角色查看更多操作" }, fontSize = 12.sp, color = Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text("${data.stories.count { it.characterId == c.id && it.mode != "chat" }} 段故事 · ${data.stories.count { it.characterId == c.id && it.mode == "chat" }} 次聊天", fontSize = 11.sp, color = Mauve.copy(alpha = .8f))
                    }
                }
                SheetAction("chat", "开始聊天") { menuFor = null; onStartChat(c) }
                SheetAction("edit", "编辑角色") { menuFor = null; onEdit(c) }
                SheetAction("image", "导出角色卡") { menuFor = null; onExportCard(c.id) }
                SheetAction("image", "更换封面") { menuFor = null; onChooseCover(c) }
                SheetAction(if ("收藏" in c.tags) "bookmarkFilled" else "bookmark", if ("收藏" in c.tags) "取消收藏" else "加入收藏") {
                    onUpdate { d -> d.copy(characters = d.characters.map { if (it.id == c.id) it.copy(tags = if ("收藏" in it.tags) it.tags - "收藏" else it.tags + "收藏") else it }) }
                    menuFor = null
                }
                SheetAction("up", "移到最前") {
                    sortMode = "manual"
                    onUpdate { it.moveFirst(c.id) }
                    menuFor = null
                }
                SheetAction("sliders", "管理标签") { selecting = true; selected = setOf(c.id); manageTags = true; menuFor = null }
                HorizontalDivider(Modifier.padding(vertical = 6.dp), color = Mauve.copy(alpha = .1f))
                SheetAction("delete", "删除角色卡", danger = true) { menuFor = null; removing = c }
            }
        }
    }
    if (manageTags) AlertDialog(onDismissRequest = { manageTags = false }, title = { Text("标签管理") }, text = { Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("当前分组 · 已选 ${checkedIds.size} 位角色", color = Muted, fontSize = 14.sp)
        if (checkedIds.isEmpty()) TextButton(onClick = { manageTags = false; selecting = true }) { Text("选择角色后添加或移除标签 →") }
        allTags.forEach { tag -> Surface(color = Color(0x70EDE7F1), shape = RoundedCornerShape(16.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                if (checkedIds.isNotEmpty()) Checkbox(checked = data.characters.filter { it.id in checkedIds }.all { tag in it.tags }, onCheckedChange = { checked -> onUpdate { d -> d.copy(characters = d.characters.map { if (it.id in checkedIds) it.copy(tags = if (checked) (it.tags + tag).distinct() else it.tags - tag) else it }) } })
                Column(Modifier.weight(1f).padding(8.dp)) { Text(tag, color = Ink); Text("${rosterCharacters.count { tag in it.tags }} 位伙伴", fontSize = 11.sp, color = Muted) }
            }
        } }
    } }, confirmButton = { TextButton(onClick = { manageTags = false }) { Text("完成") } })
}
@Composable private fun AvatarLibraryScreen(data: AppData, bundledCovers: List<String>, target: Character?, onBack: () -> Unit, onImport: () -> Unit, onChoose: (String, String) -> Unit, onDelete: (String) -> Unit) {
    var deleting by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<String?>(null) }
    fun applyCover(image: String) {
        if (target == null) pending = image else onChoose(target.id, image)
    }
    pending?.let { image ->
        AlertDialog(onDismissRequest = { pending = null }, title = { Text("为谁更换封面？") }, text = {
            LazyColumn(Modifier.heightIn(max = 400.dp)) {
                if (data.characters.isEmpty()) item { Text("请先在联系人中创建角色") }
                items(data.characters, key = { it.id }) { card ->
                    TextButton(onClick = { pending = null; onChoose(card.id, image) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(card.name) }
                }
            }
        }, confirmButton = { TextButton(onClick = { pending = null }) { Text("取消") } })
    }
    val images = (bundledCovers + data.avatarLibrary).distinct()
    Page("图片库", "本机封面 · ${images.size} 张", onBack, actions = { IconButton(onClick = onImport) { Glyph("upload", "导入图片") } }) {
        if (images.isEmpty()) item { Note("图片库为空。导入图片后，可在联系人卡片中使用。") }
        items(images, key = { it.hashCode() }) { image ->
            val bmp = remember(image) { runCatching { val bytes = java.util.Base64.getDecoder().decode(image); android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull() }
            Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface) {
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    bmp?.let { androidx.compose.foundation.Image(it, "封面预览", Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop) }
                    Column(Modifier.weight(1f).clickable { applyCover(image) }) { Text(if (image in bundledCovers) "预设封面" else "导入封面", fontSize = 15.sp); Text("${target?.let { "应用到 ${it.name}" } ?: "选择角色"} · ${data.characters.count { if (it.directoryOnly) it.directoryAvatarHash == image.hashCode() else it.avatarPng == image }} 位使用", fontSize = 12.sp, color = Muted) }
                    IconButton(onClick = { applyCover(image) }) { Glyph("check", "应用这张封面") }
                    if (image !in bundledCovers) IconButton(onClick = { deleting = image }) { Glyph("delete", "删除图片") }
                }
            }
        }
    }
    deleting?.let { image -> AlertDialog(onDismissRequest = { deleting = null }, title = { Text("删除这张图片？") }, text = { Text("使用中的角色封面会恢复为默认图片。") }, confirmButton = { TextButton(onClick = { onDelete(image); deleting = null }) { Text("删除") } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text("取消") } }) }
}
private fun backupShareIntent(uri: android.net.Uri) = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
    type = "application/zip"
    putExtra(android.content.Intent.EXTRA_STREAM, uri)
    clipData = android.content.ClipData.newRawUri("备份 ZIP", uri)
    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
}

@Composable fun SettingsHome(onOpen: (String) -> Unit, onExport: () -> Unit, onCloud: () -> Unit, onImport: () -> Unit) {
    val context = LocalContext.current
    val version = remember(context) { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }
    Page("设置", "让这里，成为你喜欢的样子。", branded = true) {
        item { Text("AI 与故事", color = Muted, fontSize = 13.sp) }
        item { MenuRow("sparkles", "AI 连接", "DeepSeek / 自定义兼容接口") { onOpen("ai") } }
        item { MenuRow("sliders", "生成参数", "温度、回复长度与上下文预算") { onOpen("parameters") } }
        item { MenuRow("book", "提示词预设", "条目编排与会话选项") { onOpen("presets") } }
        item { MenuRow("people", "用户角色", "在故事中使用的身份") { onOpen("personas") } }
        item { Text("我的房间", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
        item { MenuRow("library", "全局世界书", "管理所有角色共用的世界书") { onOpen("worldBooks") } }
        item { MenuRow("sliders", "插件管理", "龙血玄黄·数据库、卡片脚本与变量") { onOpen("plugins") } }
        item { MenuRow("moon", "外观设置", "首页、阅读与聊天外观") { onOpen("appearance") } }
        item { MenuRow("upload", "导出并分享到百度网盘", "保存备份后，在百度网盘确认上传", onCloud) }
        item { MenuRow("download", "导出备份", "保存完整 ZIP，可上传到自己的网盘", onExport) }
        item { MenuRow("upload", "恢复备份", "从备份 ZIP 或旧版 JSON 恢复", onImport) }
        item { Text(version, color = Mauve.copy(alpha = .7f), fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Light, letterSpacing = 1.sp, modifier = Modifier.padding(vertical = 16.dp)) }
    }
}




