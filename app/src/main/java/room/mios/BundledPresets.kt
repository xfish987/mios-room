package room.mios

import android.content.Context

const val BUNDLED_RONG_ID = "rong-rhea-v8"
const val CLASSICAL_STYLE_ID = "mio-classical-style-v1"
const val RONG_STYLE_ID = "eni-v7-main-style-20260724"

fun Context.bundledRongPreset(): Preset = assets.open("presets/rong-rhea-v8.json").bufferedReader().use {
    TavernPresets.read(it.readText(), "RONG × Rhea｜緋墨書房 V8-1").copy(id = BUNDLED_RONG_ID)
}

/** Additive preset update: retain edited entries, chat history and unrelated imported presets. */
fun AppData.withCurrentBundledPreset(bundled: Preset): AppData {
    if (bundledPresetVersion >= 2) return this
    val current = presets.firstOrNull { it.id == BUNDLED_RONG_ID }
    val updated = if (current == null) bundled else if (current.entries.any { it.id == CLASSICAL_STYLE_ID }) current else {
        val entries = current.entries.toMutableList()
        val anchor = entries.indexOfFirst { it.id == RONG_STYLE_ID }
        val classical = bundled.entries.first { it.id == CLASSICAL_STYLE_ID }.let { entry ->
            entry.copy(group = entries.getOrNull(anchor)?.group?.ifBlank { entry.group } ?: entry.group)
        }
        entries.add(if (anchor < 0) entries.size else anchor + 1, classical)
        current.copy(entries = entries)
    }
    val retained = presets.filterNot { it.id == "gentle" }.map { if (it.id == BUNDLED_RONG_ID) updated else it }
    return copy(
        presets = if (retained.none { it.id == BUNDLED_RONG_ID }) retained + updated else retained,
        stories = stories.map { story -> story.copy(presetId = if (story.presetId == "gentle") BUNDLED_RONG_ID else story.presetId, options = story.options - "gentle") },
        bundledPresetVersion = 2
    )
}
