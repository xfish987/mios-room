package room.mios

import android.content.Context

const val BUNDLED_RONG_ID = "rong-rhea-v8"
const val BUNDLED_MEOWSSIAH_ID = "meowssiah-2-1-7"
const val MEOWSSIAH_CHAT_ID = "meow-chat-format"
const val MEOWSSIAH_JINJIANG_ID = "meow-jinjiang-style"
const val JINJIANG_STYLE_ID = "mio-jinjiang-style-v1"
const val CLASSICAL_STYLE_ID = "mio-classical-style-v1"
const val RONG_STYLE_ID = "eni-v7-main-style-20260724"
const val NOVEL_MODE_ID = "mio-novel-mode-v1"
const val SCENE_INFO_ID = "43f8a625-93e6-46c0-9c20-b635c57e3b19"

/** The retired dedicated chat preset. Kept only so upgrades can remove it and migrate its sessions. */
const val LEGACY_CHAT_PRESET_ID = "mio-chat-v1"

fun Context.bundledRongPreset(): Preset = assets.open("presets/rong-rhea-v8.json").bufferedReader().use {
    TavernPresets.read(it.readText(), "RONG × Rhea｜緋墨書房 V8-1").copy(id = BUNDLED_RONG_ID)
}

fun Context.bundledMeowssiahPreset(): Preset = assets.open("presets/meowssiah-2.1.7.json").bufferedReader().use {
    TavernPresets.read(it.readText(), "小猫之神 · Meowssiah 2.1.7").copy(id = BUNDLED_MEOWSSIAH_ID)
}

/** Enable the bundled Meowssiah chat-format option only for that preset. */
fun Map<String, Map<String, Boolean>>.withChatMode(presetId: String): Map<String, Map<String, Boolean>> {
    if (presetId != BUNDLED_MEOWSSIAH_ID) return this
    val cleaned = this - LEGACY_CHAT_PRESET_ID - "gentle"
    val overrides = (cleaned[presetId] ?: emptyMap()) + (MEOWSSIAH_CHAT_ID to true)
    return cleaned + (presetId to overrides)
}

/** A reading session always carries an explicit off override for the chat-format option. */
fun Map<String, Map<String, Boolean>>.withoutChatMode(): Map<String, Map<String, Boolean>> {
    val cleaned = (this - LEGACY_CHAT_PRESET_ID - "gentle").toMutableMap()
    val overrides = (cleaned[BUNDLED_MEOWSSIAH_ID] ?: emptyMap()) + (MEOWSSIAH_CHAT_ID to false)
    cleaned[BUNDLED_MEOWSSIAH_ID] = overrides
    return cleaned
}

/** The preset a new chat session starts on, or null while the bundled preset is unavailable. */
fun AppData.chatStoryPresetId(): String? = presets.firstOrNull { it.id == BUNDLED_MEOWSSIAH_ID }?.id

/**
 * The reading-side preset for a new session. A chat session remembers the reading preset it was
 * opened from in [Story.bookPresetId]; a book session opened from a chat returns to that preset.
 */
fun AppData.bookStoryPresetId(template: Story?): String {
    val fallback = validDefaultPresetId() ?: presets.firstOrNull { it.id == BUNDLED_RONG_ID }?.id
        ?: presets.firstOrNull()?.id ?: BUNDLED_RONG_ID
    val candidate = template?.let { story ->
        if (story.mode != "chat") story.presetId else story.bookPresetId.ifBlank {
            if (story.presetId == BUNDLED_MEOWSSIAH_ID || story.presetId == LEGACY_CHAT_PRESET_ID) BUNDLED_RONG_ID else story.presetId
        }
    } ?: fallback
    return candidate.takeIf { id -> presets.any { it.id == id } } ?: fallback
}

/** Additive preset update: retain edited entries, chat history and unrelated imported presets. */
fun AppData.withCurrentBundledPreset(bundled: Preset, meowssiah: Preset? = null): AppData {
    if (bundledPresetVersion >= 19) return this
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

    // Upgrades from 0.4.x remove the dedicated chat preset and keep Meowssiah as the second built-in.
    var next = presets.filterNot { it.id == "gentle" || it.id == LEGACY_CHAT_PRESET_ID }.toMutableList()
    val rongAt = next.indexOfFirst { it.id == BUNDLED_RONG_ID }
    if (rongAt < 0) next.add(0, merged) else next[rongAt] = merged

    if (meowssiah != null) {
        val existing = next.indexOfFirst { it.id == meowssiah.id }
        if (existing >= 0) {
            next[existing] = mergeMeowssiah(next[existing], meowssiah)
        } else {
            val afterRong = next.indexOfFirst { it.id == BUNDLED_RONG_ID }
            next.add((afterRong + 1).coerceIn(0, next.size), meowssiah)
        }
    }

    val stories = stories.map { story ->
        when {
            story.mode == "chat" && meowssiah != null -> story.copy(
                presetId = meowssiah.id,
                bookPresetId = story.bookPresetId.ifBlank { BUNDLED_RONG_ID }.let { id ->
                    if (id == meowssiah.id || id == LEGACY_CHAT_PRESET_ID) BUNDLED_RONG_ID else id
                },
                options = story.options.withChatMode(meowssiah.id),
            )
            story.mode == "chat" -> story.copy(
                presetId = if (story.presetId == LEGACY_CHAT_PRESET_ID) BUNDLED_RONG_ID else story.presetId,
                options = story.options.withoutChatMode(),
            )
            else -> story.copy(
                presetId = when (story.presetId) {
                    LEGACY_CHAT_PRESET_ID -> story.bookPresetId.ifBlank { BUNDLED_RONG_ID }
                    "gentle" -> BUNDLED_RONG_ID
                    else -> story.presetId
                },
                options = story.options.withoutChatMode(),
            )
        }
    }
    return copy(presets = next, stories = stories, bundledPresetVersion = 19)
}

/** Add missing entries and refresh our two added options in place, preserving user edits elsewhere. */
private fun mergeMeowssiah(current: Preset, bundled: Preset): Preset {
    val entries = current.entries.toMutableList()
    bundled.entries.forEach { addition ->
        if (entries.none { it.id == addition.id }) {
            val successor = bundled.entries.dropWhile { it.id != addition.id }.drop(1).firstOrNull { item -> entries.any { it.id == item.id } }
            val at = successor?.let { item -> entries.indexOfFirst { it.id == item.id } } ?: entries.size
            entries.add(at, addition)
        }
    }
    listOf(MEOWSSIAH_CHAT_ID, MEOWSSIAH_JINJIANG_ID).forEach { id ->
        val addition = bundled.entries.firstOrNull { it.id == id } ?: return@forEach
        val at = entries.indexOfFirst { it.id == id }
        if (at >= 0) entries[at] = addition
    }
    val regexes = current.regexScripts.toMutableList()
    bundled.regexScripts.forEach { addition ->
        if (regexes.none { it.str("id") == addition.str("id") }) regexes.add(addition)
    }
    return current.copy(entries = entries, regexScripts = regexes)
}
