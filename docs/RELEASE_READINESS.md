# 发布准备

## 0.4.10 本机长期签名包（2026-11-18）

- 交付 `release/mios-room-0.4.10-release.apk`：versionName 0.4.10、versionCode 20；88,151,515 字节，SHA-256 `82d8745d2ec05e52e9dadf606d8a020b92a3d8c22ddf69999bb2fc2929b171a0`。
- 沿用 0.3.1–0.4.9 长期签名，v2 校验通过；证书与 0.4.9 一致，覆盖安装路径不变（本轮未做保留数据的覆盖升级实测）。
- 122 项单元测试通过、Lint 0 errors / 27 warnings。
- 内容：聊天空回复可从用户气泡重新生成；用户气泡可编辑/删除；HTTP 错误提示更具体。
- 模拟器已验收长按/点按菜单、旧回复删除、用户消息编辑；真实 API 重新生成与错误提示待真机。

剩余发布门槛：真机覆盖升级与备份恢复演练；真实 API 下重新生成；长会话性能。

以下保留历史记录。

## 0.4.9 本机长期签名包（2026-11-17）

- 交付 `release/mios-room-0.4.9-release.apk`：versionName 0.4.9、versionCode 19；88,151,519 字节，SHA-256 `663329ba717fdcb2796e5285bd87020cc0d7ead83d9ab915f649c2a1bd014abf`。
- 沿用 0.3.1–0.4.8 长期签名，v2 校验通过；覆盖安装保留数据。
- 115 项单元测试通过、Lint 0 errors / 27 warnings。
- 内容：存档删除/合并与跨存档去重、前台每 10 分钟维护。

剩余发布门槛：删除/合并 UI 真机点按；备份恢复演练；真机长会话性能。App 内 GLM 向量写入已验收（17 条 512 维）。

以下保留历史记录。

## 0.4.8 本机长期签名包（2026-11-17）
 本机长期签名包（2026-11-17）

- 交付 `release/mios-room-0.4.8-release.apk`：versionName 0.4.8、versionCode 18；88,151,519 字节，SHA-256 `8347c3b7a0d3dc6b0688297f97871ffeeff8509021516dace3260716d1839620`。
- 沿用 0.3.1–0.4.7 长期签名，v2 校验通过；覆盖安装保留数据。
- 113 项单元测试通过、Lint 0 errors / 27 warnings。
- 内容：记忆存档制（启动/选择/重命名/共享）、进入会话自动补齐、新会话默认关闭。

剩余发布门槛：App 内 GLM 向量端到端；存档删除/合并；真机验收与长会话性能；备份恢复演练。

以下保留历史记录。

## 0.4.7 本机长期签名包（2026-11-17）
 本机长期签名包（2026-11-17）

- 交付 `release/mios-room-0.4.7-release.apk`：versionName 0.4.7、versionCode 17；88,135,135 字节，SHA-256 `cd0e7fac7c3ed7120dac0b4d8e2ff2b253faa9d26461b6341a781b720381ddb7`。
- 沿用 0.3.1–0.4.6 长期签名，v2 校验通过；覆盖安装保留数据。
- 111 项单元测试通过、Lint 0 errors / 27 warnings。
- 内容：古风（晋江古风·仙侠）与晋江文风；记忆总结表、自动整理开关与进度、章节索引、召回条数生效、会话记忆继承。

剩余发布门槛：真机验收与长会话性能；App 内 GLM 向量端到端验收；备份恢复演练；异机密钥恢复演练。

以下保留历史记录。

## 0.4.6 本机长期签名包（2026-11-17）
 本机长期签名包（2026-11-17）

- 交付 `release/mios-room-0.4.6-release.apk`：versionName 0.4.6、versionCode 16；88,118,507 字节，SHA-256 `45b04c761a52452a52c1bc459dcc0d6febc4b60164bd7e82df8d62d41145c8d1`。
- 沿用 0.3.1–0.4.5 长期签名，v2 校验通过；覆盖安装保留数据。
- 110 项单元测试通过、Lint 0 errors / 27 warnings。
- 内容：回到阅读/去聊天改为切换会话；聊天模式锁定聊天预设；新增「先回应」；修复多条气泡闪烁。

剩余发布门槛：真机验收与长会话性能；备份恢复演练；Embedding / 记忆摘要真实调用；异机密钥恢复演练。

以下保留历史记录。

## 0.4.5 本机长期签名包（2026-11-17）
 本机长期签名包（2026-11-17）

