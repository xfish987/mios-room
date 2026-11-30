<!-- dsh-context-guard:ledger:begin -->
### 🗜️ 压缩账（自动追加，勿手改）

| # | 时间 | 会话 | 压缩前峰值 | 尺寸 | 累计花费 | 改过文件 | 事件 |
|---|---|---|---|---|---|---|---|
| 1 | 2026-11-26 13:18 | session… | 41.3% | ≈112K/272K | — | 0 | 5634a7c… |
| 2 | 2026-11-26 13:19 | eb0bb00… | 43.3% | ≈118K/272K | — | 0 | 9b8fb2b… |
| 3 | 2026-11-26 13:19 | eb0bb00… | 43.3% | ≈118K/272K | — | 0 | e30846c… |
| 4 | 2026-11-26 13:20 | eb0bb00… | 43.3% | ≈118K/272K | — | 0 | 574b13b… |
| 5 | 2026-11-26 13:20 | session… | 41.1% | ≈112K/272K | — | 0 | 5de08dc… |
| 6 | 2026-11-26 13:27 | session… | 41.1% | ≈112K/272K | — | 0 | d9cbba8… |
<!-- dsh-context-guard:ledger:end -->

<!-- dsh-context-guard:begin session-9fec2b12-51f8-4787-af7e-e839d6444ff4 -->

### 🤖 自动交接草稿（dsh-context-guard · 2026-11-26 12:08 · 占用 63%）

> 本块由插件在跨过 `warnRatio` 时**零 LLM 自动生成**：只有机器事实，**没有结论**。
> 请 agent 在下面「待补」里写结论 / 坑 / 下一步，或折进 `§0`/`§1` 后**把整块删掉**（它不参与人工编号）。

| 项 | 值 |
|---|---|
| 会话 | `session-9fec2b12-51f8-4787-af7e-e839d6444ff4` · 「聊天页预设与卡牌插件内置」 |
| 工作目录 | `D:\tools\mios-room` |
| 水位 | **62.8%** |
| 规模 | 5 轮 · 调用数未知 |
| 花费 | （账本无数据） |
| 时间 | 2026-11-26 10:43 → 2026-11-26 12:08 |

**改过的文件**（最近 0 个，倒序去重） · 已核 2026-11-26 12:08；无标记 = 本机存在

- （本次会话没有 `write` 类文件操作）

**最近 5 轮的诉求 / 回应摘要**

- **T1** 诉求：`新增改动： 1.在聊天页右上角三个点里面，点开要有个预设选择的选项，点进去可以进入预设页选择预设，…` ｜ 回应：`## 已完成 ### 1. 聊天模式「模型返回错误，已保留接收内容」 - 根因处理：流式 chunk 里的 '"error": null' 不再被误判为失败；真正的 error 对象会区分额度不足、上下文超限、模型不存在、服务繁忙等。 -…`
- **T2** 诉求：`卡的远程图片 / Google Fonts / CDN 按项目约定继续拦截，不能拦截要让图片正常显…` ｜ 回应：`—`
- **T3** 诉求：`不过有点，这些插件最初是因为sillytavern没有这些功能，作者才写出来的，我们的APP要怎么…` ｜ 回应：`## 结论：不直接安装 SillyTavern 扩展，改成 App 内置的“同能力插件宿主” Tavern Helper 是浏览器扩展，依赖 SillyTavern 的父窗口、聊天 DOM、扩展管理页和事件总线；把它的安装包塞进 App…`
- **T4** 诉求：`为什么不支持完整酒馆语言，是用不上吗？` ｜ 回应：`不是“用不上”，而是**这两张卡确实只用到极少几个命令**，而完整 STscript 是另一套规模很大的脚本语言。当前实现是按“卡片实际调用面”做兼容，不是故意阉割。 ## 这两张卡实际用了什么 我扫描了两张卡的 'first_mes'、…`
- **T5** 诉求：`—` ｜ 回应：`## 关于“为什么不支持完整酒馆语言” 不是完全用不上，而是**这两张卡确实只用到极少数 STscript 命令**。我扫描了两张卡的开场、正则面板和 'tavern_helper' 脚本： - 'v3.3.5 魔法少女'：'trigge…`

**待补（由 agent 写）**
<!-- dsh-context-guard:todo:begin -->

