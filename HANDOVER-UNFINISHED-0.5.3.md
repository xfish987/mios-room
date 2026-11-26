# 未完成事项交接报告 · 0.5.3

> 给下一位 AI：这份文件只写**没做完的事**和**怎么接着做**。已完成的部分见 `HANDOVER-0.5.3.md` 与 `docs/VALIDATION.md`。
> 工作目录：`D:\tools\mios-room`　基线：0.5.3 / versionCode 27 / commit `f82b648`（本轮未提交的改动见文末）
> 交付包：`release/mios-room-0.5.3-release.apk`，91,383,474 字节，SHA-256 `0edf7048450a34e5eca5161a62f31d9b534c469362999f0512cac590ce0eefe5`
> 环境：Windows + `emulator-5554`（Android 36），包名 `room.mios.app` / `room.mios.MainActivity`

---

## 0. 一句话结论

外链 CDN 运行时已经真正跑通（不是降级、不是离线打包）：`道渊小手机`、`道渊玉简`、Workshop 控制器都能从远端加载，工坊界面在 App 内显示 `Connected`。**剩下的硬骨头是工坊「读卡」在 `content-projection` 阶段报 `character-changed`**，读卡通过之后才是写回链路。下面按优先级列出 5 件事，每件都给了证据、判据和现成工具。

---

## P0-A　Workshop 读卡：`character-changed`（最高优先）

### 现象

工坊界面（`output/qa/0.5.3-03-workshop-panel.png`）：

```text
Read character failed: The character changed while reading. Read it again.
Diagnostic stage: Read current character content, reason: Current character changed during reading.
```

点「Copy failure details」拿到的原始载荷（已用 `scripts/qa/probe-copy-details.js` 抓过）：

```text
Diagnostic ID: e1831d17-ad31-494b-96f9-0e65025537f4
Action ID：action_6a11fdb3f27017cdca5b61d456a265a3c7aa
Error code：host-incompatible
Operation：tavern_capture_snapshot
Stage：content-projection
Reason：character-changed
Outcome：not-modified
Tavern Ledger: not-read
```

debug logcat：

```text
[DaoYuan Workshop] Tavern snapshot capture failed [trace=action_…] WorkshopTavernHostError: Workshop Tavern session character changed @118
[DaoYuan Workshop] session.tavern_capture_snapshot failed (…) WorkshopTavernBridgeActionError
```

### 已经排除的假设（别重做）

| 假设 | 证据 | 结论 |
|---|---|---|
| CDN 不可达 | 主机与模拟器都能 200 打开 gcore/testingcf.jsdelivr.net 与 cdn.daoyuan.mayuworld.com；运行时模块 import 成功 | 否 |
| CSP 拦截 | 工坊 iframe 加载完成、显示 `Connected`，postMessage 握手成功 | 否 |
| iframe origin 为 null | 同上 | 否 |
| 宿主角色 id 抖动 | CDP 在 runner 与宿主分别包裹 `getCurrentCharacterId` / `getCurrentCharacterName`；pin 与复核两次都返回 `card-daoyuan-5-5-7` / `《道渊》v5.5.7` | 否 |
| `characters[characterId]` 取不到 | 已把 id 也作为数组键；改回数字 `0` 复现同样错误 | 否 |
| `context.character` 与 `characters[0]` 不是同一对象（身份比对） | 在 runner 和宿主分别把两者替换为同一实例、并让跨调用稳定（`charactersStable=true`），错误依旧 | 否（但该保真修复已入库） |
| 宿主桥根本没被调用 | 给 `__DaoYuanWorkshopTavernBridge__` 九个函数打日志，读卡期间一次也没触发；所有数据来自 card 侧 adapter → 说明卡侧 adapter 自己持有数据源 | 重要事实 |

### 现在最可能的方向

