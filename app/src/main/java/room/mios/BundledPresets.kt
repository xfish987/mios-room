package room.mios

import android.content.Context

const val BUNDLED_RONG_ID = "rong-rhea-v8"
const val BUNDLED_MEOWSSIAH_ID = "meowssiah-2-1-7"
const val BUNDLED_CHOCOCHIP_ID = "chocochip-st-1-5"

/** Bumped whenever the bundled ChocoChip preset in assets is edited, so installed copies refresh. */
const val CHOCOCHIP_PRESET_VERSION = 24

/** Prompts removed from the ChocoChip asset: readmes, truncation helpers, jailbreak pickers, Korean module, summary bar, Korean language option and merged COT variants. */
val CHOCOCHIP_RETIRED_IDS = setOf(
    "e2c5b27e-74b1-4596-b313-364b364abb5d",
    "eb859640-14bc-43a4-b3fa-e46b5c519c11",
    "7fde03c9-32cc-49e5-a985-a59249352970",
    "919221de-165d-4737-af46-a35c9d070eea",
    "60116934-f8d3-4371-88ee-cc97e06c8119",
    "3b812e12-d641-425b-8436-51b29f047a19",
    "73062cd2-e7e3-4d99-a8b2-567d8dd0073c",
    "9bcaf295-966b-464b-9365-ba98c4ffd93e",
    "bab2f724-c27b-4a57-9c7f-1ec72a836d84",
    "fca646cb-3341-4f0e-b8b9-b328f59bf61b",
    "9a3de73d-2210-4736-923c-a3f74e20843a",
    "b4642bf3-fcd0-4a79-8846-7f41380582b8",
    "cead7db4-7fd8-42ac-a2f9-2d61872a4c25",
    "96d2ea2d-4abd-4239-ae74-6ae4f9db655d",
    "34ad5ae6-ad09-41ff-8230-df7f17771a45",
    "709bd6f7-6384-4181-9efd-2fa54b4a9591",
    "335049a4-ede8-4682-a044-0beed3b72a79",
    "a9a4b1f4-7a6f-4593-82d5-1c32e4094ff9",
    "3046f54a-73d0-4a9c-ba79-41234b419c6c",
    "b510425a-be6a-4a2a-a100-734faabd26fc",
    "70e8a078-0bd2-403d-be54-96351d89f629",
    "bf4bfce4-0e9f-49b6-b944-b9a7bbd5a73d",
    "73b43c05-7fde-45a1-babf-b3dc7bce9bb8",
    "961f078b-844c-4671-8614-eb4dbc0741fa",
    "6ff0f5a5-f306-44fc-8815-e52f5d807dd2",
    "582d5a06-ecd8-492e-87ac-cc078aa40f82",
    "main",
    "86bf0566-d963-43a2-9e6e-d6156b8182f4",
    "390ef3af-ac3b-43c5-b394-cacd546ecbcf",
    "b4b48390-a322-40d1-a8d0-6323cbfb99e3",
    "ed251618-3315-4777-910c-c0a8572d9503",
    "2e7a22a8-9234-4dd9-bb91-fa9a84316b1e",
    "ea852932-53b2-456a-8c72-32cc5148c61c",
    "77ca24d7-c6ea-4dfd-a186-066c4af8757c",
    "9ca2ad3e-fa8d-4cb7-a559-48b0f71551df",
    "200ebd04-b7f2-49e0-a3c5-2f9d1f41b1dc",
    "77c83d49-ca50-44b6-bfa6-f7cc4e09bf36",
    "d157b6b5-aad9-4b59-9b5b-69fa470d1eb2",
    "ddd93f33-b34e-4be7-bf30-715c99ed4131",
    "2469abb4-aad4-4625-9a5c-9b2f074df46f",
    "8a7b89ec-638e-4ee8-8520-0934fc9aec92",
    "afc96c6f-9a51-4cef-b5f5-70422dfdec26",
    "c1bc3c89-99a2-497d-87fa-a09a33061a06",
    "90a49ab6-bac5-48c0-a14c-3e8e4d215e3e",
    "e6b002d0-794e-4a6a-a9c3-8eba7a10564b",
    "7169bfb8-c4fd-422d-8f41-5dc6561aadc8",
    "953258ba-2b65-4007-b0dc-65cf12fd313b",
)
const val MEOWSSIAH_CHAT_ID = "meow-chat-format"
const val MEOWSSIAH_JINJIANG_ID = "meow-jinjiang-style"
const val JINJIANG_STYLE_ID = "mio-jinjiang-style-v1"
const val CLASSICAL_STYLE_ID = "mio-classical-style-v1"
const val RONG_STYLE_ID = "eni-v7-main-style-20260724"
const val NOVEL_MODE_ID = "mio-novel-mode-v1"
const val DEEP_THINKING_ID = "v8-thinking-deep-20260728"
const val SHORT_THINKING_ID = "v8-thinking-short-20260728"
const val WRITING_BIAS_ID = "mio-writing-bias-v1"
val RETIRED_WRITING_BIAS_IDS = setOf(
    "56e8f699-ac73-4f2d-89f0-3510d769559a",
    "0dc5be01-ad97-4587-8d33-c926d506defc",
    "1162ca6d-b3a8-4327-8778-9032305e7c18",
    "79fc57d4-eafb-4955-a64f-78da6cf28d73",
)
const val SCENE_INFO_ID = "43f8a625-93e6-46c0-9c20-b635c57e3b19"

