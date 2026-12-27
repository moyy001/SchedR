# 从源码构建 SchedR-Pro

[返回首页](README.md) · [发行流程](docs/RELEASING.md) · [隐私](PRIVACY.md) · [内嵌模块](parcly/UPSTREAM.md)

## Android 构建环境

| 项目 | 要求 |
| --- | --- |
| JDK | 21，设置 `JAVA_HOME` |
| Android | 设置 `ANDROID_HOME`，安装 Platform 36、Build Tools 36.0.0、Platform Tools 和 NDK 28.2.13676358 |
| Gradle | 仓库内的 Wrapper（8.14.3），同步时需要访问 Google Maven 和 Maven Central |
| Flutter | 3.41.9，设置 `FLUTTER_ROOT` 或将 Flutter 的 `bin` 放在 PATH；先获取 Android 引擎 |
| Python | 3.11 及以上，使用标准库；可用 `-PpythonExe=` 指定可执行文件 |

**无需复制第三方 APK，也不需要平台账号即可构建公开版。** 使用完整 Git 检出或解压版本对应的 Source 包，不要只复制 app 目录。Windows 建议短路径。准备依赖首次需要网络；不要提交本机路径、登录数据或证书。

## 预览与测试

在根目录运行。macOS / Linux：

```sh
flutter precache --android
(cd parcly && flutter pub get --enforce-lockfile && flutter analyze --no-pub && flutter test --no-pub)
./gradlew -PpythonExe=python3 :app:testDebugUnitTest :app:assemblePreview
```

Windows PowerShell：

```powershell
flutter precache --android
Push-Location parcly
flutter pub get --enforce-lockfile
flutter analyze --no-pub
flutter test --no-pub
Pop-Location
.\gradlew.bat -PpythonExe=python :app:testDebugUnitTest :app:assemblePreview
```

预览包放在 `app/build/outputs/apk/preview/`，由本地调试证书签署，默认 ARM64。要在 x86_64 模拟器上调试，可加入 `-PcampusUniversal=true`。调试签名通常不能覆盖正式包；请用隔离的测试设备或模拟器。真机安装前先备份。

构建过程中 [prepare_android.py](parcly/tool/prepare_android.py) 使用锁定的 Dart 依赖准备 Flutter 资源、引擎与 Android 插件。无需维护第二套 Android 壳。若提示缺少引擎，先确认 Flutter 版本、`flutter precache --android` 是否成功，以及是否混用过不同 SDK 目录。

## 发行包与签名

```sh
./gradlew -PpythonExe=python3 :app:testDebugUnitTest :app:assembleRelease
python3 tools/release.py version
```

- 文件在 `app/build/outputs/apk/release/`。没有本地签名配置时是未签名构建物，不能直接安装或改名冒充正式版。
- [核验工具](tools/release.py) 检查包名、版本、最小系统、ABI、桌面入口、许可、Flutter 引擎、签名证书及 ZIP 对齐。已发布的 APK 可在根目录执行 `python3 tools/release.py verify --apk <文件路径>`，须检出相同版本。
- `tools/release-signing.sha256` 只是证书的公开指纹。私钥和签名密码不在源码、安装包、官网或构建产物中。正式发布必须来自对应标签，见[维护指南](docs/RELEASING.md)。
- [可选本地生活模块](tools/life/README.md) 不在公开构建、CI 或 Release 中分发。它需要使用者另备对应版本的本地输入，不能将中间包作为公开安装包。

## 运行核对

1. 全新安装，检查流星图标、引导、空课表、示例导入。核对首页、课程与返回栈。
2. 试一次单双周切换、课表横划、改时间后取消。点击、连续切换、按住底栏和左右拖动均应只改变目标选项。
3. 快递应能进入未绑定页、切换身份码平台及取消操作。生活应显示扫码页；不向真实平台提交测试数据。
4. 验证跟随系统、深浅色、关闭材质和重启保留。系统后台限制、实况展示、真实平台授权与出库需实机另测。
5. [官网构建与部署](docs/RELEASING.md#网站) 在独立步骤执行，不参与 Android 打包。
