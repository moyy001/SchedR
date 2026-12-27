# 安装与迁移 · SchedR-Pro

[软件下载](https://github.com/moyy001/SchedR-Pro/releases/latest) · [快速上手](docs/GUIDE.md) · [变更记录](CHANGELOG.md) · [自己构建](BUILD.md)

## 选哪个文件？

| 文件 | 面向谁 | 操作 |
| --- | --- | --- |
| `SchedR-Pro-v…-Android-arm64-v8a.apk` | Android 8.0 及以上、支持 arm64-v8a 的手机 | 安装这一个 APK 即可 |
| `SchedR-Pro-v…-Source.zip` | 开发者、需要审阅对应源码的人 | 解压，按构建指南准备工具 |
| `SchedR-Pro-v…-Deploy.zip` | 维护官网下载站的人 | 仅含静态网页和站点说明，不是 Android 安装包 |
| `SHA256SUMS.txt` | 核对文件是否完整 | 与同一版本、同一文件的 SHA-256 对照 |

没有 Windows、iOS 或单独的便携客户端。GitHub 自动附加的 Source code 归档不是手机安装包。

## 第一次安装

1. 从上方 Releases 或 [官网](https://moyy001.github.io/SchedR-Pro/#download) 下载 APK。核对设备支持的 CPU 架构和 Android 版本。
2. 用系统文件管理器打开 APK。若系统要求授权，确认来源后仅为本次使用的安装来源授权。完成后可恢复原设置。
3. 启动 **SchedR-Pro**，先确认学期与本周，再加课。首次安装无个人账号、订单和预填课表。只用课表无需登录快递账号。
4. 需要通知、短信识别或扫码时再决定是否授权。更新不会自动改变系统通知的开关。

## 从其他系列迁移

- **从 2.1.101 校园公开版**：新包 `com.schedule.rachelding.campus.pro` 与旧包 `com.schedule.rachelding.campus.share` 不同，**会并存，不会覆盖**。先在旧版「我的 → 应用设置 → 备份与恢复」创建备份并保存到应用以外的位置。在新版同一页选「从文件导入」，检查内容再恢复。旧公开版只接收格式 1 的备份。请在核对课表、笔记和作息前保留旧版与原备份。
- **从个人集成版**：不能将个人 APK、轻乖数据或测试签名当成公开版升级文件。不同包的数据独立，不保证能导入其他分支的备份。公开版的「生活」为原有扫码识别入口。
- **同系列升级**：须为相同应用 ID、相同签名且版本号不低于已安装版本。先备份再覆盖安装。若出现签名冲突，不要先卸载或清空数据。若两版同时使用，请只在一版开启提醒。
- 备份不包含平台登录态；快递需重新绑定。保管好备份，不要把它附在公开 Issue 里。

## 电脑核验

在文件所在目录运行。下方命令只计算本地文件的摘要；请与同一 Release 附带的 `SHA256SUMS.txt` 对应行对照。

```powershell
Get-FileHash .\SchedR-Pro-*.apk -Algorithm SHA256
```

```sh
# Linux，已下载清单及其中全部文件时
sha256sum -c SHA256SUMS.txt
# macOS，单独检查 APK
shasum -a 256 SchedR-Pro-*.apk
```

安装包的文件摘要每版不同；签名证书指纹则见 [tools/release-signing.sha256](tools/release-signing.sha256)。如需核验签名，使用 Android Build Tools 的 `apksigner verify --print-certs 文件名.apk`。不要把证书摘要当作文件摘要。
