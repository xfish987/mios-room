package room.mios

import kotlinx.serialization.json.*

data class PluginManifest(
    val id: String, val name: String, val version: String, val description: String,
    val capabilities: List<String>, val defaultEnabled: Boolean = true,
)

object PluginManifests {
    val builtIns = listOf(
        PluginManifest("tavern-helper", "Tavern Helper 兼容宿主", "1.0.0", "运行角色卡自带的模块脚本，提供常用卡片接口。", listOf("card-scripts")),
        PluginManifest("mvu", "MVU 变量引擎", "1.0.0", "解析回复中的变量更新，将面板变量保存在当前会话。", listOf("variables")),
        PluginManifest("stscript", "STscript 解释器", "1.0.0", "执行常用斜杠命令、变量与管线；不支持完整酒馆语言。", listOf("slash-commands")),
        PluginManifest("remote-assets", "远程素材与模块", "1.0.0", "允许消息页加载 HTTPS 图片、字体、CDN 与模块。", listOf("network")),
    )

    fun enabled(settings: Settings, id: String): Boolean =
        builtIns.firstOrNull { it.id == id }?.let { settings.pluginStates[id] ?: it.defaultEnabled } ?: false

    fun cardScripts(character: Character, settings: Settings): List<String> =
        if (!enabled(settings, "tavern-helper")) emptyList() else character.tavernHelperScripts
            .filter { it.str("type") == "script" && it.bool("enabled", true) }
            .map { it.str("content") }.filter(String::isNotBlank)

    /** Public script-tree shape used by Tavern Helper tools; content stays local to the session. */
    fun cardScriptTrees(character: Character, settings: Settings): List<JsonObject> =
        if (!enabled(settings, "tavern-helper")) emptyList() else character.tavernHelperScripts
            .filter { it.str("type") == "script" && it.bool("enabled", true) }
            .mapIndexed { index, script ->
                buildJsonObject {
                    put("id", script.str("id").ifBlank { "card-script-$index" })
                    put("name", script.str("name").ifBlank { "卡片脚本 ${index + 1}" })
                    put("type", "script")
                    put("enabled", true)
                    put("content", script.str("content"))
                }
            }

    /** The story-level runtime mounts once per open story, not per page. */
    fun sessionScripts(character: Character, settings: Settings): List<String> =
        if (enabled(settings, "tavern-helper")) cardScripts(character, settings) else emptyList()

    /**
     * Card helper scripts are story-level UI: engines, floating consoles and event wiring.
     * Every message gets its own WebView, so mounting them on each page re-runs them (CDN
     * imports, init toasts, overlay panels) on every flip — and on the newest page they fire
     * for plain prose that has nothing to do with the card's panel. Mount them only on pages
     * that actually carry card markup (an inline script), and never while that page streams.
     */
    fun mountsCardScripts(character: Character, settings: Settings, hasCardMarkup: Boolean, streaming: Boolean): List<String> =
        if (hasCardMarkup && !streaming) cardScripts(character, settings) else emptyList()
}
