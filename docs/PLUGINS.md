# 插件系统设计（0.5.0）

## 魔女画匣

Android 版适配 [Witch Paintbox](https://github.com/Elainadesne/witch-paintbox/tree/f90b4ec) 的文本生图流程，默认关闭。在设置或会话菜单的插件管理中开启后，点「打开画匣」。支持 NovelAI 和 OpenAI 兼容图像接口，各自保存模型和地址，密钥按接口使用 Android Keystore 加密。

打开「插件 → 魔女画匣」后可直接绘制，或使用当前聊天模型提炼画面描述。会话内可切换回复，勾选一个或多个正文行后一次提交，每行单独出图；不选行时放在文末。接口与密钥在「绘图服务设置」中配置。队列按提交顺序逐张绘制，支持取消等待、失败重试和返回阅读时继续绘制。队列在应用进程内保存。成功图片保存在手机本地，图库可查看当前回复或全部图片，并将同一位置的旧图重新用于原回复。旧版文末插图和试绘也能在图库中看到。原文版本发生变化时不会把旧插图挂到新版本。

## 0.5.4 修复记录

工坊快照依赖正则与脚本目标的 avatar 等于宿主角色 ID，0.5.4 已对齐并以本地控制器验证。工坊安装和跨重启写回仍未验收。


## 结论：不直接装载 SillyTavern 扩展

Tavern Helper 是浏览器扩展，依赖 SillyTavern 的 DOM、扩展宿主、事件总线、聊天 DOM 与设置存储。把它的 `manifest.json` 或源码原样塞进 App 的 WebView 不能工作，也不安全。卡里的 `data.extensions.tavern_helper.scripts` 是「卡片自带脚本」，不是可安装扩展包。

Mio’s room 的做法是：**内置等价能力的原生插件 + 一个受控的兼容宿主**，让卡片脚本按它熟悉的 API 运行，而不是假装能安装 ST 扩展。

## 龙血玄黄·数据库

聊天与阅读页从「三点 → 插件 → 龙血玄黄·数据库」进入。记忆表、收藏、原文、来源校验、整理任务、召回记录和模型配置共用原有本地记忆库。设置里的插件卡可修改默认开关和模型，聊天里的开关控制当前会话。收藏可在关闭召回时保存。

存档按角色卡 ID 隔离。同一角色的会话可以选择已有存档；恢复旧备份时，按来源会话的角色拆分曾混用的存档。消息长按可复制、分享、收藏整段或选区。收藏默认置顶，来源失效后保留摘录供查看。向量按配置的模型指纹参与混合召回，未配置时使用本地关键词排序。

总结模型可以在「记忆模型」里从已连接渠道的模型列表中选择（地址和密钥随所选渠道），也可以改用独立的总结服务并从该服务拉取模型列表；同一页可以查看实际发送的总结提示词。整理时某个片段总结失败会先跳过，继续整理后面的片段，失败的片段按退避稍后重试，不会因为一段失败挡住整条队列。

表格维护和辅助填表参考上游 1.3.10，Android 版使用 Kotlin 和 Compose。上游酒馆脚本 API、全部表格模板与导入导出格式尚未适配。[上游项目](https://github.com/AlbusKen/shujuku/tree/8a66a78)

## Prompt Template/提示词模板

此插件默认开启，沿用本地世界书 EJS 条件和变量渲染。在生成前，`<%- await getwi(null, '名称') -%>` 可按条目名称读取本角色世界书，包含专供引用、未独立激活的条目。《道渊》5.5.7 的仙界与玄天界控制条目共有 16 处此类引用。关闭插件后跳过包含模板的条目，普通世界书继续生效。

当前适配范围为本地世界书；上游的异步扩展 API、跨书读取、提示注入指令及回复后处理尚未实现。[上游项目](https://gitlab.com/zonde306/ST-Prompt-Template)

## 插件模型

每个插件有固定清单（`PluginManifest`）：

- `id`：`tavern-helper` / `mvu` / `stscript` / `remote-assets` / `shujuku`
- `name`、`version`、`description`
- `capabilities`：`card-scripts`、`variables`、`slash-commands`、`network`
- `defaultEnabled`：默认开启；用户可在设置 → 插件管理关闭
- 状态保存在 `Settings.pluginStates`，不随聊天/备份写入任何密钥

内置插件包括「龙血玄黄·数据库」、「Prompt Template/提示词模板」和以下四个兼容插件。

1. **Tavern Helper 兼容宿主**（`tavern-helper`）
   - 在消息页注入 `TavernHelper` / `SillyTavern` / `Mvu` / `toastr` / lodash 子集。
   - 读取卡片 `extensions.tavern_helper.scripts` 中 `type=script`、`enabled=true` 的脚本，以 `<script type="module">` 注入。
   - 远程 `import`（jsdelivr 等）由 WebView 的 ES module 加载器执行；需要同时开启「远程素材与模块」插件和网络权限。
   - 只暴露窄桥：`send` / `draft` / `regenerate` / `writeVariables` / `toast`；不暴露密钥、文件或任意原生调用。

2. **MVU 变量引擎**（`mvu`）
   - 原生读取 `<UpdateVariable>` / `<update>` 的 JSON Patch，维护 `Story.variables`。
   - 以 `Mvu.getMvuData` / `replaceMvuData`、`getChatMessages(...).data.stat_data` 暴露给面板。
   - 关闭后不解析、不注入变量桥，面板读到空对象。

3. **STscript 解释器**（`stscript`）
   - 支持卡片/面板常见的命令与管线：`/send`、`/sendas`、`/sys`、`/comment`、`/trigger`、`/gen`、`/continue`、`/setinput`、`/setvar`、`/getvar`、`/addvar`、`/incvar`、`/decvar`、`/if`、`/else`、`/endif`、`/echo`、`/pass`、`/delay`、`/random`、`/pick`、`/message`、`/messages`、`/delete`、`/hide`、`/unhide`。
   - `||`、`|` 管线；变量与 `{{getvar::}}` 宏；错误以 toast 提示，不静默。
   - 不承诺 STscript 100% 语义（闭包、子管线、所有扩展命令），但不再只认三个命令。

4. **远程素材与模块**（`remote-assets`）
   - 关闭时：保持旧的离线策略（`blockNetworkLoads=true`，CSP `default-src 'none'`，外部图片/字体/CDN 403）。
   - 开启时：`blockNetworkLoads=false`；CSP 允许 `https:` 的 img/style/font/script/connect/media；外部 CDN、Google Fonts、卡片远程图片正常加载。
   - WebView 导航仍限制在消息页内；`window.open`、文件访问、原生权限不开放。
   - 插件管理页明确提示：远程脚本可读取页面内容并发起网络请求，只应加载可信卡片。

## 注入顺序

1. 页面 `<head>` 先注入经典脚本：`window.__MIO__` 数据 + `tavern-bridge.js` 基础 API。
2. 卡片自身的 HTML/CSS/脚本照旧在 body 中执行。
3. 若 `tavern-helper` 开启，再注入卡片 `tavern_helper` 脚本（`type=module`），它们可使用步骤 1 的全局 API。
4. 若 `mvu` 开启，桥接 `getChatMessages().data.stat_data` 指向 `Story.variables`。
5. 若 `stscript` 开启，`triggerSlash` 走解释器；关闭时只保留 `/send`、`/setinput`、`/trigger` 三个安全命令。

## 分页阅读里的注入范围（0.5.1）

阅读页是一页一条消息、每页一个 WebView。卡片的 `tavern_helper` 脚本是**故事级** UI（引擎、悬浮控制台、事件监听），把它们挂到每一页会让每次翻页都重新 import CDN、重新初始化、重新弹 toast，并重复挂载悬浮层。

因此：

- 窄桥（`tavern-bridge.js` + `window.__MIO__`）仍在每页注入，历史页里卡片自带的 HTML/内联脚本照常可点击、可用 `triggerSlash`。
- 卡片的 `tavern_helper` 模块脚本**只在带有卡片标记的页面**注入：该页消息正文里出现了内联 `<script>`，且不在流式生成中。纯文字正文页（包括最新一页）不挂载这些脚本，因此不会在正文页上重复弹「挂载完成」「版本不兼容」或复挂悬浮层。
- `toastr` 按故事去重：App 把「这段故事最近 90 秒已经提示过的文案」通过 `recentToasts` 传给页面，重复文案不再弹第二遍（页面内的气泡与原生 Snackbar 都不再重复）。
- `getTavernHelperVersion()` 上报 `3.4.17`。这是版本门槛用的兼容级别：MVU 运行时（MagVarUpdate）低于该版本会弹「版本不兼容」并可能跳过初始化，而它实际调用的接口本宿主已经提供。宿主仍然是常用子集实现，缺的接口会明确报错，不代表实现了 3.4.17 的全部 API。

## 会话级卡片运行时（0.5.2）

0.5.1 用「只在带卡片标记的页面挂载」避免翻页重跑，但纯文字页和最新回复页就再也看不到卡片悬浮 UI。0.5.2 改成故事级运行时：

- 打开一段故事时只创建一个宿主 WebView：它持有 `SillyTavern`、`TavernHelper`、`#chat` 和会话数据。卡片的 `tavern_helper` 脚本在同源 runner iframe 中执行一次；runner 的父窗口就是宿主，因此 `window.parent.SillyTavern`、`#chat` 与父窗口检查成立。
- 翻页、开关悬浮层不会重建脚本上下文；新消息与 MVU 变量通过 `window.__mioUpdate(data, events)` 推送，用户消息、完成回复、变量变化各只发一次事件。
- 宿主页的 `MutationObserver` 检测卡片自己创建的可见悬浮元素；检测到后，最新回复页出现「✦ 卡片浮层」入口。打开后宿主 WebView 覆盖阅读器，显示卡片原有的悬浮球/面板；原生「收起卡片」按钮和系统返回键可关闭。宿主在收起时保持挂载（透明、禁用触摸），所以引擎与监听继续存活。
- 通知按「进入一次故事」去重：`ToastLedger` 为每次进入生成令牌，同一条「挂载完成」在本次进入内只提示一次；退出后下一次进入重新允许。`toastr` 仍保留 90 秒兜底窗口用于没有入口令牌的窄桥页面。
- 页面级窄桥继续按消息页注入，供卡片内嵌 HTML 面板使用；页面里未注册的斜杠命令可经 `MioHost.slash` 转交给故事级运行时（例如卡片面板调用 `/dymod`）。

### 公共能力与 Workshop

宿主补齐的是 SillyTavern 的公共契约，不是给《道渊》写专用分支：

- 顶层与 `getContext()` 都暴露 `SlashCommandParser` / `SlashCommand` 构造函数形态（`commands`、`addCommandObject`、`fromProps`），`initializeGlobal(name, value)` 真正发布全局。
- `#chat` 隐藏 DOM 节点、`getCurrentChatId`、`getCurrentCharacterId/Name`、`getCharWorldbookNames`、`setCurrentCharLorebooks`、`getWorldbookNames`、`loadWorldbook`、`createOrReplaceWorldbook`、脚本树与 `extensionPrompts`。
- 本地提供 `https://mio.local/version` 与 `https://mio.local/api/worldinfo/get`（POST，返回当前角色的 ST 形状世界书）；开启远程素材时 `frame-src` 允许 `https:`，Workshop 的远程控制器 iframe 才能获得非 `null` 源并完成 `postMessage` 握手。

### 外链运行时与注入提示词（0.5.3）

- `道渊小手机` 的“版本清单 → 固定提交运行时”链路现在能真正跑起来：清单 fetch 与 `import()` 都走 WebView 网络，失败原因是宿主缺能力而不是 CDN 不可达。补齐的是通用契约，不是给某张卡写分支：
  - `tavern_events`（真实 ST 事件名）并挂到 `TavernHelper.tavern_events`；`GENERATION_STARTED` / `GENERATION_AFTER_COMMANDS` / `GENERATION_ENDED` / `GENERATION_STOPPED`、`MESSAGE_SENT` / `MESSAGE_RECEIVED`、`MESSAGE_UPDATED`、`MESSAGE_SWIPED`、`CHAT_CHANGED` 等。
  - `eventMakeFirst` 真正排在普通监听器之前（宿主自己维护顺序，不依赖 DOM 捕获阶段的顺序保证）。
  - `injectPrompts(prompts, { once })` / `uninjectPrompts(ids)`：支持 `position: "in_chat"` + `depth` + `role`，返回 `{ uninject }`。宿主在发送前触发 `GENERATION_AFTER_COMMANDS`，读取注入内容后交给 `PromptEngine`，按 `depth` 插入聊天历史；`once` 注入只消费一次。
  - `SillyTavern` 顶层静态面：`extensionSettings`、`chatMetadata`、`loadWorldInfo`、`saveWorldInfo`、`saveChat`、`registerMacro` / `unregisterMacro`、`getCharacterCardFields`、`callGenericPopup`、`POPUP_TYPE` / `POPUP_RESULT`、`ToolManager`、`saveSettingsDebounced`、`getCurrentLocale`、`getChatCompletionModel` 等。
  - lodash 子集扩到 MVU 运行时实际用到的集合（`intersectionBy`、`mergeWith`、`omit`、`range`、`times`、`union`、`remove`、`escape`、`size`、`isDate`、`keyBy`、`groupBy` 等）。
- 角色身份统一：`getContext().characterId` / `this_chid` 与 `getCurrentCharacterId()` 返回同一个稳定卡 id，`characters` 既可按下标也可按 id 取到同一张卡（工坊按 `characters[characterId]` 取卡）。
- 体验修复：收起卡片后宿主 WebView 不再参与触摸分发。此前它虽然 `isEnabled=false`，仍会吞掉标题栏按钮、故事菜单与输入框的点击。
- 卡片命令入口：标题栏 ✦ 列出 `registerSlashCommand` 注册的命令（名称、别名、说明），也支持手输斜杠命令。`/dymod` 已能从 UI 触发；是否弹出悬浮层仍由卡片自己的 DOM 决定。
- 仍未完成：Workshop 读卡在 `content-projection` 阶段返回 `character-changed`（界面 “The character changed while reading”，诊断 `Error code: host-incompatible / Reason: character-changed`），写入链路（正则/脚本/世界书写回）尚未实现。已排除宿主 id 抖动与角色对象身份问题，详见 `HANDOVER-UNFINISHED-0.5.3.md`。


## 插件管理页

设置 → 插件管理：

- 卡片式列出四个内置插件：名称、版本、能力、开关、说明。
- 远程素材插件附带网络警告；关闭后立即影响新打开的消息页。
- 页面底部显示「插件为 App 内置兼容实现，不安装 SillyTavern 扩展」。
- 不提供任意 URL 安装第三方扩展的入口；避免把未审计的扩展代码塞进宿主。

## 数据与兼容

- `Character.tavernHelperScripts`：保存卡片自带的 `tavern_helper` 脚本，导入导出保留；内置卡在升级时补齐。
- `Settings.pluginStates`、`Settings.allowRemoteContent`：默认开启四项；用户关闭后持久化。
- `Story.variables`：MVU 状态，跟会话走，不进 API 请求。
- 旧数据默认值保持兼容，不使用 destructive migration。

## 验收

- 两张内置卡的面板图片（远程）在开启远程素材后正常显示；关闭后恢复离线占位。
- 卡片 `tavern_helper` 脚本被注入并执行；控制台/日志能看到模块加载结果。
- 面板 `triggerSlash('/send ...')`、`/setvar`、`/if` 管线可用；不支持的命令 toast 提示。
- 设置 → 插件管理可开关四项；重启后状态保留。
- 单元测试、`assembleRelease`、模拟器真实 DeepSeek 聊天通过。

## 实现状态（0.5.0）

- 插件管理页已落地：四张内置卡、开关持久化在 Settings.pluginStates，默认开启。
- 远程素材插件开启时 CSP 允许 https:，WebView 不再 blockNetworkLoads；本地 mio.local 字体/图标仍由 App 提供；关闭后恢复原离线策略。
- 卡片 tavern_helper.scripts 已保存到 Character.tavernHelperScripts，并在消息页以 type=module 注入；内置卡升级时补齐脚本。
- 依赖宿主全局：jQuery、Vue 3、Zod（页面里同时挂 window.z 与 Zod 4 的 z.z 形态）、js-yaml、lodash 子集、TavernHelper / SillyTavern。
- STscript 解释器覆盖上述常用命令和动态注册命令；/sendas、/sys、/comment、/delete 等会改写**当前消息页缓存**，不会持久化回 App 会话；需要持久化发送时请用 /send。
- 已知限制（0.5.3）：Workshop 读卡在 `Read current character content` 阶段报「角色在读取过程中改变」，快照与正则/脚本/世界书写回未完成；卡片命令需要卡片自己注册，且只在本次会话内有效。注入提示词已接入 `PromptEngine` 并在桥测试中覆盖，但没有真实 API Key，未做端到端生成验收。`道渊小手机` 的外链运行时可以加载，但远端清单/提交不可达时仍会回退失败。页面级内联脚本与故事级运行时不共享 JS 上下文，依赖正文页全局变量的卡片内联代码需要改为走窄桥/事件。部分卡片的过场动画/全屏启动页依赖特定 iframe 高度，可能在阅读页中出现裁切。
