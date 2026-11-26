# HANDOVER · 0.5.2 会话级卡片运行时

> 交接对象：下一个继续完成「角色卡兼容边界」的对话。
> 工作目录：`D:\tools\mios-room`
> 当前 HEAD：`fe343a0`（docs）← `7754459`（feat）← `64677fe`（0.5.1）
> 当前状态：0.5.2 已实现、已构建、已装机验收、已提交；兼容边界未完成。

---

## 0. 一句话结论

会话级卡片运行时、每次进入一次通知、最新回复悬浮 UI、Workshop 的公共宿主依赖已经落地；**Workshop 快照抓取仍报 `Workshop Tavern session character changed`，正则/脚本/世界书写回链路和可见启动入口尚未完成**。下一位优先从这条错误继续，而不是重做运行时。

---

## 1. 当前基线（可直接使用）

| 项 | 值 |
|---|---|
| 版本 | `versionName=0.5.2` / `versionCode=26` |
| APK | `release/mios-room-0.5.2-release.apk`，91,378,662 字节 |
| SHA-256 | `51f61dbb900469da926acbdb5997129543b66a31a2668373b9e704d07619702c` |
| 签名 | v2 通过，证书 SHA-256 `82d7121a689afb1743b0efb969a94ad923151f38edb01080e12d9598e1af142e` |
| 单元测试 | 186 项 / 0 失败 |
| JS 桥测试 | `node scripts/test-tavern-bridge.cjs` 通过 |
| Lint | 0 errors / 40 warnings |
| 模拟器 | `emulator-5554`，Android 36，已装 release 0.5.2 |
| 包名 / Activity | `room.mios.app` / `room.mios.MainActivity` |
| APK 截图 | `output/qa/0.5.2-01-latest-floating.png`、`0.5.2-02-card-panel.png`、`0.5.2-03-closed.png` |

APK 和 `release/` 目录被 `.gitignore` 忽略；提交里只有源码和文档。`HANDOVER*.md`、`90E5A8Codex.bat` 也是未跟踪文件。

---

## 2. 已完成什么（不要再重做）

### 2.1 会话级脚本生命周期

- `app/src/main/java/room/mios/CardSession.kt`
  - 故事级宿主 HTML：`#chat`、`SillyTavern`、`TavernHelper` 由 `tavern-bridge.js` 注入。
  - 同源 runner iframe：`/card-runner`，卡片 `tavern_helper` 模块脚本只在这里执行一次。
  - 宿主页提供 `#chat` 与父窗口，因此 `window.parent.SillyTavern`、`window.parent.MioMvu`、`window.top` 等父窗口检查成立。
- `app/src/main/java/room/mios/CardSessionView.kt`
  - 宿主 WebView + runner 资源拦截；`/session`、`/card-runner`、`/version`、`/api/worldinfo/get` 均由本地返回。
  - `__mioUpdate(updateJson, eventsJson)` 推送消息/变量；初次加载用 `bridgeJson`（含脚本树），后续更新用不含脚本的 `sessionUpdateJson`。
  - 收起时 WebView 不移动出屏幕（移出屏幕会导致 `100dvh=0`），而是同屏透明 + `isEnabled=false`，保持 JS 上下文存活。
- `CardSession.events()` 按消息 id 去重：
  - 新用户消息 → `sent`
  - 新 assistant 且已完成 → `received`
  - 运行中 assistant 转 complete → `received`
  - 流式 running 占位不提前发事件。

### 2.2 每次进入最多一次加载通知

- `TavernBridge.kt` 的 `ToastLedger` 改为 `(storyId, entryToken, text)`：
  - `beginEntry(storyId)` 在 `BookReader` 每次进入时生成令牌。
  - `recent/record/endEntry/clearEntry` 按令牌隔离。
  - `clear()` 会重置 `currentEntry`。
  - 无令牌的旧页面仍有 90 秒兜底窗口。
- 单测覆盖在 `CardSessionTest.entryScopedToastLedgerAllowsOneLoadLinePerEntry`。
- 注意：模拟器里的 toast 约 3 秒消失，截图没有捕获到常驻文案；**不要仅凭截图断言“没有提示”**，用单测或 logcat 验证。

### 2.3 最新回复悬浮 UI

- `ChatScreen.kt` 的 `BookReader`：
  - `hasFloatingUi` 由宿主的 `MutationObserver` 通过 `MioHost.floating(Boolean)` 回传。
  - 最新回复页显示「✦ 卡片浮层」入口（testTag `card-session-toggle`，contentDescription「打开卡片浮层」）。
  - 打开后宿主 WebView `alpha=1`、`isEnabled=true`；收起时 `alpha=0`、`isEnabled=false`。
  - 原生「收起卡片」按钮实际在宿主 DOM 内（`#mio-session-close`，z-index 最大），因为 AndroidView 会盖住 Compose 后绘制的按钮；系统返回键也关闭。
