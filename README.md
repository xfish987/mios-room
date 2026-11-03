# Mio’s room

本地优先的原生 Android AIRP 阅读应用。Kotlin + Jetpack Compose，无 React、WebView、账号、自建服务端或遥测。只有用户调用 AI 功能时联网。

## 0.2.0 基础体验

- 角色已有会话时从联系人继续最近会话；聊天室内新建、切换、重命名和删除独立会话。
- DeepSeek / 自定义多渠道，分别保存模型、参数和加密密钥；主动拉取模型后从下拉列表选择。
- 内置 RONG × Rhea 緋墨書房 V8-1（77 个提示词、8 条正则），房间内图标折叠选项；预设内管理正则。
- SillyTavern prompts / prompt_order 编排、固定动态标记、变量宏、前后置指令与世界书。
- CCv3 / CCv2 JSON、PNG 导入；标准 CCv3 JSON / PNG 导出；角色内嵌世界书编辑子页。
- 多用户身份与默认激活；用户和 AI 角色都可使用系统照片选择器授权所选图片作为本地头像。

使用入口、格式规范和兼容边界见 [兼容说明](docs/COMPATIBILITY.md)。以下为 0.1.0 已有基础：

- 最近聊天、联系人、设置；奶白 / 雾紫 / 鼠尾草配色，专属生成图标及本地 Lucide 图标。
- 本地角色、用户人设、独立故事、阅读式聊天、草稿与阅读字号行距。
- HTTPS Chat Completions 兼容 API、SSE 流式正文、停止、保留部分回复、编辑/删除和重新生成。
- 提示词编辑、排序、启用、角色/深度、基础变量、会话选项、分组互斥、基础 SillyTavern JSON 导入。
- 按故事隔离的手动记忆、智谱/自定义向量 API、本地关键词+向量召回；来源消息修改后移除关联记忆。
- 本地 JSON 备份与恢复（不含 API 密钥和偏好设置）。

首次打开带一段明确标注的本地示例，不调用 AI。API 密钥由 Android Keystore 保护，系统云备份关闭。不应将密钥、用户数据库、备份或签名文件提交到仓库。

## 开发

JDK 17+、Android SDK 36。`local.properties` 指定 SDK 路径，或配置 `ANDROID_HOME`。

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
```

APK：`app/build/outputs/apk/debug/app-debug.apk`。初始交付为 debug 签名开发预览，正式签名方案尚未配置。

本机整理后的安装包：`release/mios-room-0.2.0-preview.apk`，校验文件：`release/SHA256SUMS.txt`。通过 USB 安装可运行：

```powershell
adb install -r release/mios-room-0.2.0-preview.apk
```

首次使用可离线浏览示例；实际聊天前，在设置的 AI 连接中填写 HTTPS 地址、模型及密钥并保存，再手动测试连接。向量密钥在记忆模型中单独设置。当前能力与验收限制见 [验收记录](docs/VALIDATION.md)。

## 迁移范围

原 TRPG AIRP 基线：`881cddf1b12558795cc9e633b3c4d8d2818b2294`。已提取参考规则，不依赖原项目或服务器运行。完整范围和限制见 [迁移清单](docs/MIGRATION.md)。

首版 Room 用单个版本化文档事务保存小规模数据；后续长会话需拆分消息/向量表、分页与增量写入。这里没有将初版存储实现描述为已完成的大规模记忆引擎。

应用内所有运行期网络出口位于 `AiClient.kt`：用户主动拉取模型、发送/重生成/测试聊天、手动生成记忆向量，以及启用记忆后发送时的查询向量。无启动联网、云同步、后台定时摘要或自动更新。

图标许可见 `docs/LUCIDE-LICENSE.txt`；生成应用图标见 `artwork/README.md`。
