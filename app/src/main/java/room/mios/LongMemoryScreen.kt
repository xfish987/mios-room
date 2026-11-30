package room.mios

import kotlinx.coroutines.launch
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private val memoryKinds = linkedMapOf("overview" to "概览", "favorite" to "收藏", "sheet" to "记忆表", "table" to "总结表", "chapter" to "章节", "summary" to "片段", "event" to "事件", "fact" to "事实与说法", "raw" to "归档原文", "manual" to "手动", "recall" to "本次召回", "jobs" to "任务")
private fun sheetFor(memory: Memory): String = when (memory.kind) {
    "event" -> "剧情"
    "fact" -> when (memory.factType) { "event" -> "剧情"; "state" -> "状态"; "promise" -> "约定"; "statement" -> "人物说法"; else -> "事实" }
    else -> memory.factType.ifBlank { "手动" }
}
private fun memoryKind(kind: String) = memoryKinds[kind] ?: kind
private fun taskStatus(status: String) = mapOf("pending" to "等待整理", "running" to "正在整理", "complete" to "已完成", "error" to "等待重试", "stale" to "来源已失效", "interrupted" to "已中断", "failed" to "失败", "stopped" to "已停止")[status] ?: status

@Composable fun LongMemoryScreen(story: Story, data: AppData, config: Settings, vm: MioViewModel, onClose: () -> Unit, onJump: (String) -> Unit, initialTab: String = "overview") {
    var tab by rememberSaveable(story.id) { mutableStateOf(initialTab) }
    var sheetName by rememberSaveable(story.id) { mutableStateOf("") }
    var query by rememberSaveable(story.id) { mutableStateOf("") }
    var showInvalid by rememberSaveable(story.id) { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Memory?>(null) }
    var source by remember { mutableStateOf<Memory?>(null) }
    var model by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<MemorySegment?>(null) }
    var picking by remember { mutableStateOf(false) }
    var renamingArchive by remember { mutableStateOf(false) }
    var archiveName by remember { mutableStateOf("") }
    var merging by remember { mutableStateOf(false) }
    var deletingArchive by remember { mutableStateOf(false) }
    val busy by vm.memoryBusy.collectAsStateWithLifecycle()
    val jobStory by vm.memoryJobStory.collectAsStateWithLifecycle()
    val running by vm.runningStory.collectAsStateWithLifecycle()
    val notice by vm.notice.collectAsStateWithLifecycle()
    val enabled = story.memoryEnabled ?: config.memoryEnabled
    val archiveId = archiveId(story)
    val archives = data.characterArchives(story)
    val archive = archives.firstOrNull { it.id == archiveId }
    val segments = data.characterSegments(story).sortedBy { it.ordinal }
    val memories = data.characterMemories(story)
    val allowedHitIds = memories.mapTo(hashSetOf()) { it.id }
    val runs = data.memoryRuns.filter { it.storyId == story.id }.map { run -> run.copy(recall = run.recall.filter { it.id in allowedHitIds }) }.sortedByDescending { it.created }
    val archived = segments.filter { it.status != "stale" }.flatMap { it.sources }.distinctBy { it.id }.size
    val summarized = segments.filter { it.status == "complete" }.flatMap { it.sources }.distinctBy { it.id }.size
    val queued = segments.count { it.status == "pending" || it.status == "running" }
    val failed = segments.count { it.status == "error" || (it.status == "pending" && it.attempts >= 5) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        RoomBackdrop { Box(Modifier.fillMaxSize().systemBarsPadding()) {
            Page(MEMORY_PLUGIN_NAME, story.title, onClose, actions = { IconButton(onClick = { model = true }) { Glyph("settings", "记忆模型设置") } }) {
                item {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        memoryKinds.forEach { (key, name) -> FilterChip(selected = tab == key, onClick = { tab = key }, label = { Text(name) }) }
                    }
                    if (notice.isNotBlank()) Text(notice, color = Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp))
                }
                if (tab == "overview") {
                    item {
                        Surface(color = Color(0x99FFF9FF), shape = RoundedCornerShape(20.dp)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(if (enabled) "当前存档：${archive?.name ?: "未命名存档"}" else "长期记忆未启用", color = Ink, fontFamily = RoomSerif, fontSize = 18.sp)
                                Text("本角色共 ${archives.size} 个存档 · ${memories.size} 条记忆 · 同一角色的会话可共用存档", color = Muted, fontSize = 12.sp)
                                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { vm.enableMemory(story.id) }, enabled = !enabled) { Text("启动记忆") }
                                    OutlinedButton(onClick = { picking = true }, enabled = archives.isNotEmpty()) { Text("选择存档") }
                                    OutlinedButton(onClick = { archive?.let { archiveName = it.name; renamingArchive = true } }, enabled = archive != null) { Text("重命名") }
                                    OutlinedButton(onClick = { vm.setStoryMemory(story.id, false) }, enabled = enabled) { Text("关闭") }
                                    OutlinedButton(onClick = { merging = true }, enabled = archive != null && archives.size > 1) { Text("合并") }
                                    OutlinedButton(onClick = { deletingArchive = true }, enabled = archive != null) { Text("删除") }
                                }
                            }
                        }
                    }
                    item { ToggleRow("自动整理较早对话", config.memoryAutoOrganize) { vm.saveSettings(config.copy(memoryAutoOrganize = it), null, null) }; Note("开启后，进入会话时仅在本机归档，回复完成后可自动整理较早的对话；总结与向量保存在本机，只有整理和补齐向量时才调用 API。") }
                    item {
                        Surface(color = Color(0x99FFF9FF), shape = RoundedCornerShape(20.dp)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("已归档 $archived / ${story.messages.size} 条原文", color = Ink)
                                Text("已总结 $summarized 条 · $queued 个待处理任务 · $failed 个待重试", color = Muted, fontSize = 13.sp)
                                Text("距下次自动归档还差约 ${(config.memoryChunkChars - story.messages.dropLast(6).filter { it.status == "complete" && it.text.isNotBlank() }.sumOf { it.text.length }).coerceAtLeast(0)} 字符", color = Muted, fontSize = 12.sp)
                                Text("当前模型空间：${memories.count { it.valid && !it.disabled && it.vector.isNotEmpty() && it.fingerprint == config.fingerprint() && it.vectorHash == LongMemory.contentHash(it) }} 条向量", color = Muted, fontSize = 13.sp)
                                LinearProgressIndicator(progress = { if (story.messages.isEmpty()) 0f else summarized.toFloat() / story.messages.size }, modifier = Modifier.fillMaxWidth().height(2.dp), color = Mauve, trackColor = Lilac)
                            }
                        }
                    }
                    item {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { vm.archiveMemory(story.id) }, enabled = !busy, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("仅本地归档") }
                            OutlinedButton(onClick = { vm.organizeMemory(story.id) }, enabled = enabled && !busy && running == null, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("归档并整理 · AI") }
                        }
                        if (busy) {
                            Text(if (jobStory == story.id) "正在整理这段故事…" else "另一段故事正在整理…", color = Muted, fontSize = 13.sp)
                            if (jobStory == story.id) TextButton(onClick = vm::pauseMemory) { Text("暂停整理") }
                        }
                        if (failed > 0) TextButton(onClick = { vm.organizeMemory(story.id, retry = true) }, enabled = enabled && !busy && running == null) { Text("重试失败任务") }
                        TextButton(onClick = { vm.indexMemories(story.id) }, enabled = enabled && !busy && running == null && memories.any { it.valid && !it.disabled }) { Text("补齐向量 · 调用 API") }
                        Note("原文先保留在本机，整理失败可以重试。某段总结失败时先跳过它，继续整理后面的片段，失败的那段稍后重试。最近 6 条留作当前上下文；总结、事实与章节均关联原文，编辑来源后会失效。启动时不自动调用 API，待处理任务在明确整理或后续发送时继续。")
                    }
                    item { OutlinedButton(onClick = { editing = Memory(storyId = story.id, content = "") }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Glyph("plus"); Spacer(Modifier.width(8.dp)); Text("新增手动记忆") } }
                }
                if (tab == "sheet") {
                    item {
                        Note("表格和长期记忆共用这个存档。整理生成的事实和事件会出现在这里；手动条目也参与同一次召回。")
                        val names = memories.filter { it.kind in setOf("fact", "event", "manual") }.map(::sheetFor).distinct().sorted()
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (listOf("") + names).forEach { name -> FilterChip(sheetName == name, { sheetName = name }, label = { Text(name.ifBlank { "全部" }) }) }
                        }
                        OutlinedButton(onClick = { editing = Memory(storyId = story.id, content = "", title = "", factType = sheetName.ifBlank { "人物" }) }, enabled = enabled) { Text("新增表格行") }
                    }
                }
                if (tab == "table") {
                    if (segments.isEmpty()) item { Note("还没有总结。启用长期记忆并归档后，较早的对话会在这里按段列出。") }
                    items(segments.sortedBy { it.ordinal }, key = { "segment-" + it.id }) { segment ->
                        val ids = segment.sources.map { it.id }.toSet()
                        val summaries = memories.filter { it.kind == "summary" && it.sourceIds.any { id -> id in ids } }
                        val facts = memories.filter { it.kind == "fact" && it.sourceIds.any { id -> id in ids } }
                        Surface(color = Color(0x99FFF9FF), shape = RoundedCornerShape(20.dp)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("第 ${segment.ordinal} 段 · ${taskStatus(segment.status)}", color = Ink, modifier = Modifier.weight(1f), fontSize = 15.sp)
                                    Text("${segment.sources.size} 条来源", color = Muted, fontSize = 12.sp)
                                }
                                Text(summaries.firstOrNull()?.title ?: "（尚未生成摘要）", fontFamily = RoomSerif, fontSize = 17.sp, color = Ink)
                                Text("${summaries.size} 条摘要 · ${facts.size} 条事实 · ${segment.rawText.length} 字符原文", color = Muted, fontSize = 12.sp)
                                if (segment.error.isNotBlank()) Text(segment.error, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                                Row {
                                    TextButton(onClick = { viewing = segment }, enabled = summaries.isNotEmpty() || facts.isNotEmpty()) { Text("查看总结") }
                                    TextButton(onClick = { source = Memory(storyId = story.id, content = segment.rawText, title = "任务原文", sourceIds = segment.sources.map { it.id }, sources = segment.sources) }) { Text("原文") }
                                }
                            }
                        }
                    }
                }
                if (tab !in setOf("recall", "jobs")) {
                    item { Field("搜索记忆", query, { query = it }); if (tab != "favorite") ToggleRow("显示失效记录", showInvalid) { showInvalid = it } }
                    val filtered = memories.filter { (tab == "favorite" || showInvalid || it.valid) && (if (tab == "sheet") it.kind in setOf("fact", "event", "manual") && (sheetName.isBlank() || sheetName == sheetFor(it)) else if (tab == "overview") it.kind in setOf("summary", "manual") else it.kind == tab) && (query.isBlank() || (it.title + it.content + it.subject + it.predicate).contains(query, true)) }
                    if (filtered.isEmpty()) item { if (tab == "favorite") Note("长按消息可收藏整段，也可拖动选区收藏摘录。") else Note("这里还没有对应的记忆。可以先归档原文，再整理较早的故事；也可以长按正文存为手动记忆。") }
                    items(filtered.sortedByDescending { it.created }, key = { it.id }) { memory ->
                        Surface(color = if (memory.valid) Color(0x99FFF9FF) else Lilac.copy(alpha = .4f), shape = RoundedCornerShape(20.dp)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("${memoryKind(memory.kind)}${if (memory.pinned) " · 置顶" else ""}${if (memory.manual) " · 已修订" else ""}${if (!memory.valid) " · 来源失效" else if (memory.disabled) " · 已停用" else ""}", color = Muted, fontSize = 12.sp)
                                Text(if (tab == "sheet" && memory.kind == "manual") "${memory.factType.ifBlank { "手动" }} · ${memory.title}" else memory.title, fontFamily = RoomSerif, color = Ink, fontSize = 18.sp)
                                var expanded by rememberSaveable(memory.id) { mutableStateOf(false) }
                                Text(memory.content, fontFamily = RoomSerif, color = Ink, fontSize = 15.sp, lineHeight = 25.sp, maxLines = if (expanded) Int.MAX_VALUE else 5, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                if (memory.content.length > 160) TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "收起正文" else "展开正文") }
                                if (memory.kind == "favorite") {
                                    FavoriteActions(memory.content) { vm.deleteMemory(memory.id) }
                                }
                                if (memory.kind == "fact") {
                                    Text("${mapOf("event" to "已发生事件", "statement" to "人物说法", "promise" to "约定", "state" to "当时状态")[memory.factType] ?: "事实记录"} · ${if (memory.verifiedEvidence) "逐字证据已核对" else "用户记录"}", color = Mauve, fontSize = 12.sp)
                                    Text("“${memory.evidence}”", color = Muted, fontSize = 13.sp, lineHeight = 22.sp)
                                }
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    TextButton(onClick = { source = memory }, enabled = memory.sourceIds.isNotEmpty()) { Text("来源") }
                                    TextButton(onClick = { vm.saveMemory(memory.copy(pinned = !memory.pinned)) }, enabled = memory.valid) { Text(if (memory.pinned) "取消置顶" else "置顶") }
                                    TextButton(onClick = { vm.saveMemory(memory.copy(disabled = !memory.disabled)) }, enabled = memory.valid) { Text(if (memory.disabled) "启用" else "停用") }
                                    if (memory.kind != "favorite") IconButton(onClick = { editing = memory }, enabled = memory.valid) { Glyph("edit", "编辑记忆") }
                                }
                            }
                        }
                    }
                }
                if (tab == "jobs") {
                    if (segments.isEmpty()) item { Note("还没有归档任务。归档原文后，任务会保存在本机，失败或中断可以继续。") }
                    items(segments, key = { it.id }) { segment ->
                        Surface(color = Color(0x99FFF9FF), shape = RoundedCornerShape(20.dp)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("对话 ${segment.ordinal} 起 · ${taskStatus(segment.status)}", color = Ink)
                                Text("${segment.sources.size} 条来源 · ${segment.rawText.length} 字符 · 已尝试 ${segment.attempts} 次", fontSize = 12.sp, color = Muted)
                                if (segment.rejectedFacts > 0) Text("${segment.rejectedFacts} 条事实未通过逐字证据校验，未纳入召回", color = Muted, fontSize = 12.sp)
                                if (segment.error.isNotBlank()) Text(segment.error, color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                                TextButton(onClick = { source = Memory(storyId = story.id, content = segment.rawText, title = "任务原文", sourceIds = segment.sources.map { it.id }, sources = segment.sources) }) { Text("查看来源") }
                            }
                        }
                    }
                }
                if (tab == "recall") {
                    if (runs.isEmpty()) item { Note("发送消息后，这里会显示本次召回和耗时；未启用记忆时也会如实记录关闭状态。") }
                    items(runs.take(20), key = { it.id }) { run ->
                        var expanded by rememberSaveable(run.id) { mutableStateOf(false) }
                        Surface(color = Color(0x99FFF9FF), shape = RoundedCornerShape(20.dp)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("${mapOf("off" to "记忆关闭", "preparing" to "准备中", "keyword" to "本地关键词", "hybrid" to "关键词＋向量", "hybrid-cache" to "混合召回 · 查询缓存", "keyword-timeout" to "向量超时 · 关键词回退", "keyword-unavailable" to "记忆暂不可用 · 当前上下文")[run.mode] ?: run.mode} · ${taskStatus(run.status)}", color = Ink)
                                Text("召回 ${run.recall.size} 条 · 记忆预算 ${run.memoryTokens} · 提示词 ${run.promptChars} 字符", color = Muted, fontSize = 12.sp)
                                Text("检索 ${run.retrievalMs} ms · 首字 ${run.firstTokenMs?.let { "$it ms" } ?: "—"} · 总计 ${run.totalMs} ms", color = Muted, fontSize = 12.sp)
                                TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "收起召回条目" else "查看召回条目") }
                                if (expanded) run.recall.forEach { hit ->
                                    HorizontalDivider(color = Lilac)
                                    Text("${memoryKind(hit.kind)} · ${hit.title}", color = Ink)
                                    Text(hit.content, fontSize = 13.sp, lineHeight = 22.sp, color = Muted)
                                    TextButton(onClick = { source = data.memories.find { it.id == hit.id } ?: Memory(id = hit.id, storyId = story.id, title = hit.title, content = hit.content, sourceIds = hit.sourceIds) }) { Text("查看原文来源") }
                                }
                            }
                        }
                    }
                }
            }
        } }
        BackHandler(onBack = onClose)
    }
    editing?.let { memory ->
        var value by remember(memory.id) { mutableStateOf(memory) }
        EditorShell("编辑记忆", value != memory, { editing = null }, { vm.saveMemory(value); editing = null }, value.content.isNotBlank()) {
            if (tab == "sheet" && value.kind == "manual") {
                val scope = rememberCoroutineScope()
                var busyFill by remember { mutableStateOf(false) }
                var fillError by remember { mutableStateOf("") }
                Field("表名（如人物、关系、剧情）", value.factType, { value = value.copy(factType = it.take(30)) })
                OutlinedButton(enabled = enabled && !busyFill && value.title.isNotBlank(), onClick = {
                    busyFill = true
                    fillError = ""
                    scope.launch {
                        try { val draft = vm.suggestMemoryFact(story, value.factType, value.title); value = value.copy(content = draft) }
                        catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (e: Exception) { fillError = e.message ?: "填表失败" }
                        finally { busyFill = false }
                    }
                }) { Text(if (busyFill) "正在整理…" else "用近期对话生成草稿 · AI") }
                if (fillError.isNotBlank()) Note(fillError)
            }
            Field("记忆标题", value.title, { value = value.copy(title = it.take(120)) })
            Field("记忆正文", value.content, { value = value.copy(content = it.take(20000)) }, 8)
            ToggleRow("置顶", value.pinned) { value = value.copy(pinned = it) }
            ToggleRow("参与召回", !value.disabled) { value = value.copy(disabled = !it) }
            Note("正文或标题修订后会清除这条记录的旧向量；修订片段总结时，相关章节也会重建。")
            if (data.memories.any { it.id == memory.id } && memory.kind == "manual") TextButton(onClick = { vm.deleteMemory(memory.id); editing = null }) { Text("删除手动记忆", color = MaterialTheme.colorScheme.error) }
        }
    }
    source?.let { memory -> MemorySourcePanel(data.stories.filter { it.characterId == story.characterId }, story.id, memory, { source = null }, { id -> source = null; onJump(id) }) }
    viewing?.let { segment ->
        val ids = segment.sources.map { it.id }.toSet()
        val summaries = memories.filter { it.kind == "summary" && it.sourceIds.any { id -> id in ids } }
        val facts = memories.filter { it.kind == "fact" && it.sourceIds.any { id -> id in ids } }
        AlertDialog(onDismissRequest = { viewing = null }, title = { Text("第 ${segment.ordinal} 段总结") }, text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                summaries.forEach { Text(it.title, fontFamily = RoomSerif, fontSize = 16.sp); Text(it.content, fontSize = 13.sp, lineHeight = 21.sp) }
                if (facts.isNotEmpty()) { Text("事实与说法", color = Mauve, fontSize = 13.sp); facts.take(6).forEach { Text("· " + it.content.take(120), fontSize = 12.sp, lineHeight = 20.sp) } }
            }
        }, confirmButton = { TextButton(onClick = { viewing = null }) { Text("关闭") } })
    }
    if (picking) AlertDialog(onDismissRequest = { picking = false }, title = { Text("选择记忆存档") }, text = {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (archives.isEmpty()) Text("还没有存档。点「启动记忆」会新建第一个存档。", color = Muted)
            archives.forEach { item ->
                val count = data.archiveMemories(item.id).size
                Row(Modifier.fillMaxWidth().clickable { vm.activateArchive(story.id, item.id); picking = false }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = item.id == archiveId, onClick = { vm.activateArchive(story.id, item.id); picking = false })
                    Column(Modifier.weight(1f)) { Text(item.name, color = Ink); Text("$count 条记忆", color = Muted, fontSize = 12.sp) }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = { picking = false }) { Text("关闭") } }, dismissButton = { TextButton(onClick = { vm.enableMemory(story.id, newArchive = true); picking = false }) { Text("新建存档") } })
    if (merging) AlertDialog(onDismissRequest = { merging = false }, title = { Text("合并到其他存档") }, text = {
        Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("当前存档「${archive?.name ?: ""}」的记忆会并入所选存档，重复内容会去重。", color = Muted, fontSize = 12.sp)
            archives.filter { it.id != archive?.id }.forEach { item ->
                Row(Modifier.fillMaxWidth().clickable { archive?.let { vm.mergeArchives(it.id, item.id); merging = false } }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(item.name, modifier = Modifier.weight(1f), color = Ink)
                    Text("${data.archiveMemories(item.id).size} 条", color = Muted, fontSize = 12.sp)
                }
            }
        }
    }, confirmButton = { TextButton(onClick = { merging = false }) { Text("取消") } })
    if (deletingArchive) AlertDialog(onDismissRequest = { deletingArchive = false }, title = { Text("删除这个存档？") }, text = { Text("「${archive?.name ?: ""}」里的 ${memories.size} 条记忆与归档原文都会删除，绑定它的会话会关闭长期记忆。角色卡与聊天记录不受影响。") }, confirmButton = { TextButton(onClick = { archive?.let { vm.deleteArchive(story.id, it.id) }; deletingArchive = false }) { Text("删除", color = MaterialTheme.colorScheme.error) } }, dismissButton = { TextButton(onClick = { deletingArchive = false }) { Text("取消") } })
    if (renamingArchive) AlertDialog(onDismissRequest = { renamingArchive = false }, title = { Text("重命名存档") }, text = {
        OutlinedTextField(value = archiveName, onValueChange = { archiveName = it.take(40) }, singleLine = true, label = { Text("存档名称") })
    }, confirmButton = { TextButton(onClick = { archive?.let { vm.renameArchive(story.id, it.id, archiveName) }; renamingArchive = false }, enabled = archiveName.isNotBlank()) { Text("保存") } }, dismissButton = { TextButton(onClick = { renamingArchive = false }) { Text("取消") } })
    if (model) LongMemoryModelEditor(config, vm) { model = false }
}

