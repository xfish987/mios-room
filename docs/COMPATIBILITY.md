# 0.2.0 SillyTavern 数据兼容

## 0.5.4 修复记录

《道渊》v5.5.7 的 Workshop 读卡通过本地快照回归。MVU 所需世界书 UID 对象、禁用标志、显示顺序和 lodash 链式读取已通过桥测试。MVU 面板保存和工坊持久写回仍待验收。


## 入口与数据

- 同一角色支持多会话。联系人已有会话时显示“继续会话”，恢复该角色最近打开/使用的会话；没有会话时才创建第一段故事。聊天室右上角“故事菜单 → 会话管理”可新建、切换、重命名、删除。新建沿用当前角色、用户身份和预设选项，不复制历史或记忆；删除仅影响所选会话，删除当前会话后切到剩余会话，没有剩余则返回列表。

- 设置 → AI 连接：内置 DeepSeek 模板，可新增多个自定义渠道。地址、模型、拉取后的模型列表、生成参数按渠道保存；密钥使用各渠道独立的 Keystore 加密记录。填写地址和 Key 后点击“拉取模型”，在下拉列表直接选择；不提供模型列表的渠道才使用“手动填写”。
- 设置 → 用户角色：创建、编辑多个身份并激活默认身份；新故事使用激活身份，已有故事在房间设置中单独切换。
- 联系人 → 导入角色卡：CCv3 / CCv2 JSON 和 PNG；编辑页采用 `name`、`description`、`personality`、`scenario`、`first_mes`、`mes_example`、`system_prompt`、`post_history_instructions` 等字段。
- 角色档案 → 世界书：内嵌 `character_book`，可导入世界书 JSON，编辑关键词、次关键词、常驻、启用、顺序、角色前/后位置及递归扫描。
- 角色档案 → 导出：标准 CCv3 JSON，或含 `ccv3` 与 `chara` 文本块的 PNG。导入 PNG 的图像保留；更换头像后导出使用新头像。保留未知角色扩展字段。
- 用户和 AI 角色均可“选择头像”。使用系统 Photo Picker / 老系统的文件选择器，由系统授予所选图片的读取权；取消选择或裁剪不更改原头像。选图后进入原生圆形预览裁剪器，可拖动、双指缩放、使用缩放滑杆、旋转 90° 和重置，点击“使用头像”后按预览区域保存 512px PNG。头像随后保存在应用本地数据，不依赖长期相册 URI 授权。

## 预设

内置用户提供的 `RONG × Rhea｜緋墨書房V8-1.json`，包含 79 个提示词和 9 条正则。安装升级时按 id 增量补齐新条目与新正则，不替换原聊天或用户改过的条目。房间设置选择此预设，输入区左侧滑杆图标展开/收起分组选项；选项覆盖按房间和预设隔离保存。

第二个内置预设是 `小猫之神 · Meowssiah 2.1.7` 的本地适配版（原作者 SoliUmbra，免费传播并保留声明）。它是 SPreset：原 `<<<|catgodml|…>>>` 菜单/单选指令在构建时转成 App 的 `optionName` / `optionGroup` / `optionExclusive`，工具调用、思考标签、远程扩展与外部上传全部移除；marker 改成 App 的标准 id，`<options>` 改成 App 的 `<w2g>` 行动按钮。该预设排在绯墨书房之后，作为第二个默认初始预设。

本版内置预设新增两个可开关选项：

- **小说模式**（叙事模式分组，默认关闭）：开启后把「小说作者 + 创作边界/机制/叙述原则 + `<plan>` 规划 + 只输出正文」这段指令插在提示词末尾（助理预填之前），限制回复格式。它与会话里的写作模式、XML 输出协议同时存在时可能冲突，接受程度由使用者判断。
- **时间地点**（固定设定分组，默认开启）：该条目就是预设里 `<story_scene><date>/<time>/<location>` 信息栏的唯一来源，抽出为可开关项；关闭后不再要求或推断故事时间地点，`[🦋美化]故事狀態欄` 卡片也就不会出现。

预设在展示阶段另有一条正则隐藏小说模式的 `<plan>…</plan>` 规划块（只影响展示，不改原始消息）。