- 交付 `release/mios-room-0.4.5-release.apk`：versionName 0.4.5、versionCode 15；88,118,239 字节，SHA-256 `91951616028689df7d9236fc4c38d6b67a88dc3989fff54a98b7b83f8ba78d26`。
- 沿用 0.3.1–0.4.4 长期签名，证书 `82d7121a…1af142e`，v2 校验通过；覆盖安装保留数据。
- 109 项单元测试通过、Lint 0 errors / 27 warnings。
- 内容：会话管理聊天/故事分区；输入栏跟随键盘；新建聊天 0 条；重进历史不重播动画、无残留输入中圆点；卡片预览去掉时间戳。
- 真机键盘与长会话性能仍需观察。

剩余发布门槛：真机验收与长会话性能；备份恢复演练；Embedding / 记忆摘要真实调用；异机密钥恢复演练。

以下保留历史记录。

## 0.4.4 本机长期签名包（2026-11-17）
 本机长期签名包（2026-11-17）

- 交付 `release/mios-room-0.4.4-release.apk`：versionName 0.4.4、versionCode 14；88,118,239 字节，SHA-256 `34b5b62bf19199f0a2815e91454381e977cfd5afd09f2fa46e0eeabf25aa557b`。
- 沿用 0.3.1–0.4.3 长期签名，证书 `82d7121a…1af142e`，v2 校验通过；覆盖安装保留 0.4.3 的聊天、角色与密钥数据。
- `scripts/build-release.ps1 -LocalSigning`：109 项单元测试通过、Lint 0 errors / 27 warnings、release 构建与签名校验通过。
- 内容：聊天预设拆成多条提示词；时间戳带日期（界面隐藏日期）；认识第几天/隔几天由应用计算并注入；情绪决定条数（1–5，多数 1–2）；纯线上设定；输入栏整行；模式切换同步预设。
- 真机观感与长会话性能仍需观察。

剩余发布门槛：真机观感与长会话性能；实体手机验收；发布设备备份导出/恢复演练；Embedding / 记忆摘要真实调用；异机密钥恢复演练。

以下保留历史记录。

## 0.4.3 本机长期签名包（2026-11-17）

## 0.4.2 本机长期签名包（2026-11-17）

- 交付 `release/mios-room-0.4.2-release.apk`：versionName 0.4.2、versionCode 12；88,116,867 字节，SHA-256 `d8605033b6076fdefba0c46b71dd8b01078772485d927e923de4c9cdba39e889`。
- 沿用 0.3.1–0.4.1 长期签名，证书 `82d7121a…1af142e`，v2 校验通过；覆盖安装保留 0.4.1 的聊天、角色与密钥数据。
- `scripts/build-release.ps1 -LocalSigning`：102 项单元测试通过、Lint 0 errors / 27 warnings、release 构建与签名校验通过。
- 内容：聊天条数改为 1–3 条按内容变化（不再固定 2 条）；新建角色只填名字即可直接开聊天（模拟器实测）。
- 真机观感与长会话性能仍需观察。

剩余发布门槛：多条气泡动画观感与长会话性能；实体手机验收；发布设备备份导出/恢复演练；Embedding / 记忆摘要真实调用；异机密钥恢复演练。

以下保留历史记录。

## 0.4.1 本机长期签名包（2026-11-17）

- 交付 `release/mios-room-0.4.1-release.apk`：versionName 0.4.1、versionCode 11；88,116,867 字节，SHA-256 `75e43866bcb43d0ad9a559e04ab69d524b857ba8d9260fd8940f24b9f398dbdc`。
- 沿用 0.3.1–0.4.0 长期签名，证书 `82d7121a…1af142e`，v2 校验通过；覆盖安装保留 0.4.0 的聊天与密钥数据。
- `scripts/build-release.ps1 -LocalSigning`：102 项单元测试通过、Lint 0 errors / 27 warnings、release 构建与签名校验通过。
- 内容：聊天回复改为「一行一条 + 行首故事时间」，应用按句拆分长回复；专属预设改第一人称直接聊天，聊天模式不注入角色卡输出格式；阅读模式自动去掉时间戳。
- 真实 DeepSeek 抽测分行、拆分与模式切换；多条气泡动画观感与长会话性能仍需真机观察。

剩余发布门槛：真机观感与长会话性能；实体手机验收；发布设备备份导出/恢复演练；Embedding / 记忆摘要真实调用；异机密钥恢复演练。

以下保留历史记录。

## 0.4.0 本机长期签名包（2026-11-17）