- [x] 结论：
  - 工作区里压着 **0.4.11 → 0.5.0 四个版本的未提交改动**：`git HEAD` 仍是 `bbe2177`（0.4.10），`versionName=0.5.0 / versionCode=24`；`release/mios-room-0.4.13-release.apk`、`mios-room-0.5.0-release.apk` 与各自 notes 已产出，但都还没 commit / tag / GitHub Release。
  - 插件体系（0.5.0）是「App 原生兼容实现」，不是装 ST 扩展：`tavern-bridge.js` 提供 `TavernHelper` / `SillyTavern` / `Mvu` / `toastr` / lodash 子集与常用 STscript 命令；卡片 `extensions.tavern_helper.scripts` 以 `<script type="module">` 注入；`settings.pluginStates` 控制四个开关，「远程素材与模块」放行 WebView 的 HTTPS 与 CSP `https:`。
  - 已验证：179 项单元测试 0 失败（`app/build/test-results/testDebugUnitTest`，12:08 生成）、`node scripts/test-tavern-bridge.cjs` 通过、`assembleRelease` + `lintRelease` 通过；0.5.0 已装机（versionCode 24），《道渊》启动页/面板/`triggerSlash('/send …')` 与 MVU zod schema 注册在模拟器上跑通。
  - 这两张卡真正用到的 STscript 只有十来个命令，所以当前实现是「按卡片实际调用面」兼容，不是把完整酒馆语言搬进来；这是设计取舍，不是漏做。
- [x] 踩过的坑 / 反直觉的地方：
  - WebView 的 `blockNetworkLoads` 必须随插件开关**实时改**并在变化时重载页面，否则开着「远程素材」也不发请求；同理 CSP 里的 `https:` 是开关的一部分，不是常量。
  - ES module 从 `https://<scope>.mio.local` 取本地资源（`/assets/*` 与字体）必须回 `Access-Control-Allow-Origin: *`，否则 module 加载被 CORS 拦掉。
  - `window.__MIO__` 的 JSON 必须把 `<` 转义成 `\u003c`，否则卡片正文里的 `</script>` 会提前闭合注入脚本。
  - Zod 4 要同时挂 `window.z` 和 `z.z`，卡片脚本才认；Vue / jQuery / js-yaml 必须用经典脚本注入，module 里的卡片脚本才看得到全局。
  - 卡片电影式启动页按 iframe 固定高度定位，分页阅读里会被裁；`ReaderDocument` 的 `#start-screen` CSS + `onPageFinished` 里的 JS 双重兜底才稳。
  - `tavern-bridge.js` 的 `/sendas`、`/sys`、`/comment`、`/delete` 只改**当前页面缓存**，不会写回 App 会话；要持久发送必须走 `/send`。
  - 沙箱：`gradlew` 要写 `C:\Users\admin\.gradle`，workspace-write 下会被拦，构建/测试需要一次完全权限；本会话还遇到工作区子目录写入被拒（已用官方 `diagnose-windows-sandbox-acl.ps1` 修 `docs/` 的权限）。
  - 文档里混进过转义残留：`docs/PLUGINS.md` 第 78 行有 U+0008（`\b` 吃掉了 `b`）、第 79 行有两个 U+0009（把 `t` 吃成制表符），`docs/VALIDATION.md` 第 136 行有 U+000B。已在本轮修掉。
- [x] 未做完 / 下一步：
  - 0.4.11 → 0.5.1 已在本地收进一个提交 `64677fe` 并打上 `v0.5.1` 标签；`bbe2177`（0.4.10 的修复）也一直没推送，本地比 `origin/main` 多 2 个提交。是否推送 / 发 GitHub Release 待用户确认。
  - **分页阅读的卡片脚本重复执行**（用户 12:14 反馈）已在 0.5.1 修复：模块脚本只在带内联 `<script>` 的卡片页挂载、`toastr` 按故事 90 秒去重、`getTavernHelperVersion()` 上报 `3.4.17`；同时修掉 0.5.0 引入的「有窄桥就吞掉滑动翻页」手势回归。模拟器实测三页来回翻动无提示，《道渊》面板页仍正常。
  - 《道渊》Workshop 依赖真实 SillyTavern 父窗口，宿主形态差异，不打算装；它的面板页仍会提示 Workshop 不可用（属卡片自身的限制提示）。
  - `道渊小手机` 外链 CDN 不可达时脚本会失败。
  - 0.5.0/0.5.1 只有模拟器验收，没有实体手机；备份恢复演练、长会话性能仍未覆盖。