预设以 SillyTavern `prompts` / `prompt_order` 导入导出，保留未识别字段及 `extensions`。固定动态标记包括人物描述、性格、用户身份、场景、示例、世界书前/后及历史；标记可以关闭。支持消息角色、相对历史深度、注入顺序、角色系统/后置指令覆盖、格式模板及 Assistant 预填。

生成请求的温度、Top P、回复上限以当前渠道的“生成参数”为准；导入预设中的原始采样参数会保留在导出数据中，但不自动覆盖渠道设置。

支持本预设用到的 `char`、`charIfNotGroup`、`user`、`lastUserMessage`、嵌套 `setvar` / `getvar` / `addvar`、注释和 `random`。变量在本次提示词编排中使用，不跨房间泄漏；本预设的“压缩相邻消息”扩展按原生相邻消息合并处理。原生合并不等同于 Tavern Helper 的全部整理规则。预设主动使用 `lastUserMessage` 时保留其重复引用语义。

DeepSeek 官方地址的请求若以 Assistant 预填结束，使用同域 Beta 前缀续写接口并为末条消息附 `prefix: true`。生成结果保留预填前缀。其他渠道保持各自兼容接口行为；模型是否接受预填仍需真实调用验证。

## 正则

预设页“正则”子页可启用、编辑、新增、删除与测试；变更随预设保存。支持用户输入 / AI 回复 / 世界书来源、展示与发送范围、编辑后运行、深度范围、裁剪、捕获组及查找宏替换。展示处理不改写原始聊天数据。

消息正文及展示正则生成的 HTML/CSS/JavaScript 使用本地 WebView 渲染；展示替换模板保留完整 HTML，并正常展开捕获组与宏，不再降级或清空行动卡片。placement、展示/发送、禁用、编辑和深度过滤保持原有语义。原生折叠行动选项仍保留，选择行动仅填入草稿，由用户点击发送。

## 角色卡正则与输出格式

- 角色档案 → 正则：规则随角色卡保存，只对该角色的消息生效，字段与预设正则一致（查找/替换、来源、展示/发送、编辑后运行、深度范围、裁剪、捕获组与查找宏）。展示处理不改写原始聊天；发送处理只作用于出站文本；世界书内容不套用角色正则。角色正则先跑预设展示/发送正则，再对该角色文本做二次处理。
- 导入导出：规则写入 CCv3 `data.extensions.regex_scripts`，导出时保留 `extensions` 其它键；导入缺 `id` 时自动补齐。备份/恢复沿用本地数据序列化，规则随角色卡一起保存。
- 角色档案 → 输出格式（`data.extensions.output_format`）：作为整段对话最后一条 system 指令发送，不依赖预设是否覆盖 `system_prompt`，适合约定结构化输出（如状态标签）。没有该字段的旧角色卡保持原行为。
- 情景状态栏：内置 Mio 角色卡约定每轮输出 `<status time="…" place="…" event="…" affection="…" />`，由角色卡展示正则渲染成 `<details>` 折叠卡片（时间 / 场景 / 事件 / 好感），默认收起；另有一条兜底规则处理 `<status>…</status>` 块形式，一条规则先剥掉包裹它的代码围栏。模型漏写标签时该页不出现状态栏，App 不伪造状态。

## 聊天模式

- `Story.mode` 为 `book`（阅读，默认）或 `chat`（聊天）；旧数据没有该字段时按阅读模式读取，不改写任何消息。
- 聊天会话使用第二个内置预设 `小猫之神 · Meowssiah 2.1.7`，并开启它的「聊天模式」选项：本轮只输出 `[月-日 时:分] 内容` 的短消息，1–5 条；解析器兼容旧 `<msg>` / `<pause/>`，并清理 `<game>`、`<options>`、`<summary>`、`<comment>`、`<w2g>`、`<think_nya>` 等外壳。取消「聊天模式」后按预设原本的小说格式回复。
- 「回到阅读 / 去聊天」打开另一种会话，不再就地转换；会话管理按聊天/阅读分组，首页「最近聊天」只列聊天会话。进入聊天会话会自动选中 Meowssiah 并勾选「聊天模式」，阅读会话不保留该勾选。
- 聊天模式下，预设的文风、字数、历史回顾、行动选项、场记卡与猫猫留言在出站提示词里自动停用；气泡按纯文本展示，不注入角色卡的输出格式（`output_format`）。需要完整排版时切回阅读模式。
- 角色档案可勾选「聊天专用角色」；角色页顶部「角色 / 聊天角色」切换，聊天名单内点卡片直接打开或新建聊天。标记写入 CCv3 `data.extensions.mio_chat_character`，随角色卡与本地备份往返；名单外角色仍可从长按菜单或首页「和谁聊天」进入聊天。
- 未实现：群聊、语音、图片/文件气泡、撤回、已读回执、跨进程聊天草稿。

