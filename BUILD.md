# 构建与核验

[首页](README.md) · [隐私](PRIVACY.md) · [内嵌模块](parcly/UPSTREAM.md)

## 环境

- JDK 21、Android SDK Platform 36、Build Tools 36.0.0、Python 3.11 以上，项目自带 Gradle Wrapper。
- Flutter 3.41.9，设置 FLUTTER_ROOT 或加入 PATH，先运行 `flutter precache --android`。需要时指定 `-PpythonExe=python3`。
- 设置 JAVA_HOME、ANDROID_HOME。本地首次构建需要获取依赖。不要把本机 SDK 路径或签名文件提交到仓库。

## 从源码构建

在解压后的项目根目录运行。Windows 使用 PowerShell：

```powershell
.\gradlew.bat -PcampusUniversal=true :app:testDebugUnitTest :app:assembleRelease
cd parcly
flutter test --no-pub test/shared_identity_test.dart
dart analyze lib/core/engine/login_session_gate.dart lib/campus/campus_host.dart test/shared_identity_test.dart
```

macOS / Linux 将第一行的 `.\gradlew.bat` 替换为 `./gradlew`。构建脚本会先处理内嵌的 Flutter 模块。两种 ABI 为 arm64-v8a、x86_64；省略通用包参数时，Release 仅面向 arm64-v8a。

- 输出目录：`app/build/outputs/apk/release/`。未提供私有签名参数时为未签名包。自己开发可执行 `:app:assembleDebug`，使用独立应用 ID 或干净的模拟器测试。
- 发行签名不在此仓库。请在本机用自己的签名密钥签署自建发行包；不要混用调试签名。
- 共享登录测试不访问真实账号。Dart 用例覆盖网页会话判定、拒绝、过期和切号；Kotlin 用例覆盖同一窗口的请求去重、回调作废、账号和出码结果检查。
- 真机验收需用本人账号：在「快递 → 我的」网页登录一次，再分别检查包裹和身份码，退出页面后重进、重启、切号、解除绑定。不要提交含真实条码、运单或手机号的截图和日志。
