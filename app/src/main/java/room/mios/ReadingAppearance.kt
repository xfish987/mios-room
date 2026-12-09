package room.mios

import kotlinx.serialization.Serializable

@Serializable data class ReadingProfile(
    val id: String = "default", val name: String = "雾光",
    val fontSize: Float = 16f, val lineHeight: Float = 1.5f,
    val backgroundId: String = "mist", val showPortrait: Boolean = true,
    val portraitScale: Float = .9f, val portraitAlpha: Float = .38f,
    val portraitBySpeaker: Boolean = true, val portraitX: Float = 1f, val portraitY: Float = 1f,
    val textColor: String = "#423447", val fontId: String = "serif", val fontWeight: Int = 400,
    val firstLineIndent: Float = 2f, val letterSpacing: Float = 0f, val paragraphSpacing: Float = 14f,
    val paddingLeft: Float = 24f, val paddingRight: Float = 24f, val paddingTop: Float = 16f, val paddingBottom: Float = 40f,
    val dialogueColor: String = "#765579", val dialogueWeight: Int = 400,
    val italicColor: String = "#856A8E", val italicWeight: Int = 400,
    val boldColor: String = "#50335F", val boldWeight: Int = 700, val backgroundColor: String = "#F6EFF9",
    val showReplyTokens: Boolean = false, val showReplyDuration: Boolean = false,
    val showCharacterPortrait: Boolean = showPortrait
)

@Serializable data class ReadingBackground(val id: String, val name: String, val image: String)
@Serializable data class ReadingFont(val id: String, val name: String, val fileName: String)

internal fun ReadingProfile.withStardustColors() = copy(
    backgroundId = "stardust",
    backgroundColor = "#0B1838",
    textColor = "#EAF1FC",
    dialogueColor = "#C8DDF5",
    italicColor = "#BACDF0",
    boldColor = "#F4F7FF",
)

fun Settings.availableReadingProfiles(): List<ReadingProfile> = readingProfiles.ifEmpty {
    // Older installations stored only these two sliders, including their original defaults.
    val profile = if (fontSize == 18f && lineHeight == 1.85f) ReadingProfile()
        else ReadingProfile(fontSize = fontSize, lineHeight = lineHeight, paragraphSpacing = 14f)
    listOf(profile)
}.map { profile ->
    if (profile.id == "midnight" && profile.backgroundId == "solid" && profile.backgroundColor == "#191820" && profile.textColor == "#E9E4E8" && profile.dialogueColor == "#D9C3E5" && profile.italicColor == "#B6CCC2" && profile.boldColor == "#F3DFEF") profile.withStardustColors() else profile
}

fun Settings.activeReadingProfile(): ReadingProfile = availableReadingProfiles().let { profiles ->
    profiles.firstOrNull { it.id == activeReadingProfileId } ?: profiles.first()
}

fun Settings.withReadingProfile(profile: ReadingProfile, activate: Boolean): Settings {
    require(profile.name.isNotBlank() && profile.name.length <= 30) { "方案名称需为 1–30 个字" }
    require(profile.fontSize in 14f..28f && profile.lineHeight in 1.4f..2.3f) { "字号或行距超出范围" }
    require(profile.portraitScale in .35f..1f && profile.portraitAlpha in 0f..1f && profile.portraitX in 0f..1f && profile.portraitY in 0f..1f) { "头像显示参数超出范围" }
    require(listOf(profile.backgroundColor, profile.textColor, profile.dialogueColor, profile.italicColor, profile.boldColor).all { it.matches(Regex("#[0-9a-fA-F]{6}")) }) { "颜色需为 #RRGGBB" }
    require(listOf(profile.fontWeight, profile.dialogueWeight, profile.italicWeight, profile.boldWeight).all { it in 100..900 }) { "字重超出范围" }
    require(profile.firstLineIndent in 0f..4f && profile.letterSpacing in -1f..6f && profile.paragraphSpacing in 0f..64f) { "文字间距超出范围" }
    require(listOf(profile.paddingLeft, profile.paddingRight, profile.paddingTop, profile.paddingBottom).all { it in 0f..80f }) { "留白超出范围" }
    val profiles = availableReadingProfiles()
    require(profiles.none { it.id != profile.id && it.name.equals(profile.name.trim(), ignoreCase = true) }) { "已有同名方案" }
    val saved = profile.copy(name = profile.name.trim())
    val updated = if (profiles.any { it.id == saved.id }) profiles.map { if (it.id == saved.id) saved else it } else profiles + saved
    val id = if (activate) saved.id else activeReadingProfile().id
    return copy(readingProfiles = updated).activateReadingProfile(id)
}

fun Settings.activateReadingProfile(id: String): Settings {
    val profiles = availableReadingProfiles()
    val active = profiles.firstOrNull { it.id == id } ?: error("方案不存在")
    return copy(readingProfiles = profiles, activeReadingProfileId = id, fontSize = active.fontSize, lineHeight = active.lineHeight)
}

fun Settings.withoutReadingProfile(id: String): Settings {
    val profiles = availableReadingProfiles()
    require(profiles.size > 1) { "至少保留一个阅读方案" }
    require(profiles.any { it.id == id }) { "方案不存在" }
    val remaining = profiles.filterNot { it.id == id }
    val active = activeReadingProfile().id.takeIf { it != id } ?: remaining.first().id
    return copy(readingProfiles = remaining).activateReadingProfile(active)
}
