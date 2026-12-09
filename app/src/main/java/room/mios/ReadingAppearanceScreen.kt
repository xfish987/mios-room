package room.mios

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.io.File

internal val readingBackgrounds = listOf("solid" to "纯色", "stardust" to "星尘", "mist" to "雾光", "window" to "窗边", "shelf" to "书架", "night" to "晚安")
internal fun readingBackgroundResource(id: String): Int = when (id) {
    "window" -> R.drawable.home_background
    "shelf" -> R.drawable.contacts_background
    "night" -> R.drawable.settings_background
    else -> R.drawable.chat_background
}

internal val stardustGradient = androidx.compose.ui.graphics.Brush.linearGradient(
    listOf(Color(0xFF0B1838), Color(0xFF233760), Color(0xFF4D4177))
)

@Composable internal fun ReadingBackgroundLayer(profile: ReadingProfile, backgrounds: List<ReadingBackground>, modifier: Modifier = Modifier) {
    if (profile.backgroundId == "stardust") { Box(modifier.fillMaxSize().background(stardustGradient)); return }
    if (profile.backgroundId == "solid") { Box(modifier.fillMaxSize().background(Color(android.graphics.Color.parseColor(profile.backgroundColor)))); return }
    val image = backgrounds.firstOrNull { it.id == profile.backgroundId }?.image
    val bitmap = remember(image) { image?.let { runCatching { val bytes = java.util.Base64.getDecoder().decode(it); android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull() } }
    if (bitmap != null) Image(bitmap, null, modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    else Image(painterResource(readingBackgroundResource(profile.backgroundId)), null, modifier.fillMaxSize(), contentScale = ContentScale.Crop)
}

@Composable fun ReadingAppearanceScreen(original: Settings, vm: MioViewModel, onBack: () -> Unit, previewStory: Story? = null) {
    val data by vm.data.collectAsStateWithLifecycle()
    val story = previewStory ?: data.stories.maxByOrNull { it.updated }
    val summary = data.characters.find { it.id == story?.characterId } ?: data.characters.firstOrNull() ?: Character(name = "Mio")
    val character = key(summary.id, summary.directoryRevision) {
        produceState<Character?>(if (summary.directoryOnly) null else summary) { value = vm.fullCharacter(summary) }.value
    }
    if (character == null) { RoomLoadingScreen(); return }

    val persona = data.personas.find { it.id == story?.personaId } ?: data.personas.firstOrNull()
    ReadingAppearanceEditor(original, character, persona, story,
        onSave = vm::saveReadingProfile, onActivate = vm::activateReadingProfile,
        onDelete = vm::deleteReadingProfile, onBackground = vm::addReadingBackground,
        onFont = vm::addReadingFont, onBack = onBack)
}

@Composable internal fun ReadingAppearanceEditor(
    original: Settings, character: Character, persona: Persona?, story: Story?,
    onSave: (ReadingProfile, Boolean) -> Unit, onActivate: (String) -> Unit, onDelete: (String) -> Unit,
    onBackground: (ReadingBackground) -> Unit, onFont: (ReadingFont) -> Unit, onBack: () -> Unit
) {
    val profiles = original.availableReadingProfiles()
    val saver = remember { Saver<ReadingProfile, String>(save = { codec.encodeToString(it) }, restore = { codec.decodeFromString<ReadingProfile>(it) }) }
    var draft by rememberSaveable(stateSaver = saver) { mutableStateOf(original.activeReadingProfile()) }
    var baseline by rememberSaveable(stateSaver = saver) { mutableStateOf(original.activeReadingProfile()) }
    var schemeMenu by remember { mutableStateOf(false) }
    var actions by remember { mutableStateOf(false) }
    var nameAction by rememberSaveable { mutableStateOf<String?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var deleting by remember { mutableStateOf(false) }
    var preview by rememberSaveable { mutableStateOf(false) }
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dirty = draft != baseline
    fun guarded(action: () -> Unit) { if (dirty) pending = action else action() }
    fun select(profile: ReadingProfile) { draft = profile; baseline = profile }
    fun uniqueName(base: String): String { var next = base; var n = 2; while (profiles.any { it.name == next }) { next = "$base $n"; n++ }; return next }
    LaunchedEffect(profiles) { profiles.firstOrNull { it.id == draft.id && it == draft }?.let { baseline = it } }
    BackHandler { guarded(onBack) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            busy = true; error = ""
            try {
                val image = withContext(Dispatchers.IO) { val bitmap = loadAvatarSource(context, uri); try { val bytes = java.io.ByteArrayOutputStream(); bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, bytes); java.util.Base64.getEncoder().encodeToString(bytes.toByteArray()) } finally { bitmap.recycle() } }
                val background = ReadingBackground(newId(), "自选背景 ${original.readingBackgrounds.size + 1}", image)
                onBackground(background); draft = draft.copy(backgroundId = background.id)
            } catch (_: Exception) { error = "无法读取背景，请重新选择一张图片。" } finally { busy = false }
        }
    }
    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            busy = true; error = ""
            try {
                val font = withContext(Dispatchers.IO) {
                    val displayName = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "自选字体"
                    val bytes = context.contentResolver.openInputStream(uri)?.readBytesLimited(40_000_000) ?: error("无法读取字体")
                    val id = newId(); val fileName = "$id.font"
                    val file = File(context.filesDir, "reading-fonts/$fileName").apply { parentFile?.mkdirs(); writeBytes(bytes) }
                    try { android.graphics.Typeface.createFromFile(file) } catch (e: Exception) { file.delete(); throw e }
                    ReadingFont(id, displayName.substringBeforeLast('.').take(30), fileName)
                }
                onFont(font); draft = draft.copy(fontId = font.id)
            } catch (_: Exception) { error = "无法使用这份字体，请选择有效的 TTF、OTF 或 TTC 文件（40MB 以内）。" } finally { busy = false }
        }
    }
    Page("阅读外观", if (dirty) "有未保存的调整" else "${draft.name} · ${if (original.activeReadingProfile().id == draft.id) "已启用" else "未启用"}", { guarded(onBack) }, actions = {
        TextButton(onClick = { preview = true }) { Text("预览") }
    }) {
        item {
            Surface(color = Color(0x80FFF9FF), shape = RoundedCornerShape(22.dp), border = BorderStroke(.7.dp, Color.White.copy(alpha = .85f))) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    TextButton(onClick = { schemeMenu = true }, contentPadding = PaddingValues(0.dp), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.Start) { Text("阅读方案", color = Muted, fontSize = 11.sp); Text(draft.name, color = Ink, fontFamily = RoomSerif, fontSize = 20.sp) }
                        Glyph("down", "切换阅读方案", modifier = Modifier.size(18.dp))
                    }
                    DropdownMenu(expanded = schemeMenu, onDismissRequest = { schemeMenu = false }) {
                        if (profiles.none { it.id == "midnight" }) DropdownMenuItem(text = { Text("黑夜") }, onClick = {
                            schemeMenu = false
                            guarded { val p = ReadingProfile(id = "midnight", name = uniqueName("黑夜"), backgroundId = "solid").withStardustColors(); select(p); onSave(p, true) }
                        })
                        profiles.forEach { profile -> DropdownMenuItem(text = { Text(profile.name + if (original.activeReadingProfile().id == profile.id) " · 已启用" else "") }, onClick = { schemeMenu = false; guarded { select(profile); onActivate(profile.id) } }) }
                    }
                }
                Box {
                    IconButton(onClick = { actions = true }) { Glyph("more", "方案管理") }
                    DropdownMenu(expanded = actions, onDismissRequest = { actions = false }) {
                        DropdownMenuItem(text = { Text("新增方案") }, onClick = { actions = false; guarded { val profile = ReadingProfile(id = newId(), name = uniqueName("新方案")); select(profile); onSave(profile, false) } })
                        DropdownMenuItem(text = { Text("重命名") }, onClick = { actions = false; name = draft.name; nameAction = "rename" })
                        DropdownMenuItem(text = { Text("另存为") }, onClick = { actions = false; name = uniqueName("${draft.name.take(20)} 副本"); nameAction = "copy" })
                        DropdownMenuItem(text = { Text("删除方案") }, enabled = profiles.size > 1, onClick = { actions = false; deleting = true })
                    }
                }
            }
            HorizontalDivider(Modifier.padding(top = 12.dp, bottom = 8.dp), color = Mauve.copy(alpha = .1f), thickness = .5.dp)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (dirty) "调整尚未保存" else if (original.activeReadingProfile().id == draft.id) "当前正在使用" else "尚未启用", color = Muted, fontSize = 12.sp)
                TextButton(onClick = { onSave(draft, true) }, enabled = !busy, shape = CircleShape, colors = ButtonDefaults.textButtonColors(containerColor = Lilac.copy(alpha = .55f), contentColor = Ink), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), modifier = Modifier.heightIn(min = 48.dp)) { Glyph("check", modifier = Modifier.size(15.dp)); Spacer(Modifier.width(6.dp)); Text("保存并启用", fontSize = 13.sp) }
            }
            }
            }
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        }
        item { AppearanceHeading("页面背景") }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                (readingBackgrounds + original.readingBackgrounds.map { it.id to it.name }).forEach { (id, label) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface(onClick = { draft = draft.copy(backgroundId = id) }, modifier = Modifier.size(64.dp, 88.dp), shape = RoundedCornerShape(12.dp), border = BorderStroke(if (draft.backgroundId == id) 2.dp else .7.dp, if (draft.backgroundId == id) Mauve else Color.White)) {
                            ReadingBackgroundLayer(draft.copy(backgroundId = id), original.readingBackgrounds)
                        }
                        Text(label, fontSize = 11.sp, color = if (draft.backgroundId == id) Ink else Muted, modifier = Modifier.padding(top = 8.dp), maxLines = 1)
                    }
                }
            }
            OutlinedButton(onClick = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("从本机选择背景") }
        }
        if (draft.backgroundId == "solid") item { AppearanceColor("背景颜色", draft.backgroundColor) { draft = draft.copy(backgroundColor = it) } }
        item { AppearanceHeading("回复统计") }
        item { ToggleRow("显示回复 Token 数", draft.showReplyTokens) { draft = draft.copy(showReplyTokens = it) } }
        item { ToggleRow("显示回复耗时", draft.showReplyDuration) { draft = draft.copy(showReplyDuration = it) } }
        item { AppearanceHeading("头像背景") }
        item { ToggleRow("我的消息背景显示我的头像", draft.showPortrait) { draft = draft.copy(showPortrait = it) } }
        item { ToggleRow("角色消息背景显示角色头像", draft.showCharacterPortrait) { draft = draft.copy(showCharacterPortrait = it) } }
        if (draft.showPortrait || draft.showCharacterPortrait) {
            item { AppearanceSlider("头像大小", "${(draft.portraitScale * 100).toInt()}%", draft.portraitScale, .35f..1f) { draft = draft.copy(portraitScale = it) } }
            item { AppearanceSlider("头像不透明度", "${(draft.portraitAlpha * 100).toInt()}%", draft.portraitAlpha, 0f..1f) { draft = draft.copy(portraitAlpha = it) } }
            item { ToggleRow("位置跟随发送者（你在左，角色在右）", draft.portraitBySpeaker) { draft = draft.copy(portraitBySpeaker = it) } }
            if (!draft.portraitBySpeaker) item { AppearanceSlider("横向位置", "${(draft.portraitX * 100).toInt()}%", draft.portraitX, 0f..1f) { draft = draft.copy(portraitX = it) } }
            item { AppearanceSlider("纵向位置", "${(draft.portraitY * 100).toInt()}%", draft.portraitY, 0f..1f) { draft = draft.copy(portraitY = it) } }
        }
        item { AppearanceHeading("字体与正文") }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (listOf("serif" to "思源宋体", "sans" to "系统黑体") + original.readingFonts.map { it.id to it.name }).forEach { (id, name) -> FilterChip(selected = draft.fontId == id, onClick = { draft = draft.copy(fontId = id) }, label = { Text(name) }) }
            }
            OutlinedButton(onClick = { fontPicker.launch(arrayOf("font/*", "application/x-font-ttf", "application/x-font-opentype", "application/octet-stream")) }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("导入本机字体") }
        }
        item { AppearanceSlider("字号", "${draft.fontSize.toInt()} sp", draft.fontSize, 14f..28f) { draft = draft.copy(fontSize = it) } }
        item { AppearanceWeight("正文粗细", draft.fontWeight) { draft = draft.copy(fontWeight = it) } }
        item { AppearanceColor("正文颜色", draft.textColor) { draft = draft.copy(textColor = it) } }
        item { AppearanceSlider("首行缩进", "%.1f 字".format(draft.firstLineIndent), draft.firstLineIndent, 0f..4f) { draft = draft.copy(firstLineIndent = it) } }
        item { AppearanceSlider("字间距", "%.1f".format(draft.letterSpacing), draft.letterSpacing, -1f..6f) { draft = draft.copy(letterSpacing = it) } }
        item { AppearanceSlider("行间距", "%.2f 倍".format(draft.lineHeight), draft.lineHeight, 1.4f..2.3f) { draft = draft.copy(lineHeight = it) } }
        item { AppearanceSlider("段间距", "${draft.paragraphSpacing.toInt()} dp", draft.paragraphSpacing, 0f..64f) { draft = draft.copy(paragraphSpacing = it) } }
        item { AppearanceHeading("正文留白") }
        item { AppearanceSlider("左侧留白", "${draft.paddingLeft.toInt()} dp", draft.paddingLeft, 0f..80f) { draft = draft.copy(paddingLeft = it) } }
        item { AppearanceSlider("右侧留白", "${draft.paddingRight.toInt()} dp", draft.paddingRight, 0f..80f) { draft = draft.copy(paddingRight = it) } }
        item { AppearanceSlider("上方留白", "${draft.paddingTop.toInt()} dp", draft.paddingTop, 0f..80f) { draft = draft.copy(paddingTop = it) } }
        item { AppearanceSlider("下方留白", "${draft.paddingBottom.toInt()} dp", draft.paddingBottom, 0f..80f) { draft = draft.copy(paddingBottom = it) } }
        item { AppearanceHeading("对白与强调") }
        item { AppearanceColor("“”对白颜色", draft.dialogueColor) { draft = draft.copy(dialogueColor = it) }; AppearanceWeight("对白粗细", draft.dialogueWeight) { draft = draft.copy(dialogueWeight = it) } }
        item { AppearanceColor("*斜体*颜色", draft.italicColor) { draft = draft.copy(italicColor = it) }; AppearanceWeight("斜体粗细", draft.italicWeight) { draft = draft.copy(italicWeight = it) } }
        item { AppearanceColor("**粗体**颜色", draft.boldColor) { draft = draft.copy(boldColor = it) }; AppearanceWeight("粗体字重", draft.boldWeight) { draft = draft.copy(boldWeight = it) } }
        item { OutlinedButton(onClick = { preview = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("打开整页预览") } }
    }
    if (preview) Dialog(onDismissRequest = { preview = false }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        var user by rememberSaveable { mutableStateOf(false) }
        val previewSettings = original.copy(readingProfiles = listOf(draft), activeReadingProfileId = draft.id)
        Box(Modifier.fillMaxSize()) {
            ReadingBackgroundLayer(draft, original.readingBackgrounds)
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { preview = false }) { Glyph("back", "关闭预览") }
                    Text("方案预览", color = Ink, fontFamily = RoomSerif, fontSize = 20.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onSave(draft, true) }) { Text("保存并启用") }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !user, onClick = { user = false }, label = { Text("${character.name} · 叙述") })
                    FilterChip(selected = user, onClick = { user = true }, label = { Text("${persona?.name ?: "你"} · 回应") })
                }
                val role = if (user) "user" else "assistant"
                val text = (story?.messages?.lastOrNull { it.role == role }?.text ?: if (user) "我收起雨伞，在窗边坐下。" else character.greeting.ifBlank { "窗外的雨停了。" }) + "\n\n“我会为你留一盏灯。”\n\n*窗边的风轻轻翻动书页。*\n\n**故事还在继续。**"
                Box(Modifier.weight(1f)) { BookMessagePage(Message(id = "preview-$role", role = role, text = text), text, character, persona, previewSettings, text, {}, {}) }
            }
        }
        BackHandler { preview = false }
    }
    if (pending != null) AlertDialog(onDismissRequest = { pending = null }, title = { Text("有未保存的外观调整") }, text = { Text("离开后将放弃这些调整。") }, confirmButton = { TextButton(onClick = { val action = pending; pending = null; action?.invoke() }) { Text("放弃调整") } }, dismissButton = { TextButton(onClick = { pending = null }) { Text("继续编辑") } })
    if (deleting) AlertDialog(onDismissRequest = { deleting = false }, title = { Text("删除「${draft.name}」？") }, text = { Text("仅删除这份阅读方案，聊天记录不受影响。") }, confirmButton = { TextButton(onClick = { val id = draft.id; select(profiles.first { it.id != id }); onDelete(id); deleting = false }) { Text("删除") } }, dismissButton = { TextButton(onClick = { deleting = false }) { Text("取消") } })
    if (nameAction != null) {
        val valid = name.isNotBlank() && name.length <= 30 && profiles.none { it.name.equals(name.trim(), true) && (nameAction == "copy" || it.id != draft.id) }
        AlertDialog(onDismissRequest = { nameAction = null }, title = { Text(if (nameAction == "copy") "另存为" else "重命名方案") }, text = { OutlinedTextField(value = name, onValueChange = { name = it.take(30) }, label = { Text("方案名称") }, singleLine = true, isError = !valid) }, confirmButton = { TextButton(enabled = valid, onClick = {
            if (nameAction == "copy") { val profile = draft.copy(id = newId(), name = name.trim()); select(profile); onSave(profile, true) }
            else { val saved = profiles.firstOrNull { it.id == draft.id } ?: baseline; onSave(saved.copy(name = name.trim()), false); draft = draft.copy(name = name.trim()); baseline = baseline.copy(name = name.trim()) }
            nameAction = null
        }) { Text("保存") } }, dismissButton = { TextButton(onClick = { nameAction = null }) { Text("取消") } })
    }
}