## 明确边界

- 0.4.13 起内置卡片宿主兼容层：本地提供 Tavern Helper 常用接口、MVU 消息变量读取、`triggerSlash` 的本机发送/草稿/重生分支、`Mvu` 读写与 EJS 世界书模板。Tavern Helper 的远程 `import`、扩展管理、STscript 全量命令、跨页面/原生文件接口仍不执行；远程脚本不会联网下载。
- 消息仍可运行自身 DOM / JavaScript；内置桥只暴露 `send`、`draft`、`regenerate`、`writeVariables`、`toast` 五个窄接口，不暴露 API 密钥、文件或网络。`window.parent` 指向消息页自身，页面内提供隐藏的 `#send_textarea` / `#send_but` 兼容节点供卡片表单使用。
- 正则执行使用 Android / Java Pattern。支持常见 JavaScript 写法及 g/i/m/s/u 标记；不是完整 ECMAScript 正则运行时。无法编译的表达式会在编辑页标出，需修改后使用。
- 世界书支持常驻、关键词/次关键词筛选、区分大小写、关键词正则、递归与预算，并在发送前执行内置 Rhino EJS 模板。预算按字符估算；没有完整移植 SillyTavern 的 tokenizer、概率、sticky/cooldown、分组评分和所有插入位置扩展。
- EJS 兼容目标是卡片常用的 `getvar('stat_data')`、lodash 子集、条件/循环/表达式输出与 MVU JSON Patch；依赖完整 Node/Yarn、远程依赖、`include` 或浏览器 DOM 的模板会回退为纯文本。脚本执行错误不会中断发送。
- 未实现 CHARX 压缩包、多媒体资产下载、群聊、所有第三方宏或持久化全局脚本变量。
- API 密钥不进入本地导出备份；头像、角色卡与预设会进入用户主动导出的文件。

## 参考规范

