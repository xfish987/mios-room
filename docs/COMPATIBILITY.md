# 0.2.0 SillyTavern 数据兼容

## 入口与数据

- 同一角色支持多会话。联系人已有会话时显示“继续会话”，恢复该角色最近打开/使用的会话；没有会话时才创建第一段故事。聊天室右上角“故事菜单 → 会话管理”可新建、切换、重命名、删除。新建沿用当前角色、用户身份和预设选项，不复制历史或记忆；删除仅影响所选会话，删除当前会话后切到剩余会话，没有剩余则返回列表。

- 设置 → AI 连接：内置 DeepSeek 模板，可新增多个自定义渠道。地址、模型、拉取后的模型列表、生成参数按渠道保存；密钥使用各渠道独立的 Keystore 加密记录。填写地址和 Key 后点击“拉取模型”，在下拉列表直接选择；不提供模型列表的渠道才使用“手动填写”。
- 设置 → 用户角色：创建、编辑多个身份并激活默认身份；新故事使用激活身份，已有故事在房间设置中单独切换。
- 联系人 → 导入角色卡：CCv3 / CCv2 JSON 和 PNG；编辑页采用 `name`、`description`、`personality`、`scenario`、`first_mes`、`mes_example`、`system_prompt`、`post_history_instructions` 等字段。
- 角色档案 → 世界书：内嵌 `character_book`，可导入世界书 JSON，编辑关键词、次关键词、常驻、启用、顺序、角色前/后位置及递归扫描。
- 角色档案 → 导出：标准 CCv3 JSON，或含 `ccv3` 与 `chara` 文本块的 PNG。导入 PNG 的图像保留；更换头像后导出使用新头像。保留未知角色扩展字段。
- 用户和 AI 角色均可“选择头像”。使用系统 Photo Picker / 老系统的文件选择器，由系统授予所选图片的读取权；取消选择或裁剪不更改原头像。选图后进入原生圆形预览裁剪器，可拖动、双指缩放、使用缩放滑杆、旋转 90° 和重置，点击“使用头像”后按预览区域保存 512px PNG。头像随后保存在应用本地数据，不依赖长期相册 URI 授权。

## 预设

内置用户提供的 `RONG × Rhea｜緋墨書房V8-1.json`，包含 77 个提示词和 8 条正则。安装升级时添加一次，不替换原聊天或用户自行编辑过的预设。房间设置选择此预设，输入区左侧滑杆图标展开/收起分组选项；选项覆盖按房间和预设隔离保存。

预设以 SillyTavern `prompts` / `prompt_order` 导入导出，保留未识别字段及 `extensions`。固定动态标记包括人物描述、性格、用户身份、场景、示例、世界书前/后及历史；标记可以关闭。支持消息角色、相对历史深度、注入顺序、角色系统/后置指令覆盖、格式模板及 Assistant 预填。

生成请求的温度、Top P、回复上限以当前渠道的“生成参数”为准；导入预设中的原始采样参数会保留在导出数据中，但不自动覆盖渠道设置。

支持本预设用到的 `char`、`charIfNotGroup`、`user`、`lastUserMessage`、嵌套 `setvar` / `getvar` / `addvar`、注释和 `random`。变量在本次提示词编排中使用，不跨房间泄漏；本预设的“压缩相邻消息”扩展按原生相邻消息合并处理。原生合并不等同于 Tavern Helper 的全部整理规则。预设主动使用 `lastUserMessage` 时保留其重复引用语义。

DeepSeek 官方地址的请求若以 Assistant 预填结束，使用同域 Beta 前缀续写接口并为末条消息附 `prefix: true`。生成结果保留预填前缀。其他渠道保持各自兼容接口行为；模型是否接受预填仍需真实调用验证。

## 正则

预设页“正则”子页可启用、编辑、新增、删除与测试；变更随预设保存。支持用户输入 / AI 回复 / 世界书来源、展示与发送范围、编辑后运行、深度范围、裁剪、捕获组及查找宏替换。展示处理不改写原始聊天数据。

消息正文及展示正则生成的 HTML/CSS/JavaScript 使用本地 WebView 渲染。Markdown 与 html/js/css 围栏也可渲染为对应内容；原生折叠行动选项仍保留，选择行动仅填入草稿，由用户点击发送。

## 明确边界

- 采用 SillyTavern 数据形式不代表复制其整个浏览器扩展平台。Tavern Helper、STscript、MVU 宿主接口和远程资源不执行；消息自己的 DOM / JavaScript 可以运行，但不提供 SillyTavern 宿主 API、原生桥、文件读取、联网或跨页面宿主访问。原始扩展保留，以便导回其他工具。
- 正则执行使用 Android / Java Pattern。支持常见 JavaScript 写法及 g/i/m/s/u 标记；不是完整 ECMAScript 正则运行时。无法编译的表达式会在编辑页标出，需修改后使用。
- 世界书当前支持常驻、关键词/次关键词筛选、区分大小写、关键词正则、递归与预算。预算按字符估算；没有完整移植 SillyTavern 的 tokenizer、概率、sticky/cooldown、分组评分和所有插入位置扩展。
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
- 自选字体支持有效 TTF / OTF / TTC（40MB 以内），复制到应用私有目录；内置思源宋体七种字重随 APK 提供。方案的颜色、字重、字号、缩进、字距、行距、段距及四侧留白用作正文基础样式；HTML 自身的显式 CSS 可以覆盖基础排版。
- 消息脚本支持本地 DOM、事件、定时器、CSS 动画等；外部网络、远程资源、WebRTC 网络连接、原生接口和本地文件访问关闭。依赖在线 CDN、SillyTavern 全局对象或其他扩展宿主的脚本不等同于普通本地 JS，不能宣称兼容。
