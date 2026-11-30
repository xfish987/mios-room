# 开发预览验收

## 0.5.4 修复记录

缓存控制器与真实卡侧适配器读取内置《道渊》v5.5.7，离线回归返回非空 snapshot。运行 node scripts/qa/workshop-snapshot.mjs 可复验。MockWebServer 已收到带有 system 注入且位置正确的请求。完整工坊页面、保存后重启及真实供应商请求仍待验收。


## 0.5.3 外链运行时、注入提示词与卡片命令入口（2026-11-26）

- 背景：`道渊小手机` 日志报 `CDN 外链运行时加载失败`。排查结论：CDN 本身可达（`gcore/testingcf.jsdelivr.net` 的 5.8 MB 运行时、`cdn.daoyuan.mayuworld.com` 的 workshop/term 模块都能 200），真正原因是运行时 import 后**在求值阶段抛错**——它要求 `injectPrompts` + `tavern_events.GENERATION_AFTER_COMMANDS`，宿主没有。
- 桥补齐：
  - `tavern_events`（真实 ST 事件名）与 `TavernHelper.tavern_events`；`GENERATION_*`、`MESSAGE_*`、`CHAT_CHANGED`、`APP_READY` 等常量。
  - `injectPrompts(prompts, { once })` / `uninjectPrompts(ids)`，支持 `in_chat` + `depth` + `role` + `should_scan`，返回 `{ uninject }`；`getExtensionPrompt` / `setExtensionPrompt` 改为同一份注入表。
  - `eventMakeFirst` 由宿主自己排序（真实 DOM 在 document 目标上不保证捕获先于冒泡）；监听器不再依赖 DOM 派发，`emit` 先按顺序调用再派发 `CustomEvent`。
  - `SillyTavern` 顶层静态面（`loadWorldInfo`、`saveSettingsDebounced`、`registerMacro`、`getCharacterCardFields`、`ToolManager`、`callGenericPopup` 等），角色列表同时支持下标与卡 id 取卡；`getContext().characterId` / `this_chid` 与 `getCurrentCharacterId()` 统一。
  - lodash 子集扩到 MVU 运行时实际使用的集合（`intersectionBy`、`mergeWith`、`omit`、`range`、`times`、`union`、`remove`、`escape` 等），`_.intersectionBy is not a function` 已消失。
- 生成链路：发送前宿主触发 `GENERATION_AFTER_COMMANDS`，桥在下一 tick 通过 `MioHost.injected` 回传注入内容；`MioViewModel.send` 经 `CardSession.GenerationInjections` 收集（2.5 秒上限）后交给 `PromptEngine.build`，按 `depth` 插入历史，`once` 只消费一次；生成结束调用 `__mioGenerationEnded` 触发 `GENERATION_ENDED` 并清理。
- 触摸：收起卡片后宿主 WebView 不再参与 `dispatchTouchEvent`。此前 `isEnabled=false` 的 WebView 仍会消费点击，导致标题栏、故事菜单与输入框点不动。
- 卡片命令入口：标题栏 ✦（`testTag card-commands`）列出卡片注册的命令与说明，也支持手输斜杠命令；`/dymod` 从 UI 触发。
- 单元测试：`.\gradlew.bat --no-daemon :app:testDebugUnitTest` 通过，191 项 / 0 失败（新增 `PromptEngine` 注入深度、`CardSession` 命令解析/注入解析/收集器）。
- 桥测试：`node scripts/test-tavern-bridge.cjs` 通过；新增 `tavern_events`、注入 once 语义、`eventMakeFirst` 顺序、命令上报、`characters` 双索引断言。
- 构建：`.\scripts\build-release.ps1 -LocalSigning` 通过：191 项单测、`assembleRelease`、`lintRelease`（0 errors / 40 warnings）；v2 签名通过，证书 SHA-256 仍为 `82d7121a…142e`。
- 交付包：`release/mios-room-0.5.3-release.apk`，91,383,474 字节，SHA-256 `0edf7048450a34e5eca5161a62f31d9b534c469362999f0512cac590ce0eefe5`。
- 模拟器（emulator-5554，Android 36，release 0.5.3 / versionCode 27）：
  - 《道渊》阅读页不再出现 `[道渊小手机] CDN 外链运行时加载失败`；`道渊玉简`、Workshop 控制器、`__DaoYuanWorkshopTavernBridge__` 均加载。
  - 标题栏 ✦ 打开「卡片命令」，列出 `/dymod`（`output/qa/0.5.3-01-card-commands.png`）。
  - 执行 `/dymod` 后打开卡片浮层可见远端工坊：`Configuration · Connected`、`Read character` 按钮（`output/qa/0.5.3-03-workshop-panel.png`）。
  - 读卡仍失败。界面复制的诊断载荷（工坊「Copy failure details」）：`Error code: host-incompatible`、`Operation: tavern_capture_snapshot`、`Stage: content-projection`、`Reason: character-changed`、`Outcome: not-modified`、`Tavern Ledger: not-read`。debug 版 logcat 对应 `WorkshopTavernHostError: Workshop Tavern session character changed`。
  - 已排除：CDN/CSP/iframe origin（界面 `Connected`）、宿主 id 抖动（CDP 在 runner 与宿主分别包裹 `getCurrentCharacterId`，两次读卡都返回 `card-daoyuan-5-5-7`）、`characters[characterId]` 取卡（已加 id 键）、`context.character` 与 `characters[0]` 的对象身份（在 runner 与宿主都把两者改成同一实例并稳定跨调用，错误依旧）。因此该判定来自工坊自己的 `content-projection`，不是宿主读数。
  - 顺带修正：`getContext().character` 现在与 `characters[characterId]` 是同一个实例，且同一会话内跨调用稳定；`getCharacter()` / `getOneCharacter()` 仍返回副本。这是与 SillyTavern 对齐的保真修复（未解决读卡失败）。
  - 收起卡片后阅读器恢复可点，入口重新出现（`output/qa/0.5.3-04-closed.png`）。
- 未验证 / 边界：注入提示词的真实 API 端到端生成（本机无 API Key）；Workshop 快照与正则/脚本/世界书写回；`道渊小手机` 远端清单不可达时的回退；实体手机、长会话、多卡并发。MVU 读角色卡世界书仍报 `无法读取角色世界书"当前世界书"`（宿主 `loadWorldInfo` 已存在，形状可能与 MVU 期望不一致），卡片面板自身仍可用。

## 0.5.2 会话级卡片运行时与 Workshop 公共能力（2026-11-26）

