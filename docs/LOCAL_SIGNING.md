# 本机长期签名

2026-11-04 建立独立 RSA 4096 位 Android 签名身份，PKCS12 格式，有效期 10000 天。此签名用于本机 0.3.1 及后续 APK，不使用历史 debug key。

证书 SHA-256：`82d7121a689afb1743b0efb969a94ad923151f38edb01080e12d9598e1af142e`。

## 保存位置

- 主副本：`%LOCALAPPDATA%\MiosRoom\signing\mios-room-release.p12`。
- 密码：同目录 `password.clixml`，通过 Windows DPAPI 加密，仅当前 Windows 用户和当前系统可解密。
- 本地副本：项目 `release\signing-backup\`，含 keystore、DPAPI 密码文件及恢复提示。
- 两个目录均限制为当前 Windows 用户和 SYSTEM 可访问；文件不进入 Git、APK 或 CI。

本地副本与主副本仍在同一台电脑，不算离线容灾备份。重装 Windows 或迁移电脑之前，必须将 keystore 另存离线介质，并把密码转存到自己的密码管理器；单独复制 DPAPI 文件到新系统不能恢复密码。当前未完成异机/离线恢复演练，不宣称已满足生产发布的密钥容灾门槛。

## 打包

在项目根目录运行 `powershell -NoProfile -File scripts/build-release.ps1 -LocalSigning`。脚本临时解密密码到进程环境，执行单元测试、release 构建和 Lint，再验证 APK 签名，复制版本化 APK 和 SHA-256 到 `release/`；结束后清除临时环境变量。密码不写命令参数或日志。

`initialize-local-signing.ps1` 仅用于第一次初始化，已有签名目录时会拒绝覆盖。已有长期签名不得重新生成或替换；版本升级必须复用同一身份。

## 从测试版迁移

历史 0.1 / 0.2 / 0.3 本地测试包使用另一把签名，不能直接覆盖安装当前长期签名版。先在旧版设置中导出 ZIP 备份并确认文件已保存，再卸载旧版、安装 `mios-room-0.3.4-release.apk` 并导入备份。API 密钥不在备份内，需重新填写。

长期签名版之间可覆盖升级；卸载会清除本地数据。数据库仍为 schema v1，本次没有破坏迁移。