- 交付 `release/mios-room-0.4.0-release.apk`：versionName 0.4.0、versionCode 10；88,116,863 字节，SHA-256 `6ef270805414d3f6f520aaa31dbbb583301c2ba1a306b86084c67cf1a1cf37d4`。
- 沿用 0.3.1–0.3.5 本机长期 RSA 4096 签名，证书 `82d7121a…1af142e`，v2 校验通过；同签名覆盖安装保留 0.3.5 的聊天与渠道密钥数据。
- `scripts/build-release.ps1 -LocalSigning` 真实执行：97 项单元测试通过、Lint 0 errors / 27 warnings、release 构建与签名校验通过；模拟器 17 项仪器测试通过（1 项真实 API 用例按设计跳过）。
- 内容：聊天模式（气泡、`Story.mode`、首页最近聊天、会话分组与模式切换）、捆绑预设「细语 · 聊天模式」；设计见 [CHAT_MODE.md](CHAT_MODE.md)。
- 真实 DeepSeek 抽测聊天格式与模式切换；多条气泡与模型节奏仍需更多真实对话观察。

剩余发布门槛：多气泡节奏与长会话性能观察；实体手机验收；发布设备备份导出/恢复演练；Embedding / 记忆摘要真实调用；异机密钥恢复演练。

以下保留历史记录。

## 0.3.5 本机长期签名包（2026-11-17）

- 交付 `release/mios-room-0.3.5-release.apk`：versionName 0.3.5、versionCode 9，aapt2 元数据校验一致；88,065,753 字节，SHA-256 `21b1c6d22eed1ab6ea4f897542db94c149130b4d6bea79e838bdcb22d85ed34c`。
- 沿用 0.3.1–0.3.4 本机长期 RSA 4096 签名，证书 SHA-256 `82d7121a689afb1743b0efb969a94ad923151f38edb01080e12d9598e1af142e`，v2 校验通过；同签名可覆盖安装、不清数据。
- `scripts/build-release.ps1 -LocalSigning` 真实执行：90 项单元测试通过、Lint 0 errors / 27 warnings、release 构建与签名校验通过；模拟器 17 项仪器测试通过（1 项真实 API 用例按设计跳过）。
- 内容：绯墨书房预设新增「小说模式」「时间地点」两个房间选项与 `<plan>` 隐藏正则；预设增量升级到 v4，保留用户编辑、选项覆盖与聊天记录。
- 模拟器已实测 0.3.4 → 0.3.5 覆盖升级：数据库核对两个选项就位，小说模式按房间保存。

剩余发布门槛：实体手机验收；发布设备备份导出/恢复演练；小说模式的真实模型输出验收；Embedding / 记忆摘要真实调用；异机密钥恢复演练。

以下保留历史记录。

## 0.3.4 本机长期签名包（2026-11-17）

- 交付 `release/mios-room-0.3.4-release.apk`：versionName 0.3.4、versionCode 8，aapt2 元数据校验一致；88,063,941 字节，SHA-256 `0b62de73f35e2102409541030d105ccedf4401193691c9d6813db2158eb4e87f`。
- 沿用 0.3.1–0.3.3 本机长期 RSA 4096 签名，与 0.3.3 证书一致；证书 SHA-256 `82d7121a689afb1743b0efb969a94ad923151f38edb01080e12d9598e1af142e`，APK Signature Scheme v2 校验通过。同签名可覆盖安装、不清数据，请勿卸载。
- 调用方已真实运行 `scripts/build-release.ps1 -LocalSigning`，包含单元测试、release 构建和 release Lint；86 项单元测试通过（0 失败 / 0 错误 / 0 跳过），Lint 0 errors / 27 warnings。
- `mios_release_qa` 模拟器 17 项仪器测试通过（0 失败、1 项真实 API 用例按设计跳过）。首次冷启动整套中 `centerTapExpandsBodyAndRestoresBarsWithoutLosingScroll` 曾有 1 次滚动断言失败，单独复跑 3/3 通过；记录为既有 flaky，计数口径及原始证据见 [验收记录](VALIDATION.md)。
- 模拟器卸载旧 debug 包后安装 release 成功，冷启动、继续故事进入阅读、RONG × Rhea 会话选项与设置页检查完成，`dumpsys package` 版本一致；飞行模式离线 smoke 4 项通过。
- 已在模拟器实测 0.3.3 → 0.3.4 覆盖安装（未卸载）：版本号更新，0.3.3 下写入的草稿保留。
- 本轮新增：角色卡自带正则、角色卡输出格式、重写后的内置 Mio 角色卡与可折叠情景状态栏。真实 API 完成 DeepSeek 聊天验收（拉取模型 + 两轮生成 + 状态栏渲染），临时测试 key 已从设备移除。