- 实现：阅读器每段故事只创建一个卡片宿主 WebView；宿主持有 `#chat`、`SillyTavern` / `TavernHelper`，同源 runner iframe 执行卡片 `tavern_helper` 脚本。翻页、打开/收起悬浮层不重建脚本上下文。
- 会话更新：`__mioUpdate(data, events)` 推送消息与 MVU 变量；`CardSession.events()` 按消息 id 去重，新用户消息只发 `sent`，完成回复只发一次 `received`，流式占位不会提前触发。
- 通知：`ToastLedger` 改为「故事 + 进入令牌」维度；同一进入内同文案只记录一次，退出时清理，下一次进入重新允许。无令牌的窄桥页面仍使用 90 秒兜底窗口。
- 悬浮 UI：宿主用 `MutationObserver` 检测卡片自己创建的可见元素；最新回复页显示「✦ 卡片浮层」入口。打开后宿主覆盖阅读器，显示卡片原有悬浮球/面板；原生「收起卡片」按钮与系统返回键关闭。收起时 WebView 透明且禁用触摸，JS 上下文继续存活。
- 页面级脚本：移除按页面挂载 `tavern_helper` 模块脚本的逻辑；页面窄桥保留，未注册的斜杠命令经 `MioHost.slash` 转交故事级运行时。
- Workshop 公共能力：补齐顶层/`getContext()` 的 `SlashCommandParser` / `SlashCommand`（函数形态、`commands`、`addCommandObject`、`fromProps`）、`#chat`、`initializeGlobal(name, value)`、`getCurrentChatId`、`getCurrentCharacterId/Name`、世界书读写、脚本树、`extensionPrompts` 与持久化空实现；本地提供 `/version`、`/api/worldinfo/get`；开启远程素材时 `frame-src` 放行 `https:`。
- 单元测试：`.\gradlew.bat --no-daemon :app:testDebugUnitTest` 通过，186 项 / 0 失败。新增 `CardSessionTest` 5 项（事件去重、宿主/runner 文档契约、会话脚本树与通知令牌、entry ledger、故事级脚本列表）。
- 桥测试：`node scripts/test-tavern-bridge.cjs` 通过；新增公共 API、`initializeGlobal`、脚本树、`/dymod` 转交断言。
- 构建：`.\scripts\build-release.ps1 -LocalSigning` 通过：186 项单测、`assembleRelease`、`lintRelease`（0 errors / 40 warnings）；v2 签名通过，证书 SHA-256 与前序版本一致 `82d7121a…142e`。
- 交付包：`release/mios-room-0.5.2-release.apk`，91,378,662 字节，SHA-256 `51f61dbb900469da926acbdb5997129543b66a31a2668373b9e704d07619702c`。
- 模拟器（emulator-5554，Android 36，release 版 0.5.2 / versionCode 26）：
  - 《魔法少女》：最新回复页出现「✦ 卡片浮层」入口（`output/qa/0.5.2-01-latest-floating.png`）；点开后点悬浮球，GM 面板正常展开（`output/qa/0.5.2-02-card-panel.png`）；「收起卡片」后入口恢复（`output/qa/0.5.2-03-closed.png`）。
  - 翻页与重进故事未再出现每页重复加载；通知去重由 `CardSessionTest` 覆盖，实际 toast 3 秒自动消失，截图未捕获常驻文案。
  - 《道渊》：面板页正常；会话运行时加载 Workshop bootstrap、`/dymod` 注册、远程控制器与 `DaoyuanWorkshopAPI` 发布（debug 版 logcat 验证）。快照抓取仍报 `Workshop Tavern session character changed`；卡片没有可见的 Workshop 启动按钮，需 `/dymod` 触发。
- 未验证 / 边界：实体手机；长会话与多卡并发；Workshop 的正则/脚本/世界书写回链路；`道渊小手机` 外链 CDN；远程 CDN 不可达时的降级观感。页面级内联脚本与故事级运行时不再共享 JS 上下文，依赖 `tavern_helper` 脚本直接挂在正文页全局变量上的卡片内联代码需要改为走窄桥/事件。

## 0.5.1 分页阅读：卡片脚本不再每页重跑（2026-11-26）

- 现象（用户 12:14 反馈）：阅读页每翻一页都「重新加载并提示」；《魔法少女》正文页顶上有「MVU 变量框架需要酒馆助手版本不低于 3.4.17」与「v23.8.6 挂载完成，引擎全功率运转。」两条 toast，底部还有同文案的 Snackbar。正文页本身没有任何 HTML 面板。
- 根因 1：阅读器一页一条消息、每页一个 WebView，`BookMessagePage` 给**每一页**都挂了卡片的 `tavern_helper` 模块脚本（该卡 4 个脚本 ≈260 KB，另含 jsDelivr 上的 MVU 运行时与 zod 工具），所以每次翻页都会重新 import、重新初始化引擎、重新弹提示并在正文页复挂悬浮 UI。
- 根因 2：`getTavernHelperVersion()` 上报 `3.4.0`，MVU 运行时的 `checkMinimumVersion('3.4.17')` 每次都弹「版本不兼容」；该检查只 toast，不阻断，属于误报。
- 根因 3（同轮发现的手势回归）：0.5.0 把触摸判定写成 `interactive = bridgeJson.isNotBlank()`，只要注入窄桥就吞掉横向手势，导致**所有故事的滑动翻页失效**（此前版本会做 `elementFromPoint` 命中测试）。
- 修复：
  - `PluginManifests.mountsCardScripts(...)`：卡片模块脚本只在**消息正文里带内联 `<script>` 的卡片页**挂载，且该页不在流式生成中；纯文字正文页（含最新一页）只保留窄桥与自己的内联内容。
  - `ToastLedger` + `window.__MIO__.recentToasts`：同一故事 90 秒内已提示过的文案不再弹第二遍（页面内 toast 与原生 Snackbar 都静音）；`toastr` 重复文案直接返回。
  - `getTavernHelperVersion()` 改报 `3.4.17`，消掉 MVU 版本门槛的误报；宿主仍是常用子集实现，缺的接口会明确报错。
  - 翻页手势恢复为 DOM 命中测试（`input/textarea/select/button/a/[onclick]/[role=button]/[data-no-page-swipe]`、`touch-action:none`、`cursor:pointer` 才算交互区域）。
- 单元测试 181 项通过（0 失败）：新增 `cardScriptsMountOnlyOnPagesThatCarryCardMarkup`、`toastLedgerQuietsRepeatsWithinAStoryOnly`，并断言 `TavernBridge.json` 带 `recentToasts`。`node scripts/test-tavern-bridge.cjs` 增加重复 toast 与版本号断言，通过。
- 模拟器（emulator-5554，Android 36，覆盖安装 0.5.0 → 0.5.1）：
  - 《魔法少女》01/03、02/03、03/03 来回滑动：翻页正常、三页都没有 toast/Snackbar、也没有 MVU 版本警告；03/03 首屏即正文（`output/qa/0.5.1/01-history-page-clean.png`、`02-latest-page-clean.png`、`03-page-one-clean.png`）。
  - 《道渊》01/03 的卡片面板仍正常渲染（「使用需知与规则 / 世界书与助手说明」页签可切换）；该页仍会提示 Workshop 需要真实酒馆宿主，属既有边界（`04-card-panel-ok.png`）。
  - 《道渊》03/03 正文页不再出现 Workshop 提示（`05-prose-page-clean.png`）。
- 构建：`scripts/build-release.ps1 -LocalSigning` 通过（testDebugUnitTest 181 项 + assembleRelease + lintRelease；Lint 0 errors / 39 warnings），v2 签名校验通过，证书 SHA-256 与 0.3.1–0.5.0 一致：`82d7121a…142e`。
- 交付包：`release/mios-room-0.5.1-release.apk`，91,342,862 字节，SHA-256 `84697c65c5f9b45e7e3d027f41bc34625015138f0dcdb42115dcfa1961a355d5`。
- 安装：`adb install -r` 覆盖 0.5.0（同签名），数据与四段故事保留；`dumpsys` 为 versionName 0.5.1 / versionCode 25。
- 未验证：实体手机；卡片级悬浮 GM 面板（无内联脚本的正文页不再挂载，设计上如此）；远程 CDN 不可达时的降级观感。

## 0.4.12 小猫之神预设、聊天模式与聊天角色（2026-11-26）