@Composable private fun AppearanceHeading(title: String) { Text(title, fontFamily = RoomSerif, fontSize = 20.sp, color = Ink, modifier = Modifier.padding(top = 8.dp)) }
@Composable internal fun AppearanceSlider(title: String, valueLabel: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column { Row(Modifier.fillMaxWidth()) { Text(title, color = Ink, modifier = Modifier.weight(1f)); Text(valueLabel, color = Muted, fontSize = 13.sp) }; Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range, modifier = Modifier.semantics { contentDescription = title }) }
}
@Composable private fun AppearanceWeight(title: String, value: Int, onChange: (Int) -> Unit) { AppearanceSlider(title, "$value", value.toFloat(), 100f..900f) { onChange((it / 100).toInt().coerceIn(1, 9) * 100) } }
@Composable internal fun AppearanceColor(title: String, value: String, onChange: (String) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    var hex by remember(value) { mutableStateOf(value) }
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { Text(title, color = Ink, modifier = Modifier.weight(1f)); TextButton(onClick = { editing = true }) { Box(Modifier.size(24.dp).background(Color(android.graphics.Color.parseColor(value)), CircleShape)); Spacer(Modifier.width(8.dp)); Text(value) } }
    if (editing) AlertDialog(onDismissRequest = { editing = false }, title = { Text(title) }, text = {
        Column {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { listOf("#423447", "#50335F", "#765579", "#A57C96").forEach { color -> Box(Modifier.size(48.dp).background(Color(android.graphics.Color.parseColor(color)), CircleShape).clickable { hex = color }) } }
            OutlinedTextField(value = hex, onValueChange = { hex = it.take(7) }, label = { Text("颜色 #RRGGBB") }, singleLine = true, modifier = Modifier.padding(top = 16.dp))
        }
    }, confirmButton = { TextButton(enabled = hex.matches(Regex("#[0-9a-fA-F]{6}")), onClick = { onChange(hex); editing = false }) { Text("使用颜色") } }, dismissButton = { TextButton(onClick = { editing = false }) { Text("取消") } })
}
