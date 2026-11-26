# scripts/qa

模拟器排查用的临时工具。只在本机开发时使用，CI 不跑。

- `install-debug.ps1`：构建 debug APK、用本机 release 证书重签（保留 release 安装的数据）、安装并启动。debug 版才有 WebView 调试与 `CardSession` 日志。
- `cdp.mjs <match> <expr> [--await]`：在 WebView 主目标求值。`match` 取 `host`（`mio.local/session` 宿主页）、`page`（消息页）或 url/title 子串。
- `cdp-evalfile.mjs <file.js>`：把文件内容当函数体在宿主页执行，省去命令行转义。
- `cdp-ctx.mjs <origin> <expr>`：在指定 executionContext 求值，可进跨域 iframe（例如 `daoyuan.mayuworld.com` 的工坊）。
- `cdp-frame.mjs <urlSubstr> <expr>`：自动 attach 到 OOPIF / worker 目标再求值（工坊的 controller 在 worker 里）。
- `cdp-debug.mjs <triggerExpr>`：`Debugger.setPauseOnExceptions` + 触发，打印暂停栈，用于抓被 `catch` 吞掉的异常。

前置：`adb forward tcp:9222 localabstract:webview_devtools_remote_<pid>`，然后 `http://127.0.0.1:9222/json` 应能列出目标。

探测脚本（针对 Workshop 读卡问题保留，读失败时仍可用）：

- `probe-copy-details.js`：hook `navigator.clipboard.writeText`，点工坊的「Copy failure details」，输出完整诊断载荷。
- `probe-digest.js`：包裹 runner 里的角色/聊天/上下文接口，打印每次读数的摘要，用来判断数据是否抖动。
- `probe-shared-character.js` / `probe-shared-character-host.js`：验证「`context.character` 与 `characters[chid]` 是否同一实例」这一假设（结论：不是读卡失败的原因）。
