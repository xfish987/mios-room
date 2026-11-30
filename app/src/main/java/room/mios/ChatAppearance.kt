package room.mios

import kotlinx.serialization.Serializable

@Serializable data class ChatProfile(
    val id: String = "default", val name: String = "雾紫",
    val backgroundId: String = "none", val backgroundColor: String = "#F6EFF9", val backgroundAlpha: Float = .65f,
    val userBubbleColor: String = "#DCC6EA", val characterBubbleColor: String = "#FFFFFF",
    val userTextColor: String = "#422C50", val characterTextColor: String = "#3F3145",
    val userFontSize: Float = 15f, val characterFontSize: Float = 15f,
    val userFontId: String = "sans", val characterFontId: String = "sans",
    val inputColor: String = "#FFFCFF", val iconColor: String = "#795F7E",
)

internal fun ChatProfile.withStardustColors() = copy(
    backgroundId = "stardust",
    backgroundColor = "#0B1838",
    userBubbleColor = "#3A60A0",
    characterBubbleColor = "#4D4177",
    userTextColor = "#F4F7FF",
    characterTextColor = "#F4F7FF",
    inputColor = "#192945",
    iconColor = "#C8DDF5",
)

fun Settings.availableChatProfiles(): List<ChatProfile> = chatProfiles.ifEmpty { listOf(ChatProfile()) }.map { profile ->
    if (profile.id == "midnight" && profile.backgroundId == "none" && profile.backgroundColor == "#191820" && profile.userBubbleColor == "#4C3957" && profile.characterBubbleColor == "#2E403C" && profile.userTextColor == "#F5EAF8" && profile.characterTextColor == "#E0EEE6" && profile.inputColor == "#302D38" && profile.iconColor == "#D4C6DE") profile.withStardustColors() else profile
}
fun Settings.activeChatProfile(): ChatProfile = availableChatProfiles().let { profiles -> profiles.find { it.id == activeChatProfileId } ?: profiles.first() }

fun Settings.withChatProfile(profile: ChatProfile, activate: Boolean = true): Settings {
    val saved = profile.copy(name = profile.name.trim())
    require(saved.id.isNotBlank() && saved.name.length in 1..30) { "方案名称需为 1–30 个字" }
    require(saved.userFontSize in 12f..28f && saved.characterFontSize in 12f..28f) { "字号超出范围" }
    require(saved.backgroundAlpha in 0f..1f) { "背景透明度超出范围" }
    require(listOf(saved.userFontId, saved.characterFontId).all { it == "serif" || it == "sans" }) { "不支持的聊天字体" }
    require(listOf(saved.backgroundColor, saved.inputColor, saved.iconColor, saved.userBubbleColor, saved.characterBubbleColor, saved.userTextColor, saved.characterTextColor).all { chatColor.matches(it) }) { "颜色需为 #RRGGBB" }
    require(saved.backgroundId in builtInChatBackgrounds || chatBackgrounds.any { it.id == saved.backgroundId }) { "聊天方案缺少背景" }
    val profiles = availableChatProfiles()
    require(profiles.none { it.id != saved.id && it.name.equals(saved.name, ignoreCase = true) }) { "已有同名方案" }
    val updated = if (profiles.any { it.id == saved.id }) profiles.map { if (it.id == saved.id) saved else it } else profiles + saved
    return copy(chatProfiles = updated, activeChatProfileId = if (activate) saved.id else activeChatProfile().id)
}

private val builtInChatBackgrounds = setOf("stardust", "none", "avatar", "mist", "window", "shelf", "night")
private val chatColor = Regex("#[a-fA-F0-9]{6}")

fun Settings.activateChatProfile(id: String): Settings {
    val profiles = availableChatProfiles()
    require(profiles.any { it.id == id }) { "方案不存在" }
    return copy(chatProfiles = profiles, activeChatProfileId = id)
}

fun Settings.withoutChatProfile(id: String): Settings {
    val profiles = availableChatProfiles()
    require(profiles.any { it.id == id }) { "方案不存在" }
    require(profiles.size > 1) { "至少保留一个聊天方案" }
    val remaining = profiles.filterNot { it.id == id }
    return copy(chatProfiles = remaining, activeChatProfileId = activeChatProfile().id.takeUnless { it == id } ?: remaining.first().id)
}
