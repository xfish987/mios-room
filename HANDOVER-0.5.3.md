# HANDOVER · 0.5.3 外链运行时与卡片命令入口

> 交接对象：下一个继续完成「Workshop 读卡/写回」的对话。
> 工作目录：`D:\tools\mios-room`
> 基线：`0.5.3` / `versionCode=27`；`release/mios-room-0.5.3-release.apk`（91,383,246 B，SHA-256 `4d66a8a2…8bf7`）
> 上一位的交接在 `HANDOVER-0.5.2.md`，本文件只写 0.5.2 → 0.5.3 的变化与新的边界。

---

## 0. 一句话结论

外链 CDN 运行时**已经能真正跑起来**（不是降级、不是离线打包）：`道渊小手机` 的清单 fetch、固定提交 `import()`、Workshop 控制器都加载成功，工坊界面能在 App 内显示 `Connected`。卡片注入提示词接进了真实请求组装；卡片命令有了通用 UI 入口。**剩下唯一的 P0 是 Workshop 读卡时远端控制器报「角色在读取过程中改变」**，以及其后的快照/写回链路。

---

## 1. 0.5.3 做了什么

### 1.1 CDN 运行时的真实失败原因

`[道渊小手机] CDN 外链运行时加载失败` 不是网络问题：

- 从主机与模拟器都能取到 `gcore.jsdelivr.net` / `testingcf.jsdelivr.net` / `cdn.daoyuan.mayuworld.com` 的 200 响应；模拟器 TCP 可连。
- 运行时模块 **能 import 成功**，但求值时抛 `正文/票据提示词未启动：Tavern Helper 注入接口或生成事件不可用`，被它自己的 `catch` 打成「CDN 加载失败」。
- 它要求：`injectPrompts`、`uninjectPrompts`、`tavern_events.GENERATION_AFTER_COMMANDS`、`eventOn`、`eventMakeFirst`。

### 1.2 宿主补齐的通用契约（`app/src/main/assets/tavern-bridge.js`）

- `window.tavern_events`（真实 ST 事件名）+ `TavernHelper.tavern_events`：`APP_READY`、`GENERATION_STARTED/STOPPED/ENDED/AFTER_COMMANDS`、`MESSAGE_SENT/RECEIVED/UPDATED/DELETED/SWIPED`、`CHAT_CHANGED`、`USER/CHARACTER_MESSAGE_RENDERED`、`SETTINGS_LOADED`。
- `injectPrompts(prompts, { once })` / `uninjectPrompts(ids)`：支持 `position: "in_chat"`、`depth`、`role`、`should_scan`，返回 `{ uninject }`；`getExtensionPrompt` / `setExtensionPrompt` 共用同一张注入表。
- `__mioGenerationStarted()` / `__mioGenerationEnded()` / `__mioGenerationStopped()`：触发事件、回传注入、清理 `once`。
- `eventMakeFirst` 由宿主自己排序（见 §5 坑 13）；`emit` 先按顺序调用监听器，再派发 `CustomEvent`。
- `SillyTavern` 顶层静态面：`extensionSettings`、`chatMetadata`、`loadWorldInfo`、`saveWorldInfo`、`saveChat`、`registerMacro`/`unregisterMacro`、`getCharacterCardFields`、`callGenericPopup`、`POPUP_TYPE`/`POPUP_RESULT`、`ToolManager`、`saveSettingsDebounced`、`getCurrentLocale`、`getChatCompletionModel`、`selectCharacterById`、`reloadCurrentChat`。
- lodash 子集扩到 MVU 运行时实际使用集合（`intersectionBy`、`mergeWith`、`omit`、`range`、`times`、`union`、`remove`、`escape`、`size`、`isDate`、`keyBy`、`groupBy`、`maxBy`…）。
- 角色身份：`getContext().characterId` / `this_chid` 与 `getCurrentCharacterId()` 同一个稳定卡 id（`card-daoyuan-5-5-7`）；`characters` 数组既可用 `[0]` 也可用卡 id 取到同一张卡（工坊按 `characters[characterId]` 取）。

### 1.3 生成链路（注入提示词）

- `CardSession.kt` 新增 `CardCommand`、`InjectedTurn`、`parseCommands`、`parseInjected`、`GenerationInjections`（2.5 秒上限的收集器）。
- `CardSessionView.kt` 新增 `MioHost.commands` / `MioHost.injected` 两条 JS→原生通道；`dispatchTouchEvent` 在收起时直接返回 false。
- `PromptEngine.build(..., injected)`：按 `depth` 插入聊天历史（0 = 最新消息后，N = 往回 N 条），空白注入忽略。
- `MioViewModel.promptInjector`：阅读页挂载时注册，`send()` 在组装提示词前调用，因此输入框、卡片按钮、斜杠命令、重新生成都走同一条路径。
- `ChatScreen.BookReader`：`DisposableEffect` 注册/注销注入器；`generating` 结束调用 `__mioGenerationEnded`。

