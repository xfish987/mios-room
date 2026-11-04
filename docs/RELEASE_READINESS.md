# 发布准备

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