剩余发布门槛：实体手机验收；发布设备的备份导出/恢复演练（本轮未重做）；Embedding / 记忆摘要的真实供应商验收（本轮只有聊天 key）；异机密钥恢复演练。签名延续及模拟器重装不替代这些验收，不宣称全部生产发布门槛完成。

已发布：tag `v0.3.4` 与 GitHub Release（附件 APK 与 `.sha256`），https://github.com/xfish987/mios-room/releases/tag/v0.3.4 。

以下保留历史记录。

## 0.3.1 本机长期签名包（2026-11-04）

已建立本机长期签名并产出 `release/mios-room-0.3.1-release.apk`（versionCode 5）。65 项单元测试及 release 构建 / Lint 通过，APK 签名验证通过。三项新增交互通过模拟器专项；末次完整回归仍有 1 项 JavaScript 回调超时，真实 API 用例跳过，详见 `VALIDATION.md`。

长期签名位置、DPAPI 密码保存方式及首次切换安装步骤见 `LOCAL_SIGNING.md`。本地副本不等于离线容灾备份；实体手机、长期签名包安装升级、异机密钥恢复仍待验收。因此本包作为长期签名候选版留档，不宣称全部生产发布门槛已完成。

以下保留 0.3.0 当时的历史记录。

## 当前状态

0.3.0（versionCode 4）功能验收在本机完成，正式发布仍未就绪。项目只交付 Android APK，不配置 TRPG 服务端发布流程。

- `:app:testDebugUnitTest :app:assembleDebug :app:lintDebug`：64 项单元测试通过，debug 构建通过，Lint 0 错误、27 条警告。平台 EXIF 已换为 AndroidX；剩余主要为依赖版本/版本目录、Compose 风格和 WebView 手势无障碍提示。
- `:app:connectedDebugAndroidTest`：11 项通过，真实 API 测试因未注入私有凭据而跳过；真实 DeepSeek 聊天/摘要及智谱向量/混合召回已通过单独的 opt-in 模拟器测试。
- 备份恢复已在模拟器通过，覆盖真实头像、字体、草稿、世界书、外观设置、密钥隔离和旧 JSON 备份兼容。
- 当前 Android APK 仍由 debug key 签名。不得将其改名成 release 或宣称为正式签名包。
- 无签名凭据执行 `:app:assembleRelease` 会在 Gradle 配置阶段失败，阻止生成或误发未签名 APK。

## 数据与恢复

当前 Room schema v1 保存一个带版本字段的本地 JSON 文档。此格式作为已有安装数据必须向前兼容；后续 schema 只允许显式、可验证、非破坏迁移。升级策略详见 [MIGRATION.md](MIGRATION.md)。

正式版继续提供用户主动导出的 ZIP 备份：内容包含角色/用户头像、聊天、记忆、世界书、渠道与阅读外观设置、自选字体；API 密钥由 Android Keystore 加密并排除。首次正式发布前需在发布设备上完成备份导出后卸载重装恢复演练，并保留恢复结果证据。

## 签名与 APK

正式签名必须使用长期 Android upload/release keystore。私钥、alias 与密码不得进入仓库、APK、日志或 CI 日志；CI 只能从受限的加密 secret 注入。密钥需有两份离线加密备份，并验证恢复后可签名同包名的升级 APK。Gradle release variant 已要求从进程环境注入签名材料，本机安全输入入口为 `scripts/build-release.ps1`。当前环境尚无经确认并完成双备份演练的 release keystore，因此不生成或发布假正式包。

正式打包前需完成：

- 建立长期 keystore 和安全密码保管；登记 SHA-256 证书指纹并验证离线备份可恢复。
- 配置 release variant 的签名凭据注入，构建 `assembleRelease`，使用 `apksigner verify --verbose --print-certs` 校验证书身份。
- 在保留用户数据的设备上验证正式签名升级安装，检查 versionCode 单调递增及 API 密钥仍可解密。
- 生成 APK SHA-256 校验文件和中文安装说明；仅交付 release 签名 APK。
- 完成真机安装、冷启动、离线阅读、AI 显式联网、备份恢复和 360dp 窄屏交互验收。

## 当前迁移边界

完整 AIRP / SillyTavern 浏览器扩展宿主、MVU/STscript、CHARX、多媒体资产下载、群聊、自动后台记忆整理、完整宏兼容和跨进程阅读位置仍未实现。以 [MIGRATION.md](MIGRATION.md) 与 [COMPATIBILITY.md](COMPATIBILITY.md) 为准，不作为本版已支持能力宣传。