### 1.4 卡片命令 UI

- 标题栏新增 ✦（`testTag("card-commands")`，contentDescription「卡片命令」），仅在卡片注册过命令时出现。
- 弹窗列出 `name` / `aliases` / `help`，支持手输斜杠命令；执行时置 `pendingRelay`，若卡片出现悬浮 UI 就自动打开浮层。

---

## 2. 未完成（按优先级）

### P0：Workshop 读卡报「角色在读取过程中改变」

界面（`output/qa/0.5.3-03-workshop-panel.png`）：

```text
Read character failed: The character changed while reading. Read it again.
Diagnostic stage: Read current character content,
reason: Current character changed during reading.
```

debug 版 logcat：

```text
[DaoYuan Workshop] Tavern snapshot capture failed … WorkshopTavernHostError: Workshop Tavern session character changed
[DaoYuan Workshop] session.tavern_capture_snapshot failed … WorkshopTavernBridgeActionError
```

已经排除的假设：

- 不是 CDN、不是 CSP、不是 iframe origin（界面显示 `Connected`，postMessage 已通）。
- 不是宿主 id 抖动：CDP 在 runner 里包了 `getCurrentCharacterId` / `getCurrentCharacterName` / `getCharWorldbookNames` / `SillyTavern.getContext`，两次读卡调用都返回 `card-daoyuan-5-5-7` / `《道渊》v5.5.7`。
- 不是 `characters[characterId]` 取不到（已加 id 键，且改回数字 `0` 也复现同样错误）。

下一步建议：

1. 先抓「Copy failure details」内容。release 无 WebView 调试；debug 版（`app-debug.apk` 用 release key 重签后 `adb install -r`，见 §6）可用 CDP 在工坊 iframe 里 `navigator.clipboard.readText()` 或直接读它的 React state。
2. 控制器把「读卡」拆成 pin → 读内容 → 复核。复核可能与 **消息/聊天**有关，而不只是角色：读卡期间 `__mioUpdate` 会推消息。可在 bridge 里临时冻结 `__mioUpdate` 的推送（或让 `getChatMessages` 在读取期间返回固定快照），看错误是否消失。这是目前最可疑但未验证的方向。
3. 读卡通过后再看下一条错误，按 Workshop UI 的实际调用顺序补 `readWorkshopWorldbookSnapshot` / `captureWorkshopCharacterRegexes` / `mutateWorkshopCharacterRegexes` / `setWorkshopWorldbookEntriesEnabled` / `rebindWorkshopCharacterWorldbooks` 的**写回**语义（当前 card 侧 bridge 已把名字接出来，但宿主端只读不写）。

### P1：MVU 读取角色世界书失败

```text
[MVU]读取角色卡配置失败 Error: 无法读取角色世界书"当前世界书"
```

`SillyTavern.loadWorldInfo('当前世界书')` 已存在并返回卡片的 `{name, entries:[…351 条…]}`；MVU 期望的更可能是 ST 的 `{entries: {uid: entry}}` 形状（宿主 `/api/worldinfo/get` 已经是这个形状）。下一步：把 `loadWorldInfo` 改成返回 uid 键控对象，或同时提供 `getLorebookEntries`，然后回归 MVU 面板与变量解析。

### P1：写回链路

Controller 需要的主机函数（当前 card 侧 `__DaoYuanWorkshopTavernBridge__` 已全部暴露，宿主端多数只读）：`readWorkshopWorldbookSnapshot`、`captureWorkshopCharacterRegexes`、`captureWorkshopRegexExecution`、`getWorkshopGlobalRegexes`、`getWorkshopPresetRegexes`、`mutateWorkshopCharacterRegexes`、`setWorkshopWorldbookEntriesEnabled`、`createOrReplaceWorldbook`、`rebindWorkshopCharacterWorldbooks`。写操作要么明确「仅本次会话内存生效」，要么走 native 持久化并加确认，不能假装写回。

### P2：其他