<!-- dsh-context-guard:todo:end -->

<!-- dsh-context-guard:end -->

<!-- dsh-context-guard:begin session-152059bd-042c-4fd1-81f8-5b2c51cee2d0 -->

### 🤖 自动交接草稿（dsh-context-guard · 2026-11-26 12:57 · 占用 53%）

> 本块由插件在跨过 `warnRatio` 时**零 LLM 自动生成**：只有机器事实，**没有结论**。
> 请 agent 在下面「待补」里写结论 / 坑 / 下一步，或折进 `§0`/`§1` 后**把整块删掉**（它不参与人工编号）。

| 项 | 值 |
|---|---|
| 会话 | `session-152059bd-042c-4fd1-81f8-5b2c51cee2d0` · 「角色卡导入自动适配与加载提示修复」 |
| 工作目录 | `D:\tools\mios-room` |
| 水位 | **53.2%** |
| 规模 | 5 轮 · 调用数未知 |
| 花费 | （账本无数据） |
| 时间 | 2026-11-26 12:09 → 2026-11-26 12:57 |

**改过的文件**（最近 0 个，倒序去重） · 已核 2026-11-26 12:57；无标记 = 本机存在

- （本次会话没有 `write` 类文件操作）

**最近 6 轮的诉求 / 回应摘要**

- **T1** 诉求：`@HANDOVER.md 接着这份交接继续。请先把「待补」补完再继续任务。` ｜ 回应：`## 1. 先把「待补」补完了 [HANDOVER.md](HANDOVER.md) 里的结论 / 坑 / 下一步已按证据写实，核心几条：0.4.11–0.5.0 一直压在工作区没提交（HEAD 还停在 0.4.10 的 'bbe2177…`
- **T2** 诉求：`《道渊》面板页仍会提示 Workshop 需要真实 SillyTavern 父窗口；没有内联脚本的…` ｜ 回应：`已切换为不弹出审批请求。此次设置变更不会自动执行上一轮的修复规划；目前没有修改代码或发布新版本。`
- **T3** 诉求：`我不推荐，因为以后还有其他卡也是这个情况怎么办，又要重新做适配，你的方案太一次性` ｜ 回应：`上一版方案里应该删掉的是“给《道渊》单独做适配”。**建议新增一个内置的「卡片运行时」，扩展现有 Tavern Helper 兼容层，而不是每张卡配一个插件。** 《道渊》和《魔法少女》是验收样本，不是代码里的特殊分支；旧卡也不需要改格式…`
- **T4** 诉求：`那样只能让你来适配卡了，你能做成，我直接导入这样的角色卡，就能自动适配吗？` ｜ 回应：`—`
- **T5** 诉求：`继续` ｜ 回应：`—`
- **T6** 诉求：`继续` ｜ 回应：`—`

**待补（由 agent 写）**
<!-- dsh-context-guard:todo:begin -->

- [x] 结论：
  - 0.5.2 已完成「通用自动运行适配」：故事级宿主 WebView + 同源 runner iframe，卡片脚本每次进入只执行一次；最新回复页的「✦ 卡片浮层」打开卡片自己的悬浮 UI；通知按进入令牌去重。
  - Workshop 已通过公共能力推进到 bootstrap、`/dymod` 注册、远程控制器与 `DaoyuanWorkshopAPI` 发布；不再报 "Accessible SillyTavern parent window was not found" 或 "slash-command API is unavailable"。
- [x] 踩过的坑 / 反直觉的地方：
  - 宿主 WebView 若用 `offset(-20000)` 移出屏幕，`100vh/100dvh` 会解析成 0，卡片整层高度为 0；改为同屏透明 + `isEnabled=false` 收起，并用 `innerHeight` 修复高度为 0 的 fixed 容器。
  - Workshop 顶层读取 `SillyTavern.SlashCommandParser`，不只看 `getContext()`；`initializeGlobal(name, value)` 必须真的挂全局，否则报 public API publication failed。
  - Workshop 会请求宿主源下的 `/version` 与 `/api/worldinfo/get`，必须由 WebView 拦截返回；远程 iframe 还要求 `frame-src https:`，否则 postMessage 的接收窗口 origin 是 `null`。