- 第二个内置预设「小猫之神 · Meowssiah 2.1.7」：保留原作者 SoliUmbra 的免费传播声明；原 `<<<|catgodml|…>>>` `menu` / `radio` 指令转成 App 的 `optionName` / `optionGroup` / `optionExclusive`，删除 SPreset 工具调用、`<think_nya>` 工具协议、远程扩展与外部上传；marker 改为 App 标准 id，`<options>` 改为 `<w2g>`。
- 新增「聊天模式」选项（尾部 depth 0）：社交网络私信前提，逐行 `[月-日 时:分] 内容`、1–5 条、不写旁白；开启时文风 / 字数 / 视角 / 转述 / 内心 / 历史回顾 / 行动选项 / 场记卡 / 猫猫留言 / 古风在出站提示词中停用，取消勾选恢复预设原本状态。聊天格式指令固定为最后一条 system 指令。
- 新增「古风写作模式（晋江古风·仙侠笔调）」，位于「历史回顾」之前，与主文风组互斥。
- 聊天会话打开时自动选择 Meowssiah 并勾选「聊天模式」；阅读会话写入显式关闭覆盖，`chatMode()` 同时要求 `mode=chat`。取消勾选后聊天房间改为单气泡小说格式，不再丢弃 summary/options/comment 内容。
- 旧「细语 · 聊天模式」预设删除；`bundledPresetVersion=19` 把旧聊天会话迁到 Meowssiah、补上聊天选项、把旧预设选项键清掉；绯墨书房仍为第一个内置预设。
- 角色档案新增「聊天专用角色」；角色页新增「角色 / 聊天角色」切换，聊天名单内点卡片打开最近聊天或新建聊天；角色卡 CCv3 `extensions.mio_chat_character` 与本地备份往返保留标记。
- 单元测试 143 项通过（0 失败）：覆盖预设 marker/选项分组/古风与聊天条目位置、聊天提示词过滤、聊天格式为最后指令、阅读模式忽略聊天条目、聊天关闭保留小说块、流式未闭合块、独立思考块、时间戳独占一行、预设导出导入往返、legacy 预设迁移、聊天角色标记往返。
- 真实 DeepSeek `deepseek-v4-pro` 聊天抽测：第一轮回复为 `[11-26 02:31]` + 「还在，二楼理书。你过来吧，门没锁。」；发现模型把时间戳单独放一行时气泡里残留时间戳，已改为解析前合并「独占一行的时间戳 + 下一行正文」，并补单测。复测气泡显示 `Mio · 02:31`，正文拆成「还在，二楼理书。」「你过来吧，门没锁。」两条，无时间戳残留（`output/qa/chat-from-roster.png`）。
- 覆盖升级 0.4.11 → 0.4.12：首页 1 段相遇 / 1 段对话保留；聊天会话自动变为 Meowssiah 且「聊天模式」开关为开；预设列表为绯墨书房 + Meowssiah，无「细语 · 聊天模式」。
- 聊天角色名单：角色档案勾选「聊天专用角色」并保存后，联系人页出现「角色 1 / 聊天角色 1」切换；聊天名单显示徽标与「1 位聊天角色 · 1 段聊天」，点卡片直接打开已有聊天（`output/qa/roster-chat.png`、`output/qa/chat-from-roster.png`）。
- 取消「聊天模式」：标题变为「小说格式 · deepseek-v4-pro」，同一条回复改为单气泡保留全文（`output/qa/chat-off.png`）；重新进入聊天后标题恢复「聊天模式」，开关自动回到开。
- 构建：`assembleRelease` 通过；Lint 0 errors / 38 warnings（新增 Compose clickable 的可访问性提示）；v2 签名校验通过，证书 SHA-256 与 0.3.1–0.4.11 一致。
- 交付包：`release/mios-room-0.4.12-release.apk`，88,208,430 字节，SHA-256 `90e6532529beac495a9507ceec1bf3dd8921478d86f54572268acdb25e8b4827`。
- 未验证：实体手机；Meowssiah 全部选项的真实模型组合；长会话性能；备份恢复演练。

## 0.4.10 空回复恢复与消息菜单（2026-11-18）

- 新增 `ChatMessageActions` 纯函数：只有最后一条用户消息或最后一条消息允许重新生成，空消息列表/无用户消息返回 false。
- 聊天模式用户气泡接入 `combinedClickable`，长按与点按都打开原消息菜单；生成中仍禁止打开。
- 单元测试 122 项通过（新增 `ChatMessageActionsTest` 5 项：无回复、空错误回复、正常末条回复、更早消息、空会话）。
- Debug 与 release 编译通过；release Lint 0 错误 / 27 警告；签名 v2 通过，证书 SHA-256 与 0.3.1–0.4.9 一致。
- 模拟器（长期签名 0.4.10 包，会话 = 两条用户消息 + 一条正常回复 + 一条 `status=error` 空回复）：
  - 无对方气泡时，长按/点按最后一条用户气泡弹出「编辑 / 存为记忆 / 重新生成这条回复 / 删除」。
  - 长按更早的用户气泡只显示「编辑 / 存为记忆 / 删除」，不提供重新生成。
  - 长按旧回复可删除；编辑用户消息并保存后气泡更新。
  - 截图：`output/qa/0.4.10/01-user-bubble-menu.png`、`output/qa/0.4.10/02-empty-reply-no-bubble.png`。
- 点击「重新生成这条回复」已验证会进入 `vm.send(..., regenerate = true)`；模拟器无 API Key，实际生成与错误提示的真机验证未覆盖。
- 交付包：`release/mios-room-0.4.10-release.apk`，88,151,515 字节，SHA-256 `82d8745d2ec05e52e9dadf606d8a020b92a3d8c22ddf69999bb2fc2929b171a0`。

## 0.4.9 存档删除/合并与前台维护（2026-11-17）

- 新增 `removeArchive()`、`mergeArchives()` 纯函数：删除会移除存档记忆/片段并解绑会话；合并会重绑 `archiveId`、按内容哈希去重记忆、按 `sourceHash` 去重片段并把重复片段的记忆映射到保留片段。
- 单元测试 115 项通过：新增「合并去重并重绑会话」「删除解绑会话与记录」两组断言。
- 会话打开后每 10 分钟前台维护一次（归档 → 整理或补索引）；不做后台任务，遵循仅显式联网的约定。
- UI：存档面板新增「合并」「删除」，合并弹窗列出其他存档及条数，删除弹窗说明会关闭绑定会话的长期记忆。
- 交付包：`release/mios-room-0.4.9-release.apk`，88,151,519 字节，SHA-256 `663329ba717fdcb2796e5285bd87020cc0d7ead83d9ab915f649c2a1bd014abf`。
- 未验证：删除/合并对话框的模拟器点按（纯函数与编译已验证）。
- **App 内 GLM 端到端已通过（2026-11-17 补测）**：向量 Key 保存后重启仍显示「已保存」，17 条记忆写入 512 维向量，fingerprint 为 `https://open.bigmodel.cn/api/paas/v4/embeddings|embedding-3|512`（`output/qa/0.4.9/01-vectors.png`）。
- 备注：先前「Key 未保存」是模拟器自动化在保存前按了返回键，编辑页被关闭导致丢弃；不是应用缺陷。

## 0.4.8 记忆存档制与进入会话补齐（2026-11-17）
 记忆存档制与进入会话补齐（2026-11-17）

- 数据：新增 `MemoryArchive`、`Story.memoryArchiveId`，`Memory`/`MemorySegment` 增加 `archiveId`；空 `archiveId` 回落 `storyId`，旧库无需迁移。
- 单元测试 113 项通过：新增「跨会话共享存档召回」「旧记录回落 storyId」。
- 模拟器：`雨后的书店` 启动记忆后创建「存档 1」；「归档并整理 · AI」把 6 条原文归档为 2 个片段，并生成摘要/事件/事实（数据库确认全部带 `archiveId`）。
- 「选择存档 / 重命名 / 启动记忆 / 关闭」入口已接入记忆管理顶部面板；新会话默认关闭。
- 打开启用记忆的会话会触发增量归档；有待整理片段时自动整理，否则补索引。
- GLM 向量：API 层直连 `embedding-3` 512 维成功；App 内本次未完成键值保存，界面 0 条向量，端到端待验收。
- 交付包：`release/mios-room-0.4.8-release.apk`，88,151,519 字节，SHA-256 `8347c3b7a0d3dc6b0688297f97871ffeeff8509021516dace3260716d1839620`。
- 未验证：App 内 GLM 端到端；存档删除/合并；后台定时整理。

## 0.4.7 两种文风与长期记忆完善（2026-11-17）
 两种文风与长期记忆完善（2026-11-17）