- [SillyTavern Prompt Manager](https://docs.sillytavern.app/usage/prompts/prompt-manager/)
- [SillyTavern Regex](https://docs.sillytavern.app/extensions/regex/)
- [SillyTavern World Info](https://docs.sillytavern.app/usage/core-concepts/worldinfo/)
- [Character Card V3](https://github.com/kwaroran/character-card-spec-v3/blob/main/SPEC_V3.md)
- [DeepSeek 模型列表](https://api-docs.deepseek.com/api/list-models/)、[前缀续写](https://api-docs.deepseek.com/guides/chat_prefix_completion/)
- [Android Photo Picker 与所选图片授权](https://developer.android.com/training/data-storage/shared/photo-picker)


## 本地阅读与外观方案

- 每条用户或角色消息各一页，支持左右翻页、页内上下滚动、目录跳转及回到末页；新增消息自动跳页，流式更新不会反复抢走历史页。
- 右上角主菜单只有会话管理、世界书管理、角色卡编辑、阅读外观、记忆管理五项。用户身份和预设仍可由底部会话选项内进入故事设置。
- 阅读方案和本机导入的背景/字体属于本机偏好，不进入现有聊天 JSON 备份。方案中的头像始终取当前发送者；头像缺失时使用名字占位，不随机借用其他角色图片。
- 自选字体支持有效 TTF / OTF / TTC（40MB 以内），复制到应用私有目录；内置思源宋体七种字重随 APK 提供。页面级正文排版（字体、字号、行距、字距、字重、正文颜色、段距及首行缩进）由阅读方案固定，四侧留白仍按方案设置；普通 Markdown 正文由页脚守卫固定，模型 HTML 卡片保留自己的 `body` / `html` 配色与类选择器，不再被奶白正文覆盖。
- 消息脚本支持本地 DOM、事件、定时器、CSS 动画等；`远程素材与模块` 插件开启时允许 HTTPS 图片、字体、CDN 和 ES module，关闭时恢复网络拦截。内置桥只用于卡片面板与 App 的窄交互，不暴露密钥或文件；远程脚本可读取页面内容并发起网络请求，只应加载可信卡片。

- 围栏语言忽略大小写，取首个空白前的标记：`html/htm/html5/xhtml/svg` 按 HTML 渲染，`css/scss/less` 包为 style，`js/javascript/mjs/cjs` 包为 script。scss/less 不做预处理编译，mjs/cjs 不提供模块加载器；内容须为浏览器可直接执行的 CSS/JS。JS 中的 `</script` 会转义，避免提前闭合。
- 无语言围栏仅在去除首尾空白后以 `<` 开头，且满足以下任一条件时按 HTML 渲染：以 `<!doctype` 或 `<html` 标签开头；包含 style/script 开始标签；至少两个开始标签并包含结束标签。普通文本、CSS、JS、JSON 以及单独的 `<div>示例</div>` 仍显示代码。`xml/vue/python/kotlin` 等其他语言围栏不嗅探，保留转义代码，不提供 Vue 编译能力。
- CSS 作用域是整条消息页面，不是独立卡片；页面级正文排版由阅读方案通过 body 末尾守卫样式固定，覆盖 `body` / `html` 级同优先级全局排版规则，卡片内部的类选择器和局部颜色等仍可自定义。这不是完整 CSS 隔离，不覆盖更高特异性、内联或 `!important` 规则，也不拦截脚本后续新增样式。流式过程中使用增量 patch，组件可能直到生成结束的单次页面重载才初始化；结束重载可能重置滚动和交互状态。
- 内置 Tavern Helper/MVU/STscript 插件，不是完整 SillyTavern 宿主：`getChatMessages`、`getCurrentMessageId`、`setVariables`、`Mvu.getMvuData` / `replaceMvuData`、`eventOn` / `eventEmit`、`registerSlashCommand`、按钮事件、`triggerSlash` 可用；`triggerSlash` 覆盖常用命令、变量、管线与 `/if` 条件，未实现完整酒馆语言。远程 `import` 在 `远程素材与模块` 开启时执行；依赖 SillyTavern 父窗口、扩展管理页或 JS-Slash-Runner 专用 iframe 的脚本仍会明确报错。插件可在设置 → 插件管理逐项关闭。
- 0.5.2 起，卡片 `tavern_helper` 脚本在故事级宿主页的同源 runner iframe 中只执行一次；宿主提供 `#chat`、父窗口上的 `SillyTavern`/`TavernHelper`、`SlashCommandParser`/`SlashCommand`、世界书与脚本树等公共接口。卡片自己创建的悬浮 UI 会通过「✦ 卡片浮层」入口在最新回复页出现；每次进入故事的同一条加载提示只提示一次。`getTavernHelperVersion()` 上报 `3.4.17` 作为版本门槛的兼容级别，不代表实现了该版本的全部 API。
- Workshop：bootstrap、`/dymod` 注册、远程控制器与 `DaoyuanWorkshopAPI` 发布已在模拟器验证；0.5.3 起 `/dymod` 可从标题栏「卡片命令」入口触发，远端工坊界面能加载并显示 Connected。读卡仍在 `Read current character content` 阶段返回「角色在读取过程中改变」诊断，正则/脚本/世界书写回链路未完成。`道渊小手机` 的外链运行时（清单 + 固定提交 `import()`）已能加载；实体手机和长会话性能未验证。
- 0.5.3 起宿主提供 `tavern_events`、`generation_started` / `generation_after_commands` / `generation_ended` / `generation_stopped` 事件、`injectPrompts` / `uninjectPrompts`（按 `depth` 插入 `PromptEngine` 聊天历史，`once` 只消费一次）与 `eventMakeFirst` 顺序。注入内容参与本地提示词组装，但未做真实 API 端到端验收。`getContext().characterId`、`this_chid` 与 `getCurrentCharacterId()` 返回同一稳定卡 id，`characters` 同时支持下标与 id 取卡。
- 页面级内联脚本与故事级运行时不再共享同一个 JS 上下文：正文页只剩窄桥，依赖 `tavern_helper` 脚本直接挂在正文页全局变量上的卡片内联代码需要改为经窄桥/事件调用。这是会话级生命周期的取舍。
