package room.mios

import kotlinx.serialization.json.*

data class PluginManifest(
    val id: String, val name: String, val version: String, val description: String,
    val capabilities: List<String>, val defaultEnabled: Boolean = true,
)

const val MEMORY_PLUGIN_NAME = "龙血玄黄·数据库"

object PluginManifests {
    val builtIns = listOf(
        PluginManifest("witch-paintbox", "魔女画匣", "0.1.0 · 本地适配", "使用 NovelAI 或 OpenAI 兼容接口为场景绘图。", listOf("文生图"), defaultEnabled = false),
        PluginManifest("card-regex", "角色卡正则", "1.0", "按角色卡规则处理聊天显示、发送给模型的对话和世界书。", listOf("文本替换")),
        PluginManifest("card-ui", "角色卡 UI 渲染", "1.2", "在阅读页显示角色正则生成的 HTML 面板，并将时间地点标签排成状态栏。", listOf("本地消息显示")),
        PluginManifest("tavern-helper", "Tavern Helper 兼容宿主", "1.0.0", "运行角色卡自带的模块脚本，提供常用卡片接口。", listOf("card-scripts")),
        PluginManifest("shujuku", MEMORY_PLUGIN_NAME, "本地版 1", "在存档中维护人物、关系与剧情。发送时按相关性召回，总结与向量共用记忆模型设置。", listOf("本地记忆表"), defaultEnabled = false),
        PluginManifest("twintail", "双马尾插件", "5.0.14 · 本地适配", "仅用于 Gemini 聊天生成。达到输出上限或正常结束时仍有未闭合的 Markdown 代码块，最多追加一次续写请求，合并为同一条回复。", listOf("截断恢复"), defaultEnabled = false),
        PluginManifest("prompt-template", "Prompt Template/提示词模板", "本地版 1", "生成前解析当前角色世界书的 EJS 条件、变量与条目引用，支持道渊的区域切换。", listOf("本地世界书模板")),
        PluginManifest("mvu", "MVU 变量引擎", "1.0.0", "解析回复中的变量更新，将面板变量保存在当前会话。", listOf("variables")),
        PluginManifest("stscript", "STscript 解释器", "1.0.0", "执行常用斜杠命令、变量与管线；不支持完整酒馆语言。", listOf("slash-commands")),
        PluginManifest("remote-assets", "远程素材与模块", "1.0.0", "允许消息页加载 HTTPS 图片、字体、CDN 与模块。", listOf("network")),
    )

    fun regexScripts(character: Character, settings: Settings) = if (enabled(settings, "card-regex")) character.regexScripts else emptyList()

    fun enabled(settings: Settings, id: String, story: Story? = null): Boolean =
        if (id == "shujuku") story?.memoryEnabled ?: settings.memoryEnabled else builtIns.firstOrNull { it.id == id }?.let { settings.pluginStates[id] ?: it.defaultEnabled } ?: false

    private fun enabledScripts(nodes: List<JsonObject>): List<JsonObject> = buildList {
        for (node in nodes) {
            if (!node.bool("enabled", true)) continue
            when (node.str("type")) {
                "script" -> add(node)
                "folder" -> addAll(enabledScripts((node["scripts"] as? JsonArray ?: node["children"] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()))
            }
        }
    }

    fun cardScripts(character: Character, settings: Settings): List<String> =
        if (!enabled(settings, "tavern-helper")) emptyList() else enabledScripts(character.tavernHelperScripts)
            .map { it.str("content") }.filter(String::isNotBlank)

    /** Public script-tree shape used by Tavern Helper tools; content stays local to the session. */
    fun cardScriptTrees(character: Character, settings: Settings): List<JsonObject> =
        if (!enabled(settings, "tavern-helper")) emptyList() else enabledScripts(character.tavernHelperScripts)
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