- 绯墨书房：`mio-classical-style-v1` 重写为晋江古风·仙侠笔调，新增 `mio-jinjiang-style-v1`（晋江文风），两条都在「主要文风（选一开启）」组内、互斥单选；升级时原地刷新这两条。
- 真实 DeepSeek 抽测（阅读模式）：开古风后正文为半文半白古风；开晋江后 system prompt 含「晋江言情笔调」，正文为精致言情写法（`output/qa/0.4.7/14-classical.png`、`21-jinjiang-reply.png`）。
- 记忆管理新增「总结表」页签：按片段聚合摘要 / 事实 / 来源 / 状态，可查看该段总结（`30-memory-overview.png` 打开后的页签）。
- 概览新增自动整理开关与「距下次自动归档还差约 N 字符」；实测显示 1826 字符。
- 代码：章节参与索引、`recallCount` 生效并加单测、异常回退预算统一、缺总结 key 不再中断索引、故事设置显示手动/总结/事实数量、新建会话继承 `memoryEnabled`。
- 会话记忆持久化：在记忆管理开启后数据库为 `memoryEnabled: true`（`与 Lin 的聊天 · 1`）。
- GLM 向量：`https://open.bigmodel.cn/api/paas/v4/embeddings`、`embedding-3`、512 维直连验证成功（2 条向量，`prompt_tokens=12`）。
- 111 项单元测试通过；Lint 0 errors / 27 warnings；签名校验。
- 交付包：`release/mios-room-0.4.7-release.apk`，88,135,135 字节，SHA-256 `cd0e7fac7c3ed7120dac0b4d8e2ff2b253faa9d26461b6341a781b720381ddb7`。
- 未验证：GLM 向量在 App 内端到端（仅在 API 层验证 + 代码路径检查）；重启后开关的 UI 复检（数据库已确认持久化）；后台定时整理（设计上不做）。

## 0.4.6 会话切换、预设锁定与先回应（2026-11-17）
 会话切换、预设锁定与先回应（2026-11-17）

- 模式切换改为会话切换：`latestSession()` 取同角色、同类型里最近的一段；不存在则新建。实测从聊天「回到阅读」打开了新建的阅读会话，数据库里原聊天仍为 `mode=chat, preset=mio-chat-v1`，新会话为 `mode=book, preset=rong-rhea-v8`（`output/qa/0.4.6/10-back-to-reading.png`）。
- 聊天预设锁定：`withCurrentBundledPreset` 启动时把历史聊天会话的预设修正为 `mio-chat-v1`；故事设置里聊天会话只列聊天预设。单元测试 `chatStoriesAreLockedToTheChatPreset`、`latestSessionPicksTheMostRecentOfEachKind`。
- 「先回应」条目放在 chatHistory 之后、节奏提醒之前；结尾提醒补「先回答对方这一条，不要答非所问」。真实 DeepSeek：问「明天几点关门」→「明天我轮休，不开。」（`12-relevance.png`）。
- 多条气泡闪烁：生成时已显示过的回复不再在结束时重播（`streamedIds`），只有未展示过的才逐条揭示。
- 110 项单元测试通过；Lint 0 errors / 27 warnings；签名校验。
- 交付包：`release/mios-room-0.4.6-release.apk`，88,118,507 字节，SHA-256 `45b04c761a52452a52c1bc459dcc0d6febc4b60164bd7e82df8d62d41145c8d1`。
- 未验证：气泡闪烁未逐帧录屏；相关性受模型影响。

## 0.4.5 会话管理、键盘与历史重放（2026-11-17）
 会话管理、键盘与历史重放（2026-11-17）

- 会话管理改为「聊天 / 故事」页签，按钮随页签切换新建类型；实测 1 段聊天 / 0 段故事时页签数量正确，空分区显示提示（`output/qa/0.4.5/14-manager-tabs.png`、`20-manager-final.png`）。
- 聊天页根布局加 `imePadding`：键盘弹出后输入栏位于键盘上方（`10-keyboard.png`）。
- 新建聊天（会话管理、角色卡开始聊天两条路径）均为 0 条消息：数据库 `与 Lin 的聊天 · 3 | msgs=0`，界面显示「还没有消息。先发一句…」（`21-new-chat-empty.png`）。
- 历史重进不重播：`initialIds` 记录进入会话时已存在的消息，仅本次新增的最后一条 assistant 消息逐条揭示；历史气泡间的输入中圆点只在该动画期间出现。实测重进 Lin 会话后一次性看到 4 轮共 4 个气泡、无残留圆点（`31-enter-after.png`）。
- 预览文本去掉 `[月-日 时:分]` 前缀（`ChatBubbles.preview`），卡片与列表不再显示时间戳。
- 单元测试 109 项通过；Lint 0 errors / 27 warnings；签名校验通过。
- 交付包：`release/mios-room-0.4.5-release.apk`，88,118,239 字节，SHA-256 `91951616028689df7d9236fc4c38d6b67a88dc3989fff54a98b7b83f8ba78d26`。
- 未验证：逐帧动画时序（只做了进入后截图与 UI 树核对）；真机键盘高度差异。

## 0.4.4 聊天模式：多条提示词、带日期时间戳与情绪节奏（2026-11-17）
 聊天模式：多条提示词、带日期时间戳与情绪节奏（2026-11-17）

- 预设拆成 6 条普通条目（身份 / 时间与连续性 / 人格化表达 / 情绪与条数 / 怎么发 / 示例）加 depth 0 的节奏提醒；`forbid_overrides` 让角色卡自带的系统提示与后置指令在聊天模式下不能覆盖这些条目。
- 时间戳改为 `[月-日 时:分]`，界面只显示时间；解析兼容旧的 `[时:分]` 与 `<msg>`。历史发给模型前由 `ChatBubbles.withDates` 补齐日期，模型能拿到真实日期。
- 新增聊天时间线：`chatTimeline` 由 `Story.created` 与最后一条消息时间算出「认识第几天 / 距上次几天」，`{{chat_day}}`、`{{chat_gap}}`、`{{lastchat}}`、`{{time}}`、`{{date}}` 注入提示词；界面不出现日期控件。
- 单元测试 109 项（0 失败）：新增日期时间戳解析与跨天停顿、历史补日期、第几天/隔几天、跨天语气注入、角色系统提示不覆盖聊天条目。
- 模拟器实测：把「与 Lin 的聊天」起始日调到 3 天前、最后一条调到 1 天前，真实 DeepSeek 回复 `[11-17 18:18] 星期二，你睡懵了？`，气泡标签只显示 18:18；上一轮「就昨天没聊」体现跨天语气。
- 覆盖安装 0.4.3 → 0.4.4 保留聊天、角色与密钥；`bundledPresetVersion` 16；Lint 0 errors / 27 warnings；签名校验通过。
- 交付包：`release/mios-room-0.4.4-release.apk`，88,118,239 字节，SHA-256 `34b5b62bf19199f0a2815e91454381e977cfd5afd09f2fa46e0eeabf25aa557b`。
- 未验证：实体手机；长会话性能；备份恢复演练；Embedding / 记忆摘要真实调用；跨时区。

## 0.4.3 聊天底栏与模式预设（2026-11-17）

## 0.4.2 聊天条数在 1–3 之间变化（2026-11-17）

- 修正 0.4.1 的机械感：句数只决定上限（最多 3 条），每条消息自身的节奏决定落在 1、2 还是 3 条；同一段文字在不同消息上得到不同条数，短单句仍只有一条。`splitInto` 按句均匀分组，组内句子不会被截断。
- 单元测试 102 项通过（0 失败）：新增「同一段文字在 8 个 seed 下条数不固定且都在 1–3」「按句均匀分组」「单句不拆」「无拆分标记时保持原样」。
- 真机（simulator `mios_release_qa`，同一会话）：14:14 显示 2 条、14:16 与 14:18 各 1 条，同一屏内条数不同（`output/qa/0.4.2/13-mio-varied.png`）。
- 新建角色开箱即用：在联系人里只填名字新建 `Lin`（无描述、无开场白、无正则、无预设绑定），长按 → 开始聊天即创建 `与 Lin 的聊天 · 1`（preset `mio-chat-v1`）；连续三轮真实 DeepSeek 回复均为 `[18:04]/[18:06]/[18:08] …` 的第一人称单句，各自一条气泡（`09-lin-reply.png`、`12-lin-longer.png`，数据库核对 6 条消息、每轮 1 行）。
- 覆盖安装 0.4.1 → 0.4.2 保留聊天、角色与渠道密钥；release Lint 0 errors / 27 warnings，签名校验通过。
- 交付包：`release/mios-room-0.4.2-release.apk`，88,116,867 字节，SHA-256 `d8605033b6076fdefba0c46b71dd8b01078772485d927e923de4c9cdba39e889`。
- 未验证：真机上多条气泡逐条动画的观感；长会话性能；实体手机；备份恢复演练；Embedding / 记忆摘要真实调用。