- [x] 未做完 / 下一步：
  - Workshop 快照抓取仍报 `Workshop Tavern session character changed`，正则/脚本/世界书写回链路未实现；《道渊》没有可见 Workshop 启动按钮，需 `/dymod`。
  - `道渊小手机` 外链运行时仍可能 CDN 不可达；实体手机、长会话和多卡并发未测。
  - 0.5.2 release APK 已产出（`release/mios-room-0.5.2-release.apk`，SHA-256 `51f61dbb900469da926acbdb5997129543b66a31a2668373b9e704d07619702c`），未提交/未推送。
<!-- dsh-context-guard:todo:end -->

<!-- dsh-context-guard:end -->

<!-- dsh-context-guard:begin session-a0de5763-7a1a-4d76-a2d7-464711ce90f5 -->

### 🤖 自动交接草稿（dsh-context-guard · 2026-11-30 09:01 · 占用 52%）

> 本块由插件在跨过 `warnRatio` 时**零 LLM 自动生成**：只有机器事实，**没有结论**。
> 请 agent 在下面「待补」里写结论 / 坑 / 下一步，或折进 `§0`/`§1` 后**把整块删掉**（它不参与人工编号）。

| 项 | 值 |
|---|---|
| 会话 | `session-a0de5763-7a1a-4d76-a2d7-464711ce90f5` · 「总结提示词升级与APK打包」 |
| 工作目录 | `D:\tools\mios-room` |
| 水位 | **51.7%** |
| 规模 | 28 轮 · 调用数未知 |
| 花费 | （账本无数据） |
| 时间 | 2026-11-28 11:50 → 2026-11-30 09:01 |

**改过的文件**（最近 0 个，倒序去重） · 已核 2026-11-30 09:01；无标记 = 本机存在

- （本次会话没有 `write` 类文件操作）

**最近 6 轮的诉求 / 回应摘要**

- **T23** 诉求：`最后一条提示词，我想改深度，竟然改不了数字，修理这个预设BUG顺便把这条改为深度0，然后打包` ｜ 回应：`这条没有丢，之前它只是“普通条目”，还没成为开关；现在这两项都已补上，0.5.27 也已打包。 ## NSFW词汇 现状 - **发送顺序中的位置**：'52. ----------\| ✅NSFW词汇'，紧接在「BL补充」之后、「美化模块…`
- **T24** 诉求：`最后一个改动，把Gemini Jaibreak的角色改为user角色（而不是系统），且在提示词末尾…` ｜ 回应：`—`
- **T25** 诉求：`最后一个改动，把Gemini Jaibreak的角色改为user角色（而不是系统），且在提示词末尾…` ｜ 回应：`改完并打包了。 ## 改动 最后一条 '----------\|☑️ Gemini Jaibreak'： - 角色：system → **user** - 位置：仍在深度 0（末尾插入） - 正文末尾追加英文（原文照录）： > Write…`
- **T26** 诉求：`## Approved ### Pre-analysis - Thinking Intensity…` ｜ 回应：`我顺手把上一轮那个“审稿块没隐藏”的问题也一并修好并打包了。 ## 新增：预设 token 数 - **设置 → 预设**：每张预设卡片的小字里追加「约 N tokens」 - **切换预设**：同样显示，按当前会话的选项状态计算 - *…`
- **T27** 诉求：`你告诉我你的正则改成啥样了，不要动，就直接说结论` ｜ 回应：`没有改动，直接给结论。两条正则现在是这样（都在预设「MIO的月亮奶酪 → 正则」里）： **1. 隐藏审稿** ''' /[\s\S]*?###\s*Main Response[ \t]*\r?\n*/i ''' - 替换为空；'i' =…`
- **T28** 诉求：`你的正则1，依然没能覆盖全部情况。 ## Approved ### Pre-analysis -…` ｜ 回应：`结论：**你这段文本，正则 1 能匹配，理论上会被隐藏。** 我用同一条表达式实际跑过： ''' /[\s\S]*?###\s*Main Response[ \t]*\r?\n*/i ''' 从 '## Approved' 开头一直匹配到…`

**待补（由 agent 写）**
<!-- dsh-context-guard:todo:begin -->

- [ ] 结论：
- [ ] 踩过的坑 / 反直觉的地方：
- [ ] 未做完 / 下一步：
<!-- dsh-context-guard:todo:end -->

<!-- dsh-context-guard:end -->