诊断里的 **`Stage: content-projection`** 是唯一新信息。工坊在「读卡」时做一次内容投影（把角色卡转成可比较的投影/哈希），投影前后各读一次来源，不一致就报 `character-changed`。要查的是工坊 chunk 里的 `content-projection`：

- 工坊前端与 worker 的静态资源在 `https://daoyuan.mayuworld.com/workshop-static/_next/static/chunks/*.js`（**注意不是 `/_next/`**）。本地已确认含 `character-changed` 枚举的 chunk 是 `BssQsS7L.js`、`DgA-Pw7d.js`、worker `3b532220-D0ycPihc.js`；`content-projection` 的投影逻辑大概率在 worker chunk 或它的依赖里。
- 页面内实际加载的 chunk 列表可直接取：

```js
// 在工坊 iframe 的 executionContext 里（scripts/qa/cdp-ctx.mjs）
performance.getEntriesByType('resource').map(e => e.name).filter(n => n.endsWith('.js')).join('\n')
```

### 建议的实验顺序（每步都有判据）

1. **拿到完整投影对象**：在工坊 iframe 里 hook 住提交 action 的入口（React props 或 worker postMessage），把 `tavern_capture_snapshot` 的入参与投影结果打印出来。判据：能看到「pin 时的投影」与「复核时的投影」两个值，并指出差异字段。
2. **冻结会话推送**：读卡期间 `__mioUpdate` 会推消息/变量。在宿主临时把 `window.__mioUpdate` 替换成只更新不派发（或让 `getChatMessages` 在 3 秒窗口内返回同一快照），再触发 `/dymod`。判据：错误消失 → 说明投影读了聊天内容，做「读卡期间快照冻结」就是正解。
3. **冻结世界书/脚本树**：同理考验 `getWorldbook`、`getScriptTrees`、`describeWorkshopCharacterLinks` 的稳定性。若投影包含这些，需保证同一会话内同一次读卡返回同一份数据（可用版本号缓存）。
4. **对照 SillyTavern 真机行为**：如果条件允许，把同一张卡在桌面 SillyTavern + 原版工坊里读一次，确认「同一角色重复读卡」不会报错，从而确认这是宿主差异而不是卡片数据问题。
5. **按投影字段逐项对齐**：一旦定位到字段（例如 `cardManifestHash`、`buildId`、`avatar`、`data.extensions` 顺序、`scripts` 顺序），改 `tavern-bridge.js` 提供稳定值；不要为了让错误消失而写死假值。

### 验收标准

- `/dymod` → 工坊 → 「Read character」不再出现 `character-changed`；能进入目录/内容/安装列表，或给出明确的下一条公共能力错误（附诊断载荷）。
- `docs/VALIDATION.md` 记录新的诊断载荷与结论；`docs/PLUGINS.md` 的边界描述同步更新。

### 代码触点

`app/src/main/assets/tavern-bridge.js`（`getContext` / `getChatMessages` / `getWorldbook` / `getScriptTrees` / `describeWorkshopCharacterLinks` 的数据源与稳定性）、`CardSession.kt`（会话 payload 版本号）、`CardSessionView.kt`（`__mioUpdate` 推送时机）。

---

## P0-B　Workshop 写回链路（读卡通过后立刻会撞上）

Controller 明确要求的宿主函数（card 侧 `__DaoYuanWorkshopTavernBridge__` 已全部暴露，宿主端多数只读）：

```text
getCurrentCharacterId / getCurrentCharacterName / getWorldbookNames / getCharWorldbookNames
getWorldbook / readWorkshopWorldbookSnapshot
captureWorkshopCharacterRegexes / captureWorkshopRegexExecution
getWorkshopGlobalRegexes / getWorkshopPresetRegexes
mutateWorkshopCharacterRegexes
setWorkshopWorldbookEntriesEnabled
createOrReplaceWorldbook / rebindWorkshopCharacterWorldbooks
captureWorkshopCharacterScripts / mutateWorkshopCharacterScripts
describeWorkshopCharacterLinks / detachWorkshopWorldbookBinding
applyWorldbookWrites
```