## 0.4.1 聊天模式：分行协议与第一人称（2026-11-17）

- 协议改为「一行一条消息、行首故事时间」：模型输出 `[18:04] 在。`，解析器按行切分并把时间作为气泡标签；同一行内的多句话按句拆成 2–3 条，短句保持 1 条。设计见 [CHAT_MODE.md](CHAT_MODE.md)。
- 单元测试 102 项通过（0 失败）。新增/更新：时间行首解析与标签、时间差停顿（0/2–4 分钟/更久）、单行两句拆分与短句保持、`<msg>` 兼容、长段落回退、阅读模式去掉时间戳（展示管线实测）、预设刷新只替换我们自己的旧版本、用户改过的预设保留。
- 模拟器：覆盖安装 0.4.0 → 0.4.1 保留聊天会话与渠道密钥；`bundledPresetVersion` 9，内置聊天预设自动换成新版（旧版 `main` 会识别后替换，用户编辑过的保留）。
- 真实 DeepSeek（deepseek-v4-pro）：模型输出 `[14:18] 还温着，刚续过水。我在看一本旧版的《雨天的书》，正好读到写秋雨的那段。`，应用按句拆成 2 条气泡并显示 14:18（`output/qa/0.4.1/70-two-bubbles.png`）；短单句回复保持 1 条；同一会话里连续三轮都按此规则渲染。
- 交付包：`release/mios-room-0.4.1-release.apk`，88,116,867 字节，SHA-256 `75e43866bcb43d0ad9a559e04ab69d524b857ba8d9260fd8940f24b9f398dbdc`，证书与 0.3.x/0.4.0 一致。
- 未验证：真机上多条气泡逐条出现动画的观感；长会话性能；实体手机；备份恢复演练；Embedding / 记忆摘要真实调用；跨会话时间线一致性（时间戳由模型给，不做校验）。

## 0.4.0 聊天模式（2026-11-17）

- 设计与边界见 [CHAT_MODE.md](CHAT_MODE.md)。本版新增 `Story.mode`（`book`/`chat`）、首页「最近聊天」区、角色长按「开始聊天」、会话管理分组、会话内模式切换，以及捆绑预设「细语 · 聊天模式」（`mio-chat-v1`）。
- 单元测试 97 项通过（0 失败），新增 `ChatModeTest` 覆盖：`<msg>`/`<pause/>` 解析与停顿、无标签回退、流式未闭合气泡、聊天预设要求短消息、`<msg>` 只在展示阶段隐藏、聊天提示词包含角色信息且不含 RONG 的 XML 协议、`Story.mode` 旧数据默认值、捆绑预设补齐一次且幂等。
- 模拟器 `mios_release_qa` 仪器测试 17 项：0 失败，1 项真实 API 用例按设计跳过；release Lint 0 errors / 27 warnings；release 构建与签名校验通过。
- 覆盖安装验证：0.3.5（含聊天会话与 DeepSeek 渠道密钥）直接安装 0.4.0，数据保留；`dumpsys` 为 versionName 0.4.0 / versionCode 10。
- 设备交互：首页「最近聊天 · 1 段对话」卡片与 ＋ 选择角色（`output/qa/0.4.0/23-home-chat-section.png`、`28-home-scrolled.png`）；聊天房间头部、时间分隔、气泡、模型标签与输入栏（`25-chat-bubbles.png`）；会话右上角菜单含「切换到阅读模式」（`30-menu-with-switch.png`）；切换后按阅读模式渲染且 `<msg>` 标签不显示（`31-book-mode.png`）。
- 真实 DeepSeek 抽测：聊天会话发送消息后，回复为单条 `<msg>…</msg>`（49 字，无 `<status>` 状态标签），数据库原始文本与气泡渲染一致；切回阅读模式由预设展示正则去掉标签。本轮模型选择只发 1 条，2–3 条连发与逐条动画尚未在真实模型上观察到。
- 交付包：`release/mios-room-0.4.0-release.apk`，88,116,863 字节，SHA-256 `6ef270805414d3f6f520aaa31dbbb583301c2ba1a306b86084c67cf1a1cf37d4`，证书与 0.3.x 一致。
- 发布：已推送 main 并创建 tag v0.4.0 与 GitHub Release：https://github.com/xfish987/mios-room/releases/tag/v0.4.0
- 未验证：多气泡（2–3 条）真实模型行为与逐条出现动画的观感；聊天模式下的长会话性能；实体手机；备份导出/恢复演练；Embedding / 记忆摘要真实调用。

## 0.3.5 绯墨书房：小说模式与时间地点开关（2026-11-17）

- 预设调查结论：`RONG × Rhea｜緋墨書房 V8-1` 的提示词末尾是 `📜寫作模式 V8`（id `881044e5…`），其后只有助理预填 `🩸RONG｜K3奪舍預填`；新选项条目插在两者之间。故事时间/地点的唯一来源是 `📍故事場景信息 V5`（id `43f8a625…`），它同时用 `{{addvar::rong_story_protocol::,STORY_SCENE_INFO}}` 登记协议，`<story_scene>` 的视觉卡片由正则 `[🦋美化]故事狀態欄` 渲染；该条目原先落在「其他设定」分组里，已自动是选项，但名字是条目名。
- 预设资产改为 79 条提示词、9 条正则：新增 `✍️小说模式`（`mio-novel-mode-v1`，默认关闭，optionName「小说模式」，分组「叙事模式」）与 `[✍️小说模式] 隐藏规划标签`（`plan` 块只在展示阶段隐藏）；`📍故事場景信息 V5` 补上 optionName「时间地点」并归入「固定设定」。
- 升级路径：`withCurrentBundledPreset` 升到 v4，按 id 补齐缺失条目/正则；仅当场景条目的内容与内置一致时才改名到「时间地点」，用户改过的条目不动。模拟器从 0.3.4 覆盖安装 0.3.5 后拉取数据库核对：场景条目 `optionName=时间地点 / group=固定设定`、小说模式条目 `enabled=false`、`mio-novel-plan-hide` 正则已存在、`bundledPresetVersion=4`。
- 设备交互：会话选项里可见「固定设定 → 时间地点」（默认开）与「叙事模式 → 小说模式」（默认关），截图 `output/qa/0.3.5/21-options-scene-visible.png`、`output/qa/0.3.5/22-novel-mode-on.png`；打开小说模式后数据库记录 `story.options["rong-rhea-v8"]["mio-novel-mode-v1"]=true`。
- 单元测试 90 项通过（0 失败），新增用例覆盖：预设条目/正则计数、两个新选项的默认状态与位置、开关后提示词包含/不含对应内容、`<plan>` 只在展示阶段隐藏、v2→v4 增量升级保留用户编辑与旧消息。
- 仪器测试 17 项：0 失败、1 项真实 API 用例按设计跳过；Lint 0 errors / 27 warnings；release 构建与签名校验通过。
- 交付包：`release/mios-room-0.3.5-release.apk`，88,065,753 字节，SHA-256 `21b1c6d22eed1ab6ea4f897542db94c149130b4d6bea79e838bdcb22d85ed34c`，证书与 0.3.3/0.3.4 一致。
- 未验证：小说模式在真实模型下的实际遵从与排版效果（本轮未重新注入 API key）；实体手机；备份导出/恢复演练；Embedding / 记忆摘要真实调用。

## 0.3.4 最终包：角色卡正则、输出格式与 Mio 情景状态栏（2026-11-17）

本节记录在 0.3.4 发布前的最后一轮增量；上一节 0.3.4 记录的是同一版本的中间构建（仅含正文 HTML 渲染修复），最终包的哈希与测试计数以本节为准。