- `CardSession.hostHtml` 中的 `visibleUi()` 会排除 `#chat`、`#mio-session-close` 和 runner iframe；`repairViewportBoxes()` 修复 `height:100dvh` 解析为 0 的 fixed 容器。
- 已验证《魔法少女》悬浮导演控制台：入口 → 悬浮球 → 面板 → 收起恢复入口。

### 2.4 Workshop 公共能力

`tavern-bridge.js` 当前已补：

- 顶层与 `getContext()` 的 `SlashCommandParser` / `SlashCommand`（函数形态、`commands`、`addCommandObject`、`fromProps`）。
- `initializeGlobal(name, value)` 真正 `window[name]=value`。
- `#chat` 隐藏 DOM；`getCurrentChatId`、`getCurrentCharacterId/Name`、`getCharWorldbookNames`、`setCurrentCharLorebooks`、`getWorldbookNames`、`loadWorldbook`、`createOrReplaceWorldbook`、`getScriptTrees` / `replaceScriptTrees`、`extensionPrompts`。
- 本地 `/version`、`/api/worldinfo/get`；远程素材开启时 `frame-src` 允许 `https:`。
- 页面里未注册的斜杠命令经 `MioHost.slash` 转交故事级运行时；已用于 `/dymod`。

已验证（debug 版 logcat / CDP）：

- 不再报 `Accessible SillyTavern parent window was not found`。
- 不再报 `SillyTavern slash-command API is unavailable`。
- Workshop bootstrap 完成，`/dymod` 注册成功，远程 controller 加载，`DaoyuanWorkshopAPI` 已发布。
- 手动在宿主执行 `window.triggerSlash('/dymod')` 会打开 Workshop 界面。

---

## 3. 未完成兼容边界（按优先级）

### P0：Workshop 快照 `Workshop Tavern session character changed`

**现象**（debug 版 logcat）：

```text
[DaoYuan Workshop] Tavern snapshot capture failed ... WorkshopTavernHostError: Workshop Tavern session character changed
[DaoYuan Workshop] session.tavern_capture_snapshot failed ... WorkshopTavernControllerActionError
```

**已知事实**：

- 宿主里 `getCurrentCharacterId()` 连续两次都返回 `card-daoyuan-5-5-7`；`getCurrentCharacterName()` 返回 `《道渊》v5.5.7`；`getCurrentChatId()` 返回故事 UUID。
- `SillyTavern.getContext().characterId` 目前固定为 `0`，`getCurrentCharacterId` 返回字符串卡 id。这是最可疑的不一致点。
- Workshop controller 里：
  - `pinCurrentCharacter()` 用 adapter 的 `getCurrentCharacterId()` 固定 `this.#c`。
  - `scanOwnership()` 再用 adapter 的 `getCurrentCharacterId()` 读取一次，不相等就抛 `character-changed`。
  - adapter 的 `readCurrentCharacterId` 走 `Be(e).readCurrentCharacterId` → 宿主 `getCurrentCharacterId`。
- 建议下一步：
  1. 在 bridge 的 `getCurrentCharacterId` 里临时 `console.log` 每次调用值和调用栈（debug 版会进 logcat）。
  2. 同时输出 `SillyTavern.getContext().characterId`、`this_chid`、`getCurrentChatId`。
  3. 若确认是 `0` 与字符串卡 id 不一致，把 `getContext().characterId` / `this_chid` 改成同一个字符串（或让 `getCurrentCharacterId` 返回 `0`，二者取一，必须一致）。
  4. 回归：`/dymod` 打开后不再出现 `character changed`，继续看下一条 Workshop 错误。

**验收标准**：`/dymod` 后 Workshop 不再在 capture-snapshot 阶段失败；能进入内容/安装列表或明确的下一条公共能力错误。

### P0：Workshop 没有可见启动入口

- 《道渊》卡没有可见的 Workshop 按钮；当前只能通过已注册的 `/dymod` 触发。
- 不要给《道渊》写专用按钮。可选通用方案：
  1. 在故事菜单加一个「运行卡片命令」入口，列出 `SlashCommandParser.commands` 或让用户输入斜杠命令。
  2. 在会话宿主里给已注册命令生成一个通用「卡片命令」浮层。
  3. 如果卡自己有 `triggerSlash('/dymod')` 按钮，页面窄桥的 `MioHost.slash` 转交已经可用，不需要另做。
- 验收：从 UI 可触发 `/dymod`，不依赖 adb/CDP。

