package room.mios

import android.content.Context
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import java.io.File
import java.security.MessageDigest

internal val paintRevision = mutableLongStateOf(0L)

internal fun paintHash(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

internal fun Context.paintFile(storyId: String?, message: Message?): File {
    val id = if (message == null) "studio" else paintHash("$storyId/${message.id}/${message.text}")
    return File(noBackupFilesDir, "paintbox/$id.png")
}


@Composable internal fun PaintboxScreen(story: Story?, vm: MioViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("paintbox", Context.MODE_PRIVATE) }
    val messages = remember(story?.messages) { story?.messages.orEmpty().filter { it.role == "assistant" && it.text.isNotBlank() && it.status != "running" }.reversed() }
    var messageId by remember { mutableStateOf(messages.firstOrNull()?.id) }
    val message = messages.firstOrNull { it.id == messageId }
    val base = remember(message, story?.id) { context.paintFile(story?.id, message) }
    val lines = remember(message) { message?.let { PaintAlbum.lines(it.text) }.orEmpty() }
    var selected by remember(base) { mutableStateOf(emptySet<Int>()) }
    var picker by remember { mutableStateOf("") }
    var page by remember { mutableStateOf("配图") }
    var setup by remember { mutableStateOf(false) }
    var provider by remember { mutableStateOf(PaintProvider.entries.firstOrNull { it.name == prefs.getString("provider", "") } ?: PaintProvider.GPT) }
    var endpoint by remember(provider) { mutableStateOf(prefs.getString("$provider-url", null) ?: provider.endpoint) }
    var model by remember(provider) { mutableStateOf(prefs.getString("$provider-model", null) ?: provider.model) }
    var key by remember(provider, endpoint) { mutableStateOf("") }
    var prompt by remember(base) { mutableStateOf("") }
    var negative by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var all by remember { mutableStateOf(story == null) }
    val scope = rememberCoroutineScope()
    val tasks by vm.drawings.tasks.collectAsState()
    val revision = paintRevision.longValue
    val history by produceState<List<Pair<File, PaintFrame>>>(emptyList(), base, all, revision, page) {
        if (page == "图库") value = withContext(Dispatchers.IO) {
            val bases = if (all) base.parentFile?.listFiles().orEmpty().mapNotNull {
                when { it.isDirectory -> File(base.parentFile, "${it.name}.png"); it.extension == "png" -> it; else -> null }
            }.distinct() else listOf(base)
            bases.flatMap { origin -> PaintAlbum.history(origin).map { origin to it } }.sortedByDescending { it.second.file.lastModified() }
        }
    }
    var preview by remember { mutableStateOf<File?>(null) }
    fun back() {
        when {
            setup -> {
                setup = false
                key = ""
                provider = PaintProvider.entries.firstOrNull { it.name == prefs.getString("provider", "") } ?: PaintProvider.GPT
                endpoint = prefs.getString("$provider-url", null) ?: provider.endpoint
                model = prefs.getString("$provider-model", null) ?: provider.model
                status = ""
            }
            page != "配图" -> page = "配图"
            else -> onBack()
        }
    }
    BackHandler { back() }

    preview?.let { file ->
        val bitmap by produceState<android.graphics.Bitmap?>(null, file) {
            value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path) }
        }
        androidx.compose.ui.window.Dialog(onDismissRequest = { preview = null }) {
            Surface(shape = MaterialTheme.shapes.large) {
                Column {
                    bitmap?.let { Image(it.asImageBitmap(), "插图大图", Modifier.fillMaxWidth().weight(1f, fill = false)) }
                    TextButton({ preview = null }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("关闭大图") }
                }
            }
        }
    }
    if (picker.isNotBlank()) {
        val choosingLines = picker == "行"
        var draft by remember(picker) { mutableStateOf(selected) }
        AlertDialog(onDismissRequest = { picker = "" }, title = { Text(if (choosingLines) "在哪些行后插图？" else "选择回复") },
            text = { LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                if (choosingLines) items(lines.entries.toList(), key = { it.key }) { (number, text) ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { draft = if (number in draft) draft - number else draft + number }.padding(vertical = 8.dp)) {
                        Checkbox(number in draft, null)
                        Text("第 ${number} 行  $text", Modifier.padding(start = 10.dp), maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                } else items(messages, key = { it.id }) { candidate ->
                    Text(candidate.text, Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { messageId = candidate.id; picker = "" }.padding(8.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            } }, confirmButton = { if (choosingLines) TextButton({ selected = draft; picker = "" }) { Text("确定（${draft.size}）") } },
            dismissButton = { TextButton({ picker = "" }) { Text("返回") } })
    }

    Page(if (setup) "绘图服务" else "魔女画匣", onBack = { back() }) {
        if (setup) {
            item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaintProvider.entries.forEach { choice -> FilterChip(provider == choice, { provider = choice }, { Text(choice.title) }) }
            } }
            item { Field("图像接口", endpoint, { endpoint = it }) }
            item { Field("图像模型", model, { model = it }) }
            item { Field("API Key", key, { key = it }, secret = true, hint = "已保存的接口可留空") }
            item { Button(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        val url = Paintbox.address(provider, endpoint)
                        val name = "paintbox_" + paintHash("$provider/$url")
                        require(model.isNotBlank() && (key.isNotBlank() || vm.paintKey(name).isNotBlank()))
                        if (key.isNotBlank()) vm.savePaintKey(name, key.trim())
                        prefs.edit().putString("provider", provider.name).putString("$provider-url", url.toString()).putString("$provider-model", model.trim()).apply()
                        key = ""; status = ""; setup = false
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { status = "请检查 HTTPS 接口地址、模型和密钥" }
                    finally { busy = false }
                }
            }) { Text("保存服务") } }
        } else {
            item { Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (tab in listOf("配图", "队列", "图库")) {
                    val waiting = tasks.count { it.state == "等待中" || it.state == "绘制中" }
                    FilterChip(page == tab, { page = tab; status = "" }, { Text(if (tab == "队列" && waiting > 0) "队列 $waiting" else tab) }, modifier = Modifier.heightIn(min = 48.dp))
                }
            } }
            when (page) {
                "配图" -> {
                    if (message != null) {
                        item { Text(message.text.trim(), maxLines = 3, overflow = TextOverflow.Ellipsis) }
                        item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton({ picker = "行" }, enabled = lines.isNotEmpty()) { Text(if (selected.isEmpty()) "选行配图" else "已选 ${selected.size} 行") }
                            if (messages.size > 1) TextButton({ picker = "回复" }) { Text("换一条回复") }
                        } }
                    }
                    item { Field("画面描述", prompt, { prompt = it }, lines = 2, hint = if (selected.isNotEmpty()) "选中行的原文将分别用于绘图，可补充画风或构图" else if (message != null) "留空使用本条回复，图片放在文末" else "描述你想画的场景") }
                    if (provider == PaintProvider.NAI) item { Field("反向提示词", negative, { negative = it }) }
                    item { TextButton(enabled = !busy && (message != null || prompt.isNotBlank()), onClick = {
                        val scene = listOf(selected.sorted().mapNotNull(lines::get).joinToString("\n").ifBlank { message?.text.orEmpty() }, prompt).filter(String::isNotBlank).joinToString("\n")
                        busy = true
                        scope.launch {
                            try { prompt = vm.paintPrompt(scene, provider); status = "" }
                            catch (e: CancellationException) { throw e }
                            catch (_: Exception) { status = "提炼失败，请检查聊天模型配置" }
                            finally { busy = false }
                        }
                    }) { Text(if (busy) "正在处理…" else "AI 提炼画面描述") } }
                    item { Button(enabled = !busy && (message != null || prompt.isNotBlank()), onClick = {
                        val configured = prefs.getString("provider", null)
                        if (configured == null) { setup = true; status = "首次绘图，请先保存服务"; return@Button }
                        val service = PaintProvider.valueOf(configured)
                        val url = Paintbox.address(service, prefs.getString("$service-url", null) ?: service.endpoint)
                        val savedModel = prefs.getString("$service-model", null) ?: service.model
                        val credential = "paintbox_" + paintHash("$service/$url")
                        val batch = selected.sorted().ifEmpty { listOf(0) }.map { number ->
                            val scene = if (number == 0) prompt.ifBlank { message?.text.orEmpty() } else listOf(lines.getValue(number), prompt).filter(String::isNotBlank).joinToString("\n")
                            DrawingTask(base, number, if (number > 0) "第 $number 行 · ${lines[number]?.take(24)}" else scene.take(32),
                                url, credential, Paintbox.payload(service, savedModel, scene, negative))
                        }
                        busy = true
                        scope.launch {
                            try {
                                if (vm.paintKey(credential).isBlank()) {
                                    setup = true; status = "本机未配置绘图密钥，请先填写并保存"
                                } else {
                                    vm.drawings.add(batch)
                                    page = "队列"; status = ""
                                }
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { status = "无法读取绘图配置，请重新设置"; setup = true }
                            finally { busy = false }
                        }
                    }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("生成 ${selected.size.coerceAtLeast(1)} 张插图") } }
                    item { TextButton({ setup = true; status = "" }) { Text("绘图服务设置") } }
                }
                "队列" -> {
                    if (tasks.isEmpty()) item { Text("还没有绘图任务") }
                    items(tasks, key = { it.id }) { task ->
                        Column {
                            Text(task.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Row { Text(task.state, Modifier.weight(1f).padding(vertical = 12.dp))
                                if (task.state == "等待中") TextButton({ vm.drawings.remove(task) }) { Text("取消") }
                                if (task.state == "已完成") TextButton({ all = true; page = "图库" }) { Text("去图库") }
                                if (task.state !in listOf("等待中","绘制中","已完成")) TextButton({
                                    vm.drawings.remove(task); vm.drawings.add(listOf(task.copy(id = newId(), state = "等待中")))
                                }) { Text("重试") }
                            }
                        }
                    }
                }
                "图库" -> {
                    if (message != null) item { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(!all, { all = false }, { Text("这条回复") }); FilterChip(all, { all = true }, { Text("全部图片") })
                    } }
                    if (history.isEmpty()) item { Text("生成的插图会保存在这里") }
                    items(history, key = { it.second.file.absolutePath }) { (origin, frame) ->
                        val thumb by produceState<android.graphics.Bitmap?>(null, frame.file) {
                            value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(frame.file.path, BitmapFactory.Options().apply { inSampleSize = 2 }) }
                        }
                        Column {
                            thumb?.let { Image(it.asImageBitmap(), "历史插图", Modifier.fillMaxWidth().heightIn(max = 320.dp).clickable { preview = frame.file }) }
                            Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(frame.file.lastModified())) + when {
                                origin.name == "studio.png" -> " · 试绘"; frame.line == 0 -> " · 文末"; else -> " · 第 ${frame.line} 行"
                            })
                            if (origin.name != "studio.png") TextButton({
                                scope.launch {
                                    try {
                                        withContext(Dispatchers.IO) { PaintAlbum.select(origin, frame) }
                                        paintRevision.longValue++; status = "已用于原回复"
                                    } catch (e: java.io.IOException) { status = "未能保存选图，请检查手机存储空间" }
                                }
                            }) { Text("在原位置使用这张") }
                        }
                    }
                }
            }
        }
        if (status.isNotBlank()) item { Text(status) }
    }
}