- 单元测试 86 项全部通过（0 失败 / 0 错误 / 0 跳过），新增 `CharacterRegexTest` 9 项与 `BundledMioCardTest` 4 项，覆盖：角色正则先预设后角色、展示不改写原文、禁用/来源/深度过滤、promptOnly 只影响出站、CCv3 `extensions.regex_scripts` 往返与其它扩展键保留、备份往返、旧 JSON 缺字段兼容、Mio 状态标签渲染为折叠面板、围栏与块形式兜底、角色输出格式作为最后一条 system 指令注入。
- 模拟器 `mios_release_qa` 仪器测试 17 项：0 失败、1 项真实 API 用例按设计跳过（设备内无凭据）。
- 角色档案新增「正则」页：模拟器打开角色卡编辑，可见 3 条 Mio 情景状态正则、启停开关、编辑/删除与「新增角色正则」入口（截图 `output/qa/0.3.4/42-character-regex-tab.png`）。角色卡档案页新增「输出格式 · output_format」字段。
- 新开场白：清空数据后首次启动，首页与阅读页展示重写后的 Mio 开场（秋雨闭店前半小时、坏伞、正山小种、二楼清单），截图 `output/qa/0.3.4/41-new-mio-greeting.png`；旧安装迁移路径另见 `BundledMioCardTest`。
- 情景状态栏（真实模型输出）：在模拟器用 DeepSeek 临时测试 key 完成拉取模型（返回 `deepseek-flash`、`deepseek-v4-pro`）与两轮真实生成。首轮生成时角色卡尚未注入输出格式，模型没有输出状态标签；补充 `output_format` 后再次生成，正文之后出现折叠面板，收起态显示「情景 秋夜 20:48 / 好感 58」（`50-status-panel.png`），点击展开显示时间、场景「杭州青石巷·拾页书店一楼柜台」、事件与好感（`53-status-expanded3.png`）。临时 key 验收后已随卸载移除，未写入仓库、文档或截图。
- 交付包：`release/mios-room-0.3.4-release.apk`，88,063,941 字节，SHA-256 `0b62de73f35e2102409541030d105ccedf4401193691c9d6813db2158eb4e87f`；证书与 0.3.3 一致，v2 校验通过。
- 覆盖升级：已安装 0.3.3 release 包并在阅读页写入草稿 `upgrade-marker-034`，`adb install -r` 覆盖安装 0.3.4（未卸载）后版本号更新、草稿保留（`output/qa/0.3.4/08-upgrade-draft-preserved.png`）。
- 离线 smoke：4 项通过（阅读与会话选项、离线创建角色并重启保留、预设编辑无脏标记、AI/记忆设置入口）。
- 未验证：Embedding / 记忆摘要的真实供应商调用（本轮只有聊天 key）；实体手机；发布设备上的备份导出/恢复演练；异机密钥恢复。
- 过程说明：模型漏写状态标签时该页不显示状态栏，App 不伪造状态；当前只会「有则渲染、无则留白」。
- 发布：已推送 `main`（`dc9415a`）并创建 tag `v0.3.4` 与 GitHub Release，附件为 `mios-room-0.3.4-release.apk` 与 `.sha256`：https://github.com/xfish987/mios-room/releases/tag/v0.3.4 。

## 0.3.4 正文 HTML/CSS/JS 渲染（2026-11-17）

以下为调用方已真实构建并验证的记录；本次发布文档与 QA 定位修订未运行 smoke 或构建。

- 版本：versionName 0.3.4、versionCode 8；aapt2 校验 APK 元数据为 `versionCode='8' versionName='0.3.4'`。
- 交付包：`release/mios-room-0.3.4-release.apk`，88,063,941 字节；SHA-256：`7a500d0581a9fc5c20b244d1bcb71ef559b2be0c9ae49ea7efa3deb5424ad29d`。
- 沿用 0.3.1–0.3.3 本机长期 RSA 4096 签名，与 0.3.3 证书一致；证书 SHA-256：`82d7121a689afb1743b0efb969a94ad923151f38edb01080e12d9598e1af142e`。APK Signature Scheme v2 校验通过，支持同签名覆盖安装、不清数据。
- `scripts/build-release.ps1 -LocalSigning` 真实执行成功，内含 `:app:testDebugUnitTest :app:assembleRelease :app:lintRelease`。单元测试 73 项全部通过，0 失败、0 错误、0 跳过，含新增 `InlineHtmlRenderingTest` 8 项。release Lint：0 errors、27 warnings，与历史同类提示一致。
- 模拟器 `mios_release_qa` 仪器测试 17 项全部通过；新增 3 项后 `BookReaderTest` 共 11 项（原有 8 项 + 新增 3 项），整套复跑两轮 11/11。
- 首次冷启动整套运行时，`centerTapExpandsBodyAndRestoresBarsWithoutLosingScroll` 有 1 次失败（滚动断言）；单独复跑 3/3 通过，随后整套复跑 2 轮全绿。此项属于既有 flaky，首次失败未计作通过，也未因复跑成功而省略。
- 新增 3 条仪器测试覆盖：无语言围栏 HTML 渲染为 UI（无 `pre>code`、CSS 生效、脚本执行）；流式结束后 DOMContentLoaded 生效；真实内置预设「行動選項」卡片渲染，正文颜色仍为 `rgb(51,34,51)`，body 字体仍含 `RoomReader`。
- 卸载模拟器原有 debug 签名包后，安装 0.3.4 release 包成功。冷启动首页、点「继续故事」进入阅读页、会话选项 sheet（RONG × Rhea 预设选项可见）、设置页均可打开。`dumpsys package` 显示 versionName 0.3.4 / versionCode 8；此为重装验收，不是保留旧数据的覆盖升级。
- 覆盖升级（调用方本轮真实完成）：模拟器已安装 0.3.3 release 包，在阅读页草稿框输入 `upgrade-marker-034` 后，执行 `adb install -r release/mios-room-0.3.4-release.apk` 覆盖安装（未卸载）；升级后 `dumpsys package room.mios.app` 显示 `versionName=0.3.4`、`versionCode=8`，阅读页草稿 `upgrade-marker-034` 仍保留。截图：`output/qa/0.3.4/08-upgrade-draft-preserved.png`。
- 离线 smoke（调用方本轮真实完成）：在已安装 0.3.4 release 包的模拟器 `mios_release_qa` 上，以飞行模式执行 `python scripts/smoke-android.py`，退出码 0；`output/qa/smoke-results.json` 记录 4 条通过结果：Offline reader and prompt options open；Character created offline and survived process restart；Unmodified preset exits without false dirty warning；AI and embedding settings accessible offline。截图证据位于 `output/qa/`：`01-home-offline.png`、`02-reader-offline.png`、`03-options-offline.png`、`04-story-settings.png`、`05-contacts.png`、`06-character-persisted.png`、`07-settings.png`、`08-ai-settings.png`、`09-memory-settings.png`、`10-preset-editor.png`。
- 卡片截图：`output/snapshots/book-real-preset-card.png`、`output/snapshots/book-unlabelled-html.png`、`output/snapshots/book-stream-widget.png`。
- release 装机截图：`output/qa/0.3.4/01-home.png`、`output/qa/0.3.4/02-home-fresh.png`、`output/qa/0.3.4/03-reader.png`、`output/qa/0.3.4/04-options.png`、`output/qa/0.3.4/05-settings.png`。
- 原始输出：`output/release-034-build.txt`、`output/verify-unit-tests.txt`、`output/verify-instrumented.txt`。
- 未验证：真实 AI API（release 包内没有可用密钥，未发起真实请求）；实体手机；异机密钥恢复。备份导出/恢复演练本轮未重做。

## 0.3.1 本机签名交付（2026-11-04）

