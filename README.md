# Mio’s room

本地优先的原生 Android AIRP 阅读应用。Kotlin + Jetpack Compose，无 React、账号、自建服务端或遥测；仅消息正文使用受限本地 WebView 渲染 Markdown / HTML / CSS / JavaScript。只有用户调用 AI 功能时联网。

## 0.3.1 沉浸阅读与流式更新

- 点击正文中间区域收起上下栏，正文随布局扩展；再次点击恢复，返回键也可退出沉浸阅读。
- 流式输出在同一网页中更新，保留已有正文节点和阅读位置，生成期间可自由上下滑动。
- 支持 `#### *文字*` 等标题内嵌斜体 Markdown，标题字号和间距与正文阅读方案协调。
- 本机使用独立长期签名生成 APK，签名材料不进入 Git；首次从历史测试签名版切换时需备份后重装。

## 阅读与记忆

- 一条消息一页的阅读模式：左右翻页、长文页内滚动、阅读目录、回到末页、按发送者显示头像背景。
- 阅读方案支持新增、重命名、另存为、删除、启用及整页预览；背景/字体本机导入、头像位置/大小/透明度和完整正文排版控制。
- Markdown、消息内嵌 HTML/CSS/JavaScript 与动效在本地运行；不加载外部脚本、远程图片或网页，也不接入原生密钥接口。
- 角色已有会话时从联系人继续最近会话；聊天室内新建、切换、重命名和删除独立会话。
- DeepSeek / 自定义多渠道，分别保存模型、参数和加密密钥；主动拉取模型后从下拉列表选择。
- 内置 RONG × Rhea 緋墨書房 V8-1（77 个提示词、8 条正则），房间内图标折叠选项；预设内管理正则。
- SillyTavern prompts / prompt_order 编排、固定动态标记、变量宏、前后置指令与世界书。
- CCv3 / CCv2 JSON、PNG 导入；标准 CCv3 JSON / PNG 导出；角色内嵌世界书编辑子页。
- 多用户身份与默认激活；用户和 AI 角色都可使用系统照片选择器授权所选图片作为本地头像。
- 手动触发的长期记忆整理、逐字证据校验、可恢复任务队列、手动向量索引与关键词/语义混合召回；不在启动或后台自动调用模型。
- 完整本地 ZIP 备份可保存聊天、角色图片、阅读外观、自选字体和渠道设置；密钥排除在备份之外。旧 JSON 备份仍可导入。
- 首页横幅、角色页、设置页和阅读/聊天背景统一使用本地打包素材；中文宋体字重随包提供。

使用入口、格式规范和兼容边界见 [兼容说明](docs/COMPATIBILITY.md)。以下为 0.1.0 已有基础：

- 最近聊天、联系人、设置；奶白 / 雾紫 / 鼠尾草配色，专属生成图标及本地 Lucide 图标。
- 本地角色、用户人设、独立故事、阅读式聊天、草稿与阅读字号行距。
- HTTPS Chat Completions 兼容 API、SSE 流式正文、停止、保留部分回复、编辑/删除和重新生成。
- 提示词编辑、排序、启用、角色/深度、基础变量、会话选项、分组互斥、基础 SillyTavern JSON 导入。
- 按故事隔离的手动记忆、智谱/自定义向量 API、本地关键词+向量召回；来源消息修改后移除关联记忆。
- 本地 JSON 备份与恢复（不含 API 密钥和偏好设置）。

首次打开带有 Mio 的内置开场与固定头像，不调用 AI。API 密钥由 Android Keystore 保护，系统云备份关闭。不应将密钥、用户数据库、备份或签名文件提交到仓库。

## 开发

JDK 17+、Android SDK 36。`local.properties` 指定 SDK 路径，或配置 `ANDROID_HOME`。

```powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest
```

开发 APK：`app/build/outputs/apk/debug/app-debug.apk`，使用 debug 签名，仅用于开发验收，不是正式发布包。

本机最新签名 APK：`release/mios-room-0.3.1-release.apk`，SHA-256 在同目录的 `.apk.sha256` 文件中。`release/` 与签名材料均不纳入 Git。长期签名的本机配置与迁移说明见 [签名说明](docs/LOCAL_SIGNING.md)，验收边界见 [发布准备记录](docs/RELEASE_READINESS.md)。

在已配置签名的本机重新打包：

```powershell
.\scripts\build-release.ps1 -LocalSigning
```

安装历史预览包可运行：

```powershell
adb install -r release/mios-room-0.2.0-preview.apk
```

首次使用可离线浏览内置开场；实际聊天前，在设置的 AI 连接中填写 HTTPS 地址、模型及密钥并保存，再手动测试连接。向量密钥在记忆模型中单独设置。当前能力与验收限制见 [验收记录](docs/VALIDATION.md)。

## 迁移范围

原 TRPG AIRP 基线：`881cddf1b12558795cc9e633b3c4d8d2818b2294`。已提取参考规则，不依赖原项目或服务器运行。完整范围和限制见 [迁移清单](docs/MIGRATION.md)。

首版 Room 用单个版本化文档事务保存小规模数据；后续长会话需拆分消息/向量表、分页与增量写入。这里没有将初版存储实现描述为已完成的大规模记忆引擎。

应用内所有运行期网络出口位于 `AiClient.kt`：用户主动拉取模型、发送/重生成/测试聊天、手动生成记忆向量，以及启用记忆后发送时的查询向量。无启动联网、云同步、后台定时摘要或自动更新。

图标许可见 `docs/LUCIDE-LICENSE.txt`；生成应用图标见 `artwork/README.md`。