要求：

1. 写操作必须**明确语义**：要么「仅本次会话内存生效」并 UI 提示，要么走 native 持久化（`MioViewModel.saveBridgeVariables` 那种 `store.update`）并在写前确认。禁止假装写回。
2. 正则/脚本写回要落到 `Character.regexScripts` / `Character.tavernHelperScripts`；世界书写回要落到 `Character.book`，并注意 `TavernBridge.worldbookJson` 与卡片原形（数组 vs uid 键控）之间的转换。
3. 每补一个函数就用 `/dymod` 回归一次，按工坊 UI 实际调用顺序推进，不要一次接全。
4. 需要新增单测覆盖：写入 → 重新读取 → 投影一致；内存态写回在页面重进后应回到原值。

验收：工坊「预览 → 保存」能改到卡片内容；重启 App 后内容仍在；失败时不产生半写状态。

---

## P1　MVU 读不到角色卡世界书

现象（每次进入《道渊》都会出现）：

```text
[MVU]读取角色卡配置失败 Error: 无法读取角色世界书"当前世界书"
```

现状：

- `window.getWorldbookNames()` 返回 `["当前世界书"]`；`window.getWorldbook('当前世界书')` / `SillyTavern.loadWorldInfo('当前世界书')` 返回卡片的 `{ name, entries: [ …351 条… ] }`（数组）。
- `https://mio.local/api/worldinfo/get` 返回的是 ST 形状 `{ name, entries: { uid: entry } }`。

假设：MVU 期望 ST 的 uid 键控形状（或它按 `Object.keys(entries)` 遍历），数组形状导致读不到。

实验与验收：

1. 把 `loadWorldInfo` 改为返回 uid 键控对象（`worldbookJson` 已有实现，可直接复用），保留 `getWorldbook` 的卡片原形，跑 `/dymod` 与状态栏面板。
2. 若仍报错，抓 MVU bundle 里 `读取角色卡配置` 前后的调用（bundle URL：`https://testingcf.jsdelivr.net/gh/NLKASHEI/MagVarUpdate@daoyuan-experiment/artifact/bundle.js`，可下载后 grep）。
3. 验收：该错误消失；MVU 面板能显示/读写卡内配置条目；变量解析与 `<UpdateVariable>` 仍正常。

---

## P1　注入提示词的端到端验收（本机无 Key）

已实现并单测/桥测试覆盖：`injectPrompts` → `GENERATION_AFTER_COMMANDS` → `MioHost.injected` → `CardSession.GenerationInjections` → `PromptEngine.build(..., injected)` 按 `depth` 插入；`once` 只消费一次；2.5 秒超时。

但**没有真实 API 验收**。建议：

1. 用一个本地 OpenAI 兼容假服务（或 MockWebServer 单测）记录实际发出的 `messages`，断言卡片注入的 system 条目出现在期望位置。
2. 若用真 Key：发送前在卡片里注入一条带唯一 token 的 system，抓请求体确认存在；生成结束再发一条，确认 `once` 注入不再出现。
3. 补一个边界：注入很长时 `PromptEngine` 的上下文裁剪是否会把注入裁掉（当前注入参与 `assemble()`，会被裁剪逻辑反复组装，需验证不会被裁成半条）。

验收：请求体断言 + 一条手动回归记录。

---

## P2　零星未完成

1. **首页故事卡预览显示原始围栏**：预览文本直接出现 ` ```html <!DOCTYPE html>… `（见 `output/qa/0.5.3-02-*` 之前的截图）。应在列表预览里剥掉围栏/HTML，只留纯文字摘要。
2. **`道渊小手机` 远端清单不可达时会失败**：依赖 external CDN，不做离线打包伪装。若要更好观感，只在失败时给一条明确提示，不要静默。
3. **真机 / 长会话 / 多卡并发 / 慢网** 未测。
4. **注入超时可配置**：2.5 秒对慢卡可能不够，考虑按卡片脚本数量自适应。
5. **`scripts/qa/` 里没有自动化**：目前是手工脚本，若要复用可考虑串成一个 `qa-workshop.ps1`。

---

## 工具与复现配方

```powershell
# 单测 + 桥测试
.\gradlew.bat --no-daemon :app:testDebugUnitTest
node scripts/test-tavern-bridge.cjs