- versionName 0.3.1、versionCode 5；65 项单元测试全部通过，debug / release APK 构建通过。Lint debug 0 错误 / 27 警告，release 0 错误 / 28 警告。
- 新交互专项通过：点击正文中间隐藏上下栏并扩大正文，再次点击恢复；滑动位置保留；流式连续 8 次更新保留网页及首段节点、不强制跳动，并可继续手动滑动；`#### *文字*` 渲染为包含斜体的四级标题。
- Android 15 模拟器全套最初 13 项有 1 项新测试断言失败（原生惯性滚动未结束）；修正测试等待惯性结束及小数滚动值解析后，新流式用例单项通过。其余原有用例在该轮通过，真实 API 用例跳过。
- 最后一轮直接运行全套 13 项：11 项通过、1 项 JavaScript 回调等待超过 5 秒、1 项真实 API 用例跳过。超时发生在两个模拟器并发期间，此 JavaScript 用例此前两轮通过；未将末次全套结果宣称为全部通过。用户要求尽快释放内存后已关闭全部本轮 Gradle / Kotlin JVM 与模拟器，没有继续重跑。
- APK 使用独立长期 RSA 4096 签名，apksigner 校验通过；证书 SHA-256 见 `LOCAL_SIGNING.md`。签名包 SHA-256：`3a365e70580c9e13616896120ee4165f18e580b9150fdd157bae124d1a2e19dc`。
- 本轮没有使用真实 API，没有实体手机或长期签名 APK 的安装/升级验收；独立 release 验收模拟器在完成安装前按用户要求关闭。未进行异机密钥恢复演练。
- APK 和校验文件在 `release/`；交互截图与直接运行记录在 `output/qa/0.3.1/`；两目录均不进入 Git，APK 可作为 GitHub Release 附件留档。

## 0.3.0 发布准备复核（2026-11-04）

- versionName 0.3.0，versionCode 4；本轮本机 debug APK 构建成功，不能作为正式签名包。
- `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug` 通过：64 项单元测试，0 失败；Lint 0 错误，仍有 EXIF 安全 API、Compose 风格和依赖更新提示。
- `:app:connectedDebugAndroidTest` 通过：12 项中 11 项通过；opt-in 真实 API 测试在全套运行中按设计跳过。备份/恢复与首页横幅编辑单项均独立复跑通过。
- 真实 API 单项：DeepSeek 聊天与摘要、智谱 embedding 索引、混合召回和缓存复用通过；密钥由隐藏输入临时注入，测试结束后凭据被测试删除，临时传输文件清理。密钥未写入仓库或测试报告。
- `LongMemoryRunnerTest` 补正 MockWebServer 使用的 TLS 地址，测试固定连接 `127.0.0.1` 并匹配证书 SAN；退避、重试与关键词超时回退通过。
- 当前 Room schema 仍为 v1 单 JSON 文档；已在 `RELEASE_READINESS.md` / `MIGRATION.md` 定义非破坏迁移、备份恢复和 release 签名门槛。
- 尚未生成长期 release keystore，也未进行实体手机验收或正式签名升级安装；因此尚未产出或发布 0.3.0 release APK。

## 首版交付收尾复核（2026-11-03）

- 交付版本保持 0.2.0 开发预览，不将其改标为正式生产版。
- 重新执行 assembleDebug、testDebugUnitTest、lintDebug 成功（现有任务命中缓存）；测试报告 37 项、0 失败/错误，Lint 0 错误、6 警告。
- release APK 与构建 APK 的 SHA-256 一致，apksigner 验证通过；成功覆盖安装至 emulator-5554。
- 重跑 smoke-sessions.py 通过：同角色多会话切换与草稿隔离、联系人继续最近会话、重命名与删除后回到其他会话。
- 本轮 GitHub Actions 查询返回 HTTP 404，无法确认远端 CI 结果，不宣称 CI 通过。
- 未进行真实 API、真机或生产签名验收；其他功能沿用下方既有验收记录。

## 0.2.0 本轮复核（2026-11-03）

- 本轮增加多渠道模型拉取与下拉选择、CCv3 卡与世界书、内置 RONG 预设和正则编辑、用户身份激活、头像选择裁剪、单角色多会话。
- 单元/HTTPS 模拟接口覆盖实际 RONG 77 条提示词及 8 条正则往返、变量展开、关键词递归、前后置指令、示例角色、CCv3 PNG/JSON 未知字段保留与 CRC、模型列表路径/鉴权/错误脱敏、DeepSeek 预填协议、渠道参数隔离、最近会话选择和裁剪几何边界。
- `scripts/smoke-experience.py` 已在飞行模式完成独立渠道保存与切换、身份激活并重启保留、房间 RONG 选项及重启保留、预设正则编辑入口、角色世界书创建及重启保留。
- `scripts/smoke-sessions.py` 已完成房间内新建/切换、草稿隔离、重命名、联系人继续最近会话、删除当前会话后回到其他会话。
- `scripts/smoke-avatars.py` 已完成系统所选图片授权、用户和 AI 角色圆形预览裁剪、旋转及滑杆缩放、确认保存、重启保留；取消再次选图会保留原头像。
- 通过 Android 原生文档选择器实际导出 PNG 和 JSON，并重新导入导出的 PNG；校验导出 PNG 为 512×512、各块 CRC 有效、含 `ccv3` / `chara`，且 `ccv3` 数据与导出的 JSON 一致。
- 构建、37 项单元/HTTPS 模拟测试通过；Lint 无错误，仍有资源/Compose 风格、旧系统 Exif 接口等非阻断提示。
- 安装包：`release/mios-room-0.2.0-preview.apk`，14,357,513 字节；SHA-256：`62294f8e807258e710a4eeef4c590b2ed7b88cd36c576ba7cd40a4c45a9c77d3`。开发签名，可覆盖同签名 0.1.0 预览。
- 所有交互截图、日志及 JSON 结果仅保存于本机 `output/qa/`，不提交仓库。
- 仍未使用真实 DeepSeek / 智谱账号进行付费请求验收；模拟接口通过不能替代真实供应商验收。兼容边界见 [COMPATIBILITY.md](COMPATIBILITY.md)。

---

## 0.1.0 初始验收

日期：2026-11-03。环境：本地 JDK 21 / Android SDK 36；Android 15 模拟器 `moonreaderN_test`。未使用用户 API 密钥，没有生产 API 费用。

## 已完成

- `:app:assembleDebug :app:testDebugUnitTest :app:lintDebug` 成功。
- 16 项测试：12 项提示词/记忆规则，4 项本地 HTTPS 模拟 API。
- 覆盖会话选项隔离及互斥、最新用户消息不重复、历史裁剪、历史相对注入深度、导入条目顺序、向量空间隔离与余弦计算。
- HTTPS 模拟接口验证流式正文累计（不展示 reasoning_content）、拒绝重定向、向量维度校验和错误消息不包含响应正文/密钥。
- 飞行模式关闭 Wi-Fi 后打开首页、阅读、联系人、预设、AI/向量设置；离线创建角色后强制停止应用、重启，角色仍保留。
- 未修改预设直接退出，不出现未保存误报。
- 点击选项文字切换互斥项，强制重启后仍保留；再次切换恢复默认节奏。
- 360×740dp 和 412×820dp：首页、阅读页、设置页截图检查；无发现横向溢出。模拟器尺寸、密度与联网开关测试后恢复原值。
- 图标使用专属生成 PNG，作为 Android 自适应启动图标打包；Lucide 资源和许可保存在工程。

本机证据：`output/qa/`，其中 `smoke-results.json` / `layout-results.json` 为交互结果，`final-*-360.png` / `final-*-412.png` 为截图。此目录不提交 Git，避免未来混入用户资料。

## 实际限制

- 未进行 DeepSeek / 智谱真实账号调用、真实 Android 手机验收或长时间后台测试。
- 本地接口测试不能证明所有兼容供应商都支持相同参数；应用允许自定义地址和模型。
- Lint 0.3.0 复核：0 错误、27 条非阻断警告；已把有安全提示的平台 EXIF API 改为 AndroidX，剩余主要是依赖版本/版本目录、Compose 风格和 WebView 手势无障碍建议。
- APK 使用开发 debug 签名，不是正式发布包。CI 的 debug 签名可能与本机不同；后续正式更新前需确定长期签名。
- 未对备份恢复执行完整模拟器端到端验收；恢复操作先有覆盖确认，解析失败不写入数据。备份不含 API 密钥与偏好设置。
- 高级 AIRP、自动摘要等未迁移部分见 MIGRATION.md。单文档 Room 存储适合框架阶段，长记录场景待拆表优化。

## 收尾复核