- 注入提示词没有真实 API 端到端验收（本机无 Key）；`MioViewModel.promptInjector` 的超时是 2.5 秒，长卡可能不够。
- `道渊小手机` 远端清单/提交不可达时会回退失败（外部依赖，不做离线打包伪装）。
- 实体手机、长会话、多卡并发、远程 CDN 慢网表现未测。
- 首页故事卡预览会直接显示正文里的 ```` ```html ```` 围栏（`0.5.3-02` 之前的截图可见），是独立的展示问题，未修。

---

## 3. 关键实现位置

| 文件 | 0.5.3 变化 |
|---|---|
| `app/src/main/assets/tavern-bridge.js` | `tavern_events`、注入表、生成事件、`eventMakeFirst` 排序、`SillyTavern` 静态面、lodash 扩展、角色 id/characters 双索引 |
| `app/src/main/java/room/mios/CardSession.kt` | `CardCommand`、`InjectedTurn`、`parseCommands`、`parseInjected`、`GenerationInjections` |
| `app/src/main/java/room/mios/CardSessionView.kt` | `MioHost.commands` / `MioHost.injected`、收起时 `dispatchTouchEvent=false`、`onCommands` / `onInjected` |
| `app/src/main/java/room/mios/ChatScreen.kt` | 卡片命令弹窗与 ✦ 入口、注入器注册、生成结束事件 |
| `app/src/main/java/room/mios/PromptEngine.kt` | `build(..., injected)` 按 depth 插入 |
| `app/src/main/java/room/mios/MioViewModel.kt` | `promptInjector`、`send()` 前收集注入 |
| `scripts/test-tavern-bridge.cjs` | 注入 once、事件顺序、命令上报、角色双索引断言 |
| `app/src/test/java/room/mios/{PromptEngineTest,CardSessionTest}.kt` | 注入深度、命令/注入解析、收集器 |

---

## 4. 验收记录

见 `docs/VALIDATION.md` 顶部「0.5.3」小节。要点：191 单测 / 0 失败；桥测试通过；lint 0 errors / 40 warnings；release APK v2 签名、证书未变；模拟器 0.5.3 装机并完成命令入口、`/dymod`、工坊界面、收起恢复的截图。

---

## 5. 新踩的坑（务必保留）

13. **`eventMakeFirst` 不能依赖 DOM 捕获顺序**：事件派发到 `document` 目标时，捕获与冒泡监听器按注册顺序执行，不保证「first」先跑。宿主必须自己排序。
14. **`isEnabled=false` 的 WebView 仍会吞点击**：收起卡片后必须让 `dispatchTouchEvent` 返回 false，否则标题栏、故事菜单、输入框都点不动。
15. **外链运行时的「CDN 加载失败」可能是求值异常**：先看 logcat 的具体错误对象，不要直接下「网络不可达」的结论。
16. **工坊的读卡失败不等于宿主数据错**：先确认宿主两次读 id 一致，再怀疑控制器自身的会话握手。
17. **脚本注入的 `structuredClone` 失败可能来自别的 realm**：worker / iframe / page 三个 JS 上下文各有自己的全局，patch 一个不代表覆盖全部。
18. **`daoyuan.mayuworld.com/workshop` 的静态资源在 `/workshop-static/_next/...`**，不是 `/_next/...`；直接抓 `/_next/` 会 404。

---

## 6. 环境与复现命令

```powershell
# 单测 + 桥测试
.\gradlew.bat --no-daemon :app:testDebugUnitTest
node scripts/test-tavern-bridge.cjs

# debug 包（保留 release 数据：用 release key 重签后再 install -r）
.\gradlew.bat --no-daemon :app:assembleDebug
# 见 scripts/qa/install-debug.ps1：apksigner 用
# %LOCALAPPDATA%\MiosRoom\signing\mios-room-release.p12 重签，再 adb install -r

# release 包
.\scripts\build-release.ps1 -LocalSigning
```

模拟器操作：

- 首页「继续故事」按钮约 `(800, 1657)`；《道渊》阅读页标题栏 ✦ 约 `(773, 210)`；命令弹窗里 `/dymod` 约 `(253, 1080)`；浮层 ✦ 入口约 `(973, 1977)`；宿主「收起卡片」约 `(180, 283)`。
- debug 版 CDP：`adb forward tcp:9222 localabstract:webview_devtools_remote_<pid>`，`/json` 里 `mio.local/session` 是宿主。`scripts/qa/` 下有五个脚本：`cdp.mjs`（主目标求值）、`cdp-evalfile.mjs`（执行文件）、`cdp-ctx.mjs`（进跨域 iframe 的 executionContext）、`cdp-frame.mjs`（attach OOPIF/worker）、`cdp-debug.mjs`（暂停被吞掉的异常）。

logcat：

```powershell
& $adb logcat -d -s CardSession:D '*:S'
```