# debug 装机（用 release 证书重签，保留 release 数据；debug 才有 WebView 调试）
pwsh -NoProfile -File scripts/qa/install-debug.ps1

# release 交付
.\scripts\build-release.ps1 -LocalSigning

# CDP
$adb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
$appPid = (& $adb shell pidof room.mios.app).Trim()
& $adb forward --remove-all
& $adb forward tcp:9222 localabstract:webview_devtools_remote_$appPid
```

`scripts/qa/` 用法（详见该目录 README）：

- `cdp.mjs host "<expr>"`：宿主页求值（`mio.local/session`）。
- `cdp-evalfile.mjs <file.js>`：执行文件，避免命令行转义。
- `cdp-ctx.mjs daoyuan.mayuworld.com "<expr>"`：工坊 iframe 的 executionContext。
- `cdp-frame.mjs "workers/" "<expr>"`：attach 到 worker。
- `cdp-debug.mjs "<trigger>"`：`setPauseOnExceptions` 抓被 `catch` 吞掉的异常。
- `probe-copy-details.js`：hook `navigator.clipboard.writeText` 后点「Copy failure details」，拿到诊断载荷。

模拟器坐标（1080×2400）：首页「继续故事」`(800,1657)`；标题栏 ✦ `(773,210)`；弹窗 `/dymod` `(253,1080)`；浮层 ✦ `(973,1977)`；宿主「收起卡片」`(180,283)`。

logcat：`& $adb logcat -d -s CardSession:D '*:S'`

---

## 新踩的坑（务必保留）

1. `eventMakeFirst` 不能依赖 DOM 捕获顺序——事件在 `document` 目标上按注册顺序执行。
2. `isEnabled=false` 的 WebView 仍会吞点击，收起时必须让 `dispatchTouchEvent` 返回 false。
3. 外链运行时的「CDN 加载失败」可能是**求值异常**，先看错误对象再下结论。
4. `daoyuan.mayuworld.com/workshop` 的静态资源在 `/workshop-static/_next/...`。
5. 同一次读卡里，`getContext()` 每次都返回新对象/新数组；需要身份稳定的地方要自己缓存，并在 `__mioUpdate` 时失效。
6. `structuredClone` 失败可能发生在别的 realm（worker / iframe / page 各有自己的全局），patch 一个不等于覆盖全部。
7. `daoyuan-workshop.min.js`（card 侧 514 KB）和工坊前端 chunk 是两套东西；前者被 card import 到 runner，后者是 iframe 的 Next.js 应用。
8. release 版没有 WebView 调试；排查必须用 debug（用 release key 重签后可 `install -r` 保留数据）。

---

## 完成定义（Definition of Done）

- [ ] `/dymod` → 工坊「Read character」成功，诊断载荷为空或为下一条明确错误。
- [ ] 工坊预览 → 保存能写回卡片正则/脚本/世界书，且有确认与失败回滚。
- [ ] MVU 世界书读取错误消失，面板与变量解析回归通过。
- [ ] 注入提示词有请求体级断言（假服务或单测）。
- [ ] 单元测试、桥测试、`assembleRelease`、`lintRelease` 全绿；`docs/VALIDATION.md`、`docs/PLUGINS.md`、`docs/COMPATIBILITY.md`、`release/notes-*.md` 更新。
- [ ] 交付 APK 重新签名、记录 SHA-256，并把结论写进新的 `HANDOVER-*.md`。
