package room.mios

import android.content.Context

const val BUNDLED_RONG_ID = "rong-rhea-v8"
const val JINJIANG_STYLE_ID = "mio-jinjiang-style-v1"
const val CLASSICAL_STYLE_ID = "mio-classical-style-v1"
const val RONG_STYLE_ID = "eni-v7-main-style-20260724"
const val NOVEL_MODE_ID = "mio-novel-mode-v1"
const val SCENE_INFO_ID = "43f8a625-93e6-46c0-9c20-b635c57e3b19"
const val CHAT_PRESET_ID = "mio-chat-v1"
private val CHAT_MAIN_PREFIXES = listOf("你把 {{char}} 当作正在和你发消息的人", "你就是 {{char}} 本人", "你就是 {{char}}，正在用手机")

fun Context.bundledRongPreset(): Preset = assets.open("presets/rong-rhea-v8.json").bufferedReader().use {
    TavernPresets.read(it.readText(), "RONG × Rhea｜緋墨書房 V8-1").copy(id = BUNDLED_RONG_ID)
}

fun Context.bundledChatPreset(): Preset = assets.open("presets/mio-chat.json").bufferedReader().use {
    TavernPresets.read(it.readText(), "细语 · 聊天模式").copy(id = CHAT_PRESET_ID)
}

/** Additive preset update: retain edited entries, chat history and unrelated imported presets. */
fun AppData.withCurrentBundledPreset(bundled: Preset, chat: Preset? = null): AppData {
    if (bundledPresetVersion >= 18) return this
    val current = presets.firstOrNull { it.id == BUNDLED_RONG_ID }
    val merged = when {
        current == null -> bundled
        else -> {
            var preset = if (current.entries.any { it.id == CLASSICAL_STYLE_ID }) current else {
                val entries = current.entries.toMutableList()
                val anchor = entries.indexOfFirst { it.id == RONG_STYLE_ID }
                val classical = bundled.entries.first { it.id == CLASSICAL_STYLE_ID }.let { entry ->
                    entry.copy(group = entries.getOrNull(anchor)?.group?.ifBlank { entry.group } ?: entry.group)
                }
                entries.add(if (anchor < 0) entries.size else anchor + 1, classical)
                current.copy(entries = entries)
            }
            // New bundled entries (and the scene-info option flag) are added without touching user edits.
            val entries = preset.entries.toMutableList()
            val scene = entries.indexOfFirst { it.id == SCENE_INFO_ID }
            val bundledScene = bundled.entries.firstOrNull { it.id == SCENE_INFO_ID }
            if (scene >= 0 && bundledScene != null && entries[scene].content == bundledScene.content) {
                entries[scene] = entries[scene].copy(optionName = "时间地点", group = "固定设定")
            }
            bundled.entries.forEach { addition ->
                if (entries.none { it.id == addition.id }) {
                    val successor = bundled.entries.dropWhile { it.id != addition.id }.drop(1).firstOrNull { item -> entries.any { it.id == item.id } }
                    val at = successor?.let { item -> entries.indexOfFirst { it.id == item.id } } ?: entries.size
                    entries.add(at, addition)
                }
            }
            // Our own style entries are refreshed in place, so the classical/jinjiang wording reaches existing installs.
            listOf(CLASSICAL_STYLE_ID, JINJIANG_STYLE_ID).forEach { id ->
                val bundledEntry = bundled.entries.firstOrNull { it.id == id } ?: return@forEach
                val at = entries.indexOfFirst { it.id == id }
                if (at >= 0) entries[at] = bundledEntry
                else entries.add(entries.indexOfFirst { it.id == CLASSICAL_STYLE_ID }.let { if (it < 0) entries.size else it + 1 }, bundledEntry)
            }
            val regexes = preset.regexScripts.toMutableList()
            bundled.regexScripts.forEach { addition -> if (regexes.none { it.str("id") == addition.str("id") }) regexes.add(addition) }
            preset = preset.copy(entries = entries, regexScripts = regexes)
            preset
        }
    }
    val hasChat = chat != null || presets.any { it.id == CHAT_PRESET_ID }
    val locked = stories.map { story -> if (story.mode == "chat" && hasChat && story.presetId != CHAT_PRESET_ID) story.copy(presetId = CHAT_PRESET_ID) else story }
    val retained = presets.filterNot { it.id == "gentle" }.map { if (it.id == BUNDLED_RONG_ID) merged else it }
    var next = if (retained.none { it.id == BUNDLED_RONG_ID }) retained + merged else retained
    if (chat != null) {
        val index = next.indexOfFirst { it.id == chat.id }
        if (index < 0) next = next + chat
        else {
            // Refresh our own previous chat preset; a user-edited one keeps its main entry and is left alone.
            val main = next[index].entries.firstOrNull { it.id == "main" }
            if (main != null && CHAT_MAIN_PREFIXES.any { main.content.contains(it) }) {
                next = next.toMutableList().also { it[index] = chat }
            }
        }
    }
    return copy(
        presets = next,
        stories = locked.map { story -> story.copy(presetId = if (story.presetId == "gentle") BUNDLED_RONG_ID else story.presetId, options = story.options - "gentle") },
        bundledPresetVersion = 18
    )
}