- 重新执行离线构建、单元测试与 Lint，全部成功（16 项测试，0 失败；Lint 0 错误、3 警告）。
- 将当前 APK 覆盖安装至模拟器，重跑 `scripts/smoke-android.py` 成功：离线阅读与选项、创建角色并重启保留、未修改预设退出、AI 与向量设置入口。
- 安装包整理到 `release/mios-room-0.1.0-preview.apk`（13,938,908 字节），SHA-256：`7266f02a38ad3ac41626579038554261bf9960bb25d084c224996b2ec563a475`；同目录附 `SHA256SUMS.txt`。
- 运行产物与本机启动脚本不纳入应用源码提交。


## 2026-11-26 0.5.0 内置插件与远程素材

- 单元测试（179 项，含插件注册、Settings 默认值、远程 CSP、角色卡 `tavern_helper` 导入导出、模块脚本注入）全部通过；`node scripts/test-tavern-bridge.cjs` 的管线/变量/条件/本地编辑/插件门控检查通过；release + lint 构建通过。
- 模拟器设置 → 插件管理可见四个开关（Tavern Helper 兼容宿主 / MVU 变量引擎 / STscript 解释器 / 远程素材与模块），默认开启，重启后保留。
- 开启远程素材后，消息页实际发起并完成 jsDelivr、Dynamsoft、Vue、jQuery、Zod、js-yaml、道渊 Workshop 等外部请求；CSP 与 WebView 网络拦截已放行 HTTPS，Google Fonts 不再被拒。
- `《道渊》v5.5.7` 的 `tavern_helper` 模块实际执行：日志出现「变量结构注册成功」，Zod 4 schema 注册成功；早期 `Vue is not defined`、`$ is not defined`、`z is not defined` 已通过内置 Vue/jQuery/Zod 依赖解决。
- 已知未完成：`道渊 Workshop` 仍提示 “SillyTavern slash-command API is unavailable / Accessible SillyTavern parent window was not found”，因为它要求真实 SillyTavern 父窗口/扩展宿主；`《道渊》` 全屏过场启动页在阅读页中高度被裁切，只显示上半部分；`道渊小手机` 的外链运行时 CDN 加载失败。以上不影响主故事页、普通 HTML 面板、创建表单和本地 MVU/STscript。
- 远程图片/字体是否显示取决于外部站点可达性；不可达时 `<img>` 会隐藏，避免破图。
- 本轮仍使用用户提供的 DeepSeek 测试 key 做真实聊天；密钥未写入代码、日志或备份。



## 2026-11-26 0.4.13 预设切换、初始卡库与卡片宿主

- 171 项 JVM 单元测试通过（含新增 SSE `error: null` / 自动重试 / 错误提示、MVU JSON Patch、EJS 世界书模板、卡片渲染、预设选择与默认预设、初始卡库标签测试）。
- 模拟器（emulator-5554，Android 36）覆盖安装 0.4.13 release 签名包：首次启动自动出现 3 位角色，`魔法少女是不会败北恶堕的吧！` 与 `《道渊》v5.5.7` 带「男性向」标签和封面。
- `《道渊》v5.5.7` 首屏 HTML 面板正常显示自带深色配色、制表符按钮与 Font Awesome 图标；面板内切换「世界书与助手说明」标签成功，证明本地脚本与点击可用。
- 点击面板内「点击这里 开始您的仙途」触发内置 `triggerSlash('/send 开启仙途')`，实际调用 DeepSeek `deepseek-chat` 并收到正文；回复页的 `<story_scene>` 被预设正则渲染为场景卡，分页 03/03 正常。
- 聊天模式真实发送「hello」成功收到两条气泡回复，未再出现「模型返回错误，已保留接收内容」。
- 聊天页右上角 →「切换预设」→ 选择 RONG 后返回聊天，标题从「聊天模式」变为「小说格式」；设置 → 提示词预设可设置默认预设。
- `魔法少女` 卡片切换到备选开场白后显示完整创建表单，页内滚动、输入框与按钮渲染正常；表单完整提交尚未在模拟器点击验收（本地桥已提供隐藏 `#send_textarea` / `#send_but`）。
- 已知边界：卡片依赖的远程图片/Google Fonts 仍被拦截（图标已本地打包）；完整 STscript、远程 Tavern Helper `import`、未实现的世界书扩展字段不在本轮范围。
- 本轮使用用户提供的 DeepSeek 测试 key 做真实聊天与连接测试；密钥未写入代码、日志或备份。

## 2026-11-04 视觉更新

- 角色页采用搜索、收藏与自定义标签筛选、大封面卡、浅色信息面板和新增入口；保留现有底部导航及角色长按操作。收藏沿用本地角色标签存储。
- 首页、角色页和设置页使用随包 Logo；思源宋体 Regular / Bold OTF 与字体许可均已打包，标题和阅读正文不依赖设备的 Serif 字体。
- 通用页面、全屏编辑与头像裁剪、会话管理的原奶黄底改为本地渐变背景，设置底部只读取并显示实际版本号。应用图标使用提供的门形图适配自适应图标。
- Android 12+ 启动主题改为透明图标与浅紫白底，移除系统启动屏退出动画；本地数据未就绪时显示提供的加载图，不增加人工等待。系统启动阶段仍然存在，需在实际手机确认厂商启动过渡效果。
- 本次运行 assembleDebug、testDebugUnitTest 成功；模拟器覆盖安装、冷启动、三个主页 Logo、收藏及重启保存、标签管理、工具菜单、新建入口、版本号、阅读/生成参数/角色编辑/会话管理背景与导航检查通过。未调用真实 API，未进行真实手机验收。
- 截图证据位于 output/qa/：characters-redesign.png、home-logo.png、settings-logo.png、settings-version.png、parameters-background.png、reading-background.png、character-editor-background.png、conversations-background.png。


## 2026-11-04 翻页阅读与方案验收

- 一条消息一页，支持页内上下滚动、左右翻页、目录跳转、进度线末端圆形末页按钮；输入栏保留选项与发送/停止，释放 48dp 宽度。
- 右上角五项菜单分别打开会话、世界书、角色档案、阅读外观和记忆管理；实际模拟器逐项进入、返回及预览检查通过。消息长按编辑、记忆、删除与末条回复重生成功能保留。
- 指定素材目录的 _1.jpeg / _2.jpeg 分别作为角色/USER 的测试头像，测试 APK 资产为 reader-character.jpeg / reader-user.jpeg。截图与像素区域比较验证左右翻页、目录跳转、新增用户页及流式角色页的归属不变。默认头像不透明度 38%，四边渐隐；缺失头像不借用其他角色图片。
- 初始 Mio 一次性补齐固定 cover-01.jpg 头像，保留用户自选头像及已删除角色；首页移除“示例”标签。
- 阅读方案具备新增、另存为、重命名、删除、切换启用、未保存调整确认与整页预览。背景、头像显示/位置/大小/透明度、字体、字号/字重、颜色、缩进、字距/行距/段距及四侧留白均持久化；偏好更新采用 DataStore 原子修改。
- 实际用系统文件选择器导入素材中的 SemiBold OTF，用 Photo Picker 导入本机背景；预览、保存、进程重启后启用状态、删除方案及自动回退至雾光均通过。思源宋体七种字重打包，不依赖手机的宋体替代。
- 用户明确允许仅正文使用 WebView。离线测试覆盖 Markdown 强调、对白样式、HTML 按钮事件、JS 定时器及 CSS 动效；文档不暴露原生接口/密钥或本地文件，外部请求受资源拦截和 CSP 限制。页面使用独立本地来源，支持自身本地存储；不等同于完整 SillyTavern 扩展宿主。
- 构建、46 项单元测试、8 项完整模拟器 UI 测试通过，Lint 0 错误（现有及版本/资源风格提示仍有警告）。末页按钮移动后额外通过 3 项导航、头像归属与空页回归测试。
- 证据：output/qa/book-instrumentation-final.txt、book-progress-controls-test.txt、book-user-portrait.png、book-character-portrait.png、book-local-js.png、appearance-imported-font.png、appearance-imported-background.png、appearance-profile-persisted.png、book-directory.png。
- 本轮未使用真实 API 凭据、未验证真实供应商流式调用或真实手机；APK 为本机 debug 签名开发预览。