/** The retired dedicated chat preset. Kept only so upgrades can remove it and migrate its sessions. */
const val LEGACY_CHAT_PRESET_ID = "mio-chat-v1"

fun Context.bundledRongPreset(): Preset = assets.open("presets/rong-rhea-v8.json").bufferedReader().use {
    TavernPresets.read(it.readText(), "RONG × Rhea｜緋墨書房 V8-1").copy(id = BUNDLED_RONG_ID)
}

fun Context.bundledMeowssiahPreset(): Preset = assets.open("presets/meowssiah-2.1.7.json").bufferedReader().use {
    TavernPresets.read(it.readText(), "小猫之神 · Meowssiah 2.1.7").copy(id = BUNDLED_MEOWSSIAH_ID)
}

internal fun AppData.withMoonCheese(context: Context): AppData {
    val id = "mio-moon-cheese"
    if (presets.any { it.id == id }) return this
    val name = "MIO的月亮奶酪"
    val preset = context.assets.open("presets/moon-cheese.json").bufferedReader().use {
        TavernPresets.read(it.readText(), name).copy(id = id, name = name)
    }
    val legacy = presets.firstOrNull { it.id == BUNDLED_CHOCOCHIP_ID && it.name == name }
        ?: return copy(presets = presets + preset)
    fun remap(value: String) = if (value == legacy.id) id else value
    fun remapOptions(options: Map<String, Map<String, Boolean>>) =
        options[legacy.id]?.let { (options - legacy.id) + (id to it) } ?: options
    return copy(
        presets = presets.map { if (it === legacy) legacy.copy(id = id) else it },
        presetBindings = presetBindings.mapValues { remap(it.value) }, lastPresetId = remap(lastPresetId),
        rememberedOptions = remapOptions(rememberedOptions), bundledChocochipVersion = 0,
        stories = stories.map { story -> story.copy(
            presetId = remap(story.presetId), bookPresetId = remap(story.bookPresetId),
            options = remapOptions(story.options),
            messages = story.messages.map { it.copy(displayPresetId = remap(it.displayPresetId)) }
        ) }
    )
}

fun Context.bundledChocochipPreset(): Preset = assets.open("presets/chocochip-st-v1.5.json").bufferedReader().use {
    TavernPresets.read(it.readText(), "mio的生巧克力v1.0").copy(id = BUNDLED_CHOCOCHIP_ID, name = "mio的生巧克力v1.0")
}

/**
 * Add or refresh the bundled ChocoChip preset. It is inserted after Meowssiah, keeps stories,
 * imported presets and entries the user added on top, and is only rewritten when the asset changes.
 */
fun AppData.withBundledChocochip(bundled: Preset?): AppData {
    if (bundled == null || bundledChocochipVersion >= CHOCOCHIP_PRESET_VERSION) return this
    val next = presets.toMutableList()
    val existing = next.indexOfFirst { it.id == bundled.id }
    if (existing >= 0) {
        val merged = mergeBundledEntries(next[existing], bundled)
        next[existing] = merged.copy(
            entries = merged.entries.filterNot { it.id in CHOCOCHIP_RETIRED_IDS },
            source = merged.source.changed("mio_merge_adjacent_roles" to bundled.source.getValue("mio_merge_adjacent_roles")),
        )
    } else {
        val after = next.indexOfFirst { it.id == BUNDLED_MEOWSSIAH_ID }
        next.add(if (after < 0) next.size else after + 1, bundled)
    }
    return copy(
        presets = next,
        bundledChocochipVersion = CHOCOCHIP_PRESET_VERSION,
        stories = stories.map { story -> story.copy(options = story.options.cleanChocochipOptions(bundled.id)) },
        rememberedOptions = rememberedOptions.cleanChocochipOptions(bundled.id),
    )
}

private fun Map<String, Map<String, Boolean>>.cleanChocochipOptions(presetId: String): Map<String, Map<String, Boolean>> =
    if (this[presetId].isNullOrEmpty()) this else mapValues { (id, overrides) -> if (id == presetId) overrides - CHOCOCHIP_RETIRED_IDS else overrides }