@Composable private fun MemorySourcePanel(stories: List<Story>, currentId: String, memory: Memory, onClose: () -> Unit, onJump: (String) -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        RoomBackdrop { Box(Modifier.fillMaxSize().systemBarsPadding()) {
            Page("来源原文", memory.title, onClose) {
                items(memory.sourceIds.distinct(), key = { it }) { id ->
                    val origin = stories.firstOrNull { s -> s.messages.any { it.id == id } }
                    val message = origin?.messages?.find { it.id == id }
                    val snapshot = memory.sources.find { it.id == id }
                    Surface(color = Color(0x99FFF9FF), shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("历史消息 ${snapshot?.sequence ?: "—"} · ${when { message == null -> "原文已删除"; snapshot == null -> "未附带来源指纹"; LongMemory.source(message).hash == snapshot.hash -> "来源一致"; else -> "来源已更改，旧记忆失效" }}", color = Muted, fontSize = 12.sp)
                            if (message != null) {
                                val text: AnnotatedString = buildAnnotatedString { append(message.text); if (memory.evidence.isNotBlank()) { val start = message.text.indexOf(memory.evidence); if (start >= 0) addStyle(SpanStyle(color = Mauve, background = Lilac), start, start + memory.evidence.length) } }
                                Text(text, fontFamily = RoomSerif, color = Ink, fontSize = 16.sp, lineHeight = 28.sp)
                                if (origin?.id == currentId) TextButton(onClick = { onJump(id) }) { Text("跳转到这一页"); Glyph("next") }
                                else Text("来源会话：${origin?.title.orEmpty()}", color = Muted)
                            } else Text("这条来源已删除，不再参与后续召回。", color = Muted)
                        }
                    }
                }
            }
        } }
        BackHandler(onBack = onClose)
    }
}
