# Mio’s room 开发约定

- 独立原生 Android 工程，Kotlin + Compose；不引入 React 或依赖 TRPG 服务器。经用户于 2026-11-04 明确授权，仅消息正文允许使用 WebView 渲染本地 HTML/CSS/JavaScript 与 Markdown；禁止原生密钥接口、文件访问和外部网络加载。
- 只有显式 AI 操作调用网络。所有聊天、角色、配置、向量与检索本地完成，字体和素材打包。
- API key 通过 Keystore 加密，禁止输出到日志、Git、备份、截图或 CI。
- 阅读 UI 保持奶白、雾紫、鼠尾草低饱和风格；48dp 触控目标、中文正文优先。
- 旧 AIRP 来自 TRPG 提交 881cddf；按 MIGRATION.md 逐项迁移，不能把待迁移功能宣称为支持。
- 开发运行单元测试、构建、模拟器交互；没有真实 API 验收时如实注明。
- 不应用 TRPG 的 ECS/蒲公英/服务器发布流程。本项目当前只交付 Android APK。
- 生产发布前确定长期签名、数据库迁移和备份策略；不使用 destructive migration。