/** Bundled definitions and their order win; entries and regex rules the user added are kept after them. */
private fun mergeBundledEntries(current: Preset, bundled: Preset): Preset {
    val extras = current.entries.filter { entry -> bundled.entries.none { it.id == entry.id } }
    val regexes = current.regexScripts.toMutableList()
    bundled.regexScripts.forEach { addition ->
        val at = regexes.indexOfFirst { it.str("id") == addition.str("id") }
        if (at >= 0) regexes[at] = addition else regexes.add(addition)
    }
    return current.copy(name = bundled.name, entries = bundled.entries + extras, regexScripts = regexes)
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
    val fallback = presets.firstOrNull { it.id == BUNDLED_RONG_ID }?.id
        ?: presets.firstOrNull()?.id ?: BUNDLED_RONG_ID
    val candidate = template?.let { story ->
        if (story.mode != "chat") story.presetId else story.bookPresetId.ifBlank {
            if (story.presetId == BUNDLED_MEOWSSIAH_ID || story.presetId == LEGACY_CHAT_PRESET_ID) BUNDLED_RONG_ID else story.presetId
        }
    } ?: fallback
    return candidate.takeIf { id -> presets.any { it.id == id } } ?: fallback
}

/** Additive preset update: retain edited entries, chat history and unrelated imported presets. */
internal const val CURRENT_BUNDLED_PRESET_VERSION = 30

fun AppData.withCurrentBundledPreset(bundled: Preset, meowssiah: Preset? = null): AppData {
    if (bundledPresetVersion >= CURRENT_BUNDLED_PRESET_VERSION) return this
    if (bundledPresetVersion == 29) {
        val fixed = bundled.entries.firstOrNull { it.id == WRITING_BIAS_ID } ?: return this
        val refreshed = bundled.entries.filter { it.id in setOf(DEEP_THINKING_ID, SHORT_THINKING_ID) }.associateBy { it.id }
        return copy(
            bundledPresetVersion = CURRENT_BUNDLED_PRESET_VERSION,
            presets = presets.map { preset ->
                if (preset.id != BUNDLED_RONG_ID) preset else {
                    val anchor = preset.entries.indexOfFirst { it.id in RETIRED_WRITING_BIAS_IDS || it.id == WRITING_BIAS_ID }
                    val entries = preset.entries.filterNot { it.id in RETIRED_WRITING_BIAS_IDS || it.id == WRITING_BIAS_ID }.toMutableList()
                    val at = if (anchor < 0) entries.size else anchor.coerceAtMost(entries.size)
                    entries.add(at, fixed)
                    preset.copy(entries = entries.map { entry ->
                        refreshed[entry.id]?.let { entry.copy(content = it.content) } ?: entry
                    })
                }
            },
            stories = stories.map { story ->
                story.copy(options = story.options.mapValues { (id, options) ->
                    if (id == BUNDLED_RONG_ID) options - RETIRED_WRITING_BIAS_IDS - WRITING_BIAS_ID else options
                })
            },
            rememberedOptions = rememberedOptions.mapValues { (_, options) ->
                options - RETIRED_WRITING_BIAS_IDS - WRITING_BIAS_ID
            },
        )
    }
    if (bundledPresetVersion == 28) {
        val short = bundled.entries.firstOrNull { it.id == SHORT_THINKING_ID } ?: return this
        return copy(bundledPresetVersion = 29, presets = presets.map { preset ->
            if (preset.id == BUNDLED_RONG_ID) preset.copy(entries = preset.entries.map { entry ->
                if (entry.id == SHORT_THINKING_ID) entry.copy(content = short.content) else entry
            }) else preset
        }).withCurrentBundledPreset(bundled, meowssiah)
    }
    if (bundledPresetVersion == 27) {
        val addition = bundled.entries.firstOrNull { it.id == "mio-adaptive-length-v1" } ?: return this
        return copy(bundledPresetVersion = 28, presets = presets.map { preset ->
            if (preset.id != BUNDLED_RONG_ID || preset.entries.any { it.id == addition.id }) preset
            else {
                val entries = preset.entries.toMutableList()
                val anchor = entries.indexOfFirst { it.id == "daaeaf68-6b95-46f5-99fb-4a94895015bd" }
                entries.add(if (anchor < 0) entries.size else anchor + 1, addition)
                preset.copy(entries = entries)
            }
        }).withCurrentBundledPreset(bundled, meowssiah)
    }
    if (bundledPresetVersion == 26) {
        val coreId = "0aa50f6d-8a2d-4200-8653-b925f2583396"
        val retiredId = "92696c59-b0a3-47c3-9615-19d07f68ad0e"
        val core = bundled.entries.firstOrNull { it.id == coreId } ?: return this
        return copy(bundledPresetVersion = 27, presets = presets.map { preset ->
            if (preset.id == BUNDLED_RONG_ID) preset.copy(entries = preset.entries.filterNot { it.id == retiredId }.map {
                if (it.id == coreId) core.copy(enabled = true, role = "user", optionName = "", exclusive = false) else it
            }) else preset
        }, stories = stories.map { story ->
            story.copy(options = story.options.mapValues { (id, options) ->
                if (id == BUNDLED_RONG_ID) options - coreId - retiredId else options
            })
        }).withCurrentBundledPreset(bundled, meowssiah)
    }
    if (bundledPresetVersion == 25) {
        val main = bundled.entries.firstOrNull { it.id == "0a6df16e-dae5-4522-a885-0b0b34ccdebe" } ?: return this
        return copy(bundledPresetVersion = 26, presets = presets.map { preset ->
            if (preset.id == BUNDLED_RONG_ID) preset.copy(entries = preset.entries.map { entry ->
                if (entry.id == main.id) entry.copy(content = main.content) else entry
            }) else preset
        }).withCurrentBundledPreset(bundled, meowssiah)
    }
    if (bundledPresetVersion == 24) {
        val deep = bundled.entries.firstOrNull { it.id == DEEP_THINKING_ID } ?: return this
        return copy(bundledPresetVersion = 25, presets = presets.map { preset ->
            if (preset.id == BUNDLED_RONG_ID) preset.copy(entries = preset.entries.map { entry ->
                if (entry.id == deep.id) entry.copy(content = deep.content) else entry
            }) else preset
        }).withCurrentBundledPreset(bundled, meowssiah)
    }
    if (bundledPresetVersion == 23) {
        val novel = bundled.entries.firstOrNull { it.id == NOVEL_MODE_ID } ?: return this
        return copy(bundledPresetVersion = 24, presets = presets.map { preset ->
            if (preset.id == BUNDLED_RONG_ID) preset.copy(entries = preset.entries.map { entry ->
                if (entry.id == NOVEL_MODE_ID) entry.copy(content = novel.content) else entry
            }) else preset
        }).withCurrentBundledPreset(bundled, meowssiah)
    }
    val updated = withPreviousBundledPreset(bundled, meowssiah)
    val retired = setOf(RONG_STYLE_ID, "a01febbd-1f70-4d5d-bfc4-017d11e14f4f")
    return updated.copy(
        bundledPresetVersion = if (updated.bundledPresetVersion >= 21) 23 else updated.bundledPresetVersion,
        presets = updated.presets.map { preset ->
            if (preset.id == BUNDLED_RONG_ID) preset.copy(entries = preset.entries.filterNot { it.id in retired }.map { entry ->
                if (entry.id == JINJIANG_STYLE_ID) {
                    val source = bundled.entries.firstOrNull { it.id == JINJIANG_STYLE_ID }
                    if (source == null) entry else entry.copy(content = source.content, optionName = source.optionName,
                        group = source.group, exclusive = source.exclusive)
                } else entry
            }) else preset
        },
        stories = updated.stories.map { story ->
            story.copy(options = story.options.mapValues { (presetId, overrides) ->
                if (presetId == BUNDLED_RONG_ID) overrides - retired else overrides
            })
        },
    ).let { if (it.bundledPresetVersion == 23) it.withCurrentBundledPreset(bundled, meowssiah) else it }
}