### P1：Workshop 正则 / 脚本 / 世界书写回链路

Controller 明确要求的宿主函数（`yae()` 的列表）：

```text
getCurrentCharacterId
getCurrentCharacterName
getWorldbookNames
getCharWorldbookNames
getWorldbook
readWorkshopWorldbookSnapshot
captureWorkshopCharacterRegexes
captureWorkshopRegexExecution
getWorkshopGlobalRegexes
getWorkshopPresetRegexes
mutateWorkshopCharacterRegexes
setWorkshopWorldbookEntriesEnabled
createOrReplaceWorldbook
rebindWorkshopCharacterWorldbooks
```

Bootstrap 还要求：

```text
getCurrentCharacterId / getCurrentCharacterName / getCharWorldbookNames
setCurrentCharLorebooks / eventOn / eventRemoveListener / createOrReplaceWorldbook
```

当前状态：

- `getCurrentCharacter*`、`getCharWorldbookNames`、`setCurrentCharLorebooks`、`createOrReplaceWorldbook` 有实现，但 `createOrReplaceWorldbook` 只写内存，不持久化到角色卡/故事。
- `getWorldbook` 返回角色 `book` 原形；`/api/worldinfo/get` 返回 ST 形状 `{name, entries: {uid: entry}}`。
- 其余 `readWorkshopWorldbookSnapshot`、`capture*`、`mutate*`、`setWorkshopWorldbookEntriesEnabled`、`rebindWorkshopCharacterWorldbooks` 尚未由宿主直接实现；目前依赖 Workshop 自己的 controller 适配层，快照阶段已失败。

建议不要一次性接全；按 Workshop UI 实际调用顺序补，补一个就用 `/dymod` 回归一次。所有写操作要么明确「仅本次会话内存生效」，要么走 native 持久化并有确认提示，不能假装写回。

### P1：页面内联脚本与故事级运行时不共享 JS 上下文

- 0.5.2 已移除按页面挂载 `tavern_helper` 模块脚本；正文页只有窄桥。
- 如果某张卡的内联 `<script>` 依赖故事级脚本直接挂在正文页上的全局变量（而不是 `TavernHelper` / `Mvu` / `triggerSlash`），会失效。
- 可选方案：
  - 给页面窄桥补更多共享 getter（通过 `window.parent` 无法跨 WebView，需要 native 中继）。
  - 或在页面里用 `MioHost` 事件/命令中继，而不是共享 JS 对象。
- 验收：至少对《道渊》《魔法少女》两张内置卡的面板按钮做回归。

### P2：`道渊小手机` 外链 CDN

- logcat：`[道渊小手机] CDN 外链运行时加载失败`。
- 它依赖 GitHub raw / jsDelivr 清单与回退运行时；当前网络/镜像不可达。
- 这是外部依赖边界，不是运行时加载器缺失；可做离线打包或明确提示，但不要把它说成已支持。

### P2：其他

- 实体手机、长会话、多卡并发未测。
- 远程 CDN 不可达时的降级观感未覆盖。
- `Workshop` 里 `frame-src https:` 已放开；远程素材关闭时 Workshop 远程 iframe 仍会被拦，这是预期策略。

---

## 4. 推荐执行顺序

1. **修 P0 的 character id 不一致**：先让 `getContext().characterId` / `this_chid` 与 `getCurrentCharacterId()` 返回同一个值；跑 `/dymod`，看快照是否继续。
2. **修 P0 的启动入口**：加通用「运行卡片命令」UI，至少能执行已注册命令；验收 `/dymod` 从 UI 打开。
3. **按 Workshop 下一条错误补 P1 公共能力**：不要猜全集；每补一个用 logcat 确认。
4. **回归三件事**：
   - 《魔法少女》入口 → GM 面板 → 收起；
   - 翻页 3 页来回，无每页重复 toast、无脚本重载；
   - 《道渊》面板页、正文页、`/dymod`。
5. **重新构建/交付**：`.\scripts\build-release.ps1 -LocalSigning`，更新 `docs/VALIDATION.md`、`release/notes-0.5.2.md` 和本文件的边界。

---

## 5. 关键实现位置