private fun AppData.withPreviousBundledPreset(bundled: Preset, meowssiah: Preset?): AppData {
    if (bundledPresetVersion >= 21) return this
    if (bundledPresetVersion == 20) {
        val sources = listOfNotNull(bundled, meowssiah).associateBy { it.id }
        return copy(bundledPresetVersion = if (meowssiah == null) 20 else 21, presets = presets.map { preset ->
            val source = sources[preset.id] ?: return@map preset
            val additions = source.entries.filter { entry ->
                entry.id in setOf("mio-focus-male", "mio-focus-female") && preset.entries.none { it.id == entry.id }
            }
            val entries = preset.entries.toMutableList()
            val anchor = entries.indexOfFirst { it.id == JINJIANG_STYLE_ID || it.id == MEOWSSIAH_JINJIANG_ID }
            entries.addAll(if (anchor < 0) entries.size else anchor + 1, additions)
            preset.copy(entries = entries)
        })
    }
    if (bundledPresetVersion == 19) {
        val rule = meowssiah?.regexScripts?.firstOrNull { it.str("id") == "meow-game-preface" } ?: return this
        return copy(bundledPresetVersion = 20, presets = presets.map { preset ->
            if (preset.id == BUNDLED_MEOWSSIAH_ID && preset.regexScripts.none { it.str("id") == rule.str("id") })
                preset.copy(regexScripts = preset.regexScripts + rule)
            else preset
        }).withCurrentBundledPreset(bundled, meowssiah)
    }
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
    return copy(presets = next, stories = stories, bundledPresetVersion = if (meowssiah == null) 19 else 21)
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