| 文件 | 作用 |
|---|---|
| `app/src/main/java/room/mios/CardSession.kt` | 宿主/runner HTML、视口修复、悬浮 UI 检测、事件模型 |
| `app/src/main/java/room/mios/CardSessionView.kt` | 宿主 WebView、资源拦截、`MioHost`、更新推送 |
| `app/src/main/java/room/mios/ChatScreen.kt` | `BookReader` 挂载宿主、入口、关闭、页桥 relay |
| `app/src/main/java/room/mios/TavernBridge.kt` | 会话 JSON、`ToastLedger`、世界书 JSON |
| `app/src/main/assets/tavern-bridge.js` | 公共 API、子桥代理、`__mioUpdate`、`#chat`、Workshop 兼容 |
| `app/src/main/java/room/mios/Plugins.kt` | `sessionScripts` / `cardScriptTrees` |
| `app/src/test/java/room/mios/CardSessionTest.kt` | 事件、宿主文档、entry ledger、脚本树测试 |
| `scripts/test-tavern-bridge.cjs` | 桥行为测试；新 API 断言 |
| `docs/PLUGINS.md`、`docs/COMPATIBILITY.md`、`docs/VALIDATION.md` | 设计、边界、验收记录 |

---

## 6. 环境与复现命令

```powershell
# 单元测试 + JS 桥
.\gradlew.bat --no-daemon :app:testDebugUnitTest
node scripts/test-tavern-bridge.cjs

# Debug 包（含 WebView 调试、CardSession logcat）
.\gradlew.bat --no-daemon :app:assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n room.mios.app/room.mios.MainActivity

# Release 包
.\scripts\build-release.ps1 -LocalSigning
```

模拟器操作：

- 联系人标签坐标约 `(540,2178)`；《魔法少女》标题约 `(283,1690)`；《道渊》标题约 `(797,1642)`。
- 最新回复入口内容描述「打开卡片浮层」；打开后 `(120,185)` 附近是原生「收起卡片」。
- 系统返回键在悬浮层打开时只关闭悬浮层。

CDP 调试 Workshop（debug 版）：

```powershell
$adb="$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
$appPid=(& $adb shell pidof room.mios.app).Trim()
& $adb forward --remove-all
& $adb forward tcp:9222 localabstract:webview_devtools_remote_$appPid
(Invoke-WebRequest -UseBasicParsing http://127.0.0.1:9222/json).Content
```

选 `description` 里 `screenX:0` 的宿主 target，WebSocket `Runtime.evaluate` 执行：

```js
window.triggerSlash('/dymod')
```

logcat：

```powershell
& $adb logcat -d -s CardSession:D '*:S'
```

---

## 7. 已踩过的坑（务必保留）

1. **不要把宿主 WebView 移出屏幕**（`offset(-20000)`）：`100vh/100dvh` 会解析成 0，卡片整层高度 0；用同屏透明 + `isEnabled=false`，并保留 `repairViewportBoxes()`。
2. **Workshop 找父窗口要求 `#chat` DOM**；不是只看 `window.parent`。
3. **Workshop 顶层读 `SillyTavern.SlashCommandParser`**，不能只放在 `getContext()` 里。
4. **`initializeGlobal(name, value)` 必须真挂全局**，否则报 `Workshop public API publication failed`。
5. **Workshop 会请求宿主源 `/version`、`/api/worldinfo/get`**，必须由 `shouldInterceptRequest` 返回；否则 `host request was rejected`。
6. **远程 iframe 需要 `frame-src https:`**，否则 iframe origin 为 `null`，`postMessage` 到 `https://daoyuan.mayuworld.com` 失败，UI 卡在 “Connecting to Tavern”。
7. **`getCurrentCharacterId` 必须是稳定非空字符串**；`getContext().characterId` 也要一致（当前是 `0`，是 P0 的头号嫌疑）。
8. **AndroidView 会盖住 Compose 后绘制的按钮**；关闭按钮放在宿主 DOM，不要只放 Compose。
9. **release/debug 签名不同**：`adb install -r` 跨签名会失败；切换需卸载，数据会丢。保留数据时不要随便 uninstall。
10. **`release/` 和 `output/` 被 .gitignore**；APK、截图、release notes 不在提交里，交付要单独保留。
11. **`ToastLedger.currentEntry` 是全局**；单测里 `clear()` 会重置，生产只有一个阅读页，问题不大。
12. **页面级模块脚本已不再挂载**；`PluginManifests.mountsCardScripts` 仍在测试里，但 `BookMessagePage` 已经传 `moduleScripts = emptyList()`。改这块时先看 `CardSession` 设计，不要恢复每页挂载。

---

## 8. 这个对话结束时的诚实结论

- 通用自动运行适配：**已完成**（会话级运行时、通知去重、最新回复入口）。
- Workshop 依赖：**已修复到 bootstrap/命令注册/远程 controller/公共 API 发布**；**快照与写回未完成**。
- 兼容边界：已在 `docs/COMPATIBILITY.md`、`docs/PLUGINS.md`、`docs/VALIDATION.md` 记录。
- 交付：`release/mios-room-0.5.2-release.apk` 已构建并装机，但未推送 GitHub。
