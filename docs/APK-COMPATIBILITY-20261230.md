# APK 兼容性与交付记录

## 推荐安装包

- `SchedR-v2.1.122-preview-compatible-arm64.apk`
  - arm64-v8a；46,679,734 bytes
  - SHA-256：`4BF2693F0FA07F4F0D0191182291452196572E18C7BE72D4F1B4C439C2737B4D`
  - Android 17 模拟器安装结果：`Success`
- `SchedR-v2.1.122-preview-compatible.apk`
  - arm64-v8a、armeabi-v7a、x86_64；129,001,778 bytes
  - SHA-256：`5A54B4845432956CF5EF76102B521880C20E986C81442B3B87741A40BB112BDF`
  - 用作多 ABI 备用包，体积较大。

## 兼容性修复

- `CaptureActivity` 已固定为竖屏，避免合并 Manifest 声明 `android.hardware.screen.landscape`。
- Android 17 / API 37 模拟器安装成功，包名 `com.schedule.rachelding.campus.iot26`，versionCode `281`，targetSdk `36`，minSdk `26`。
- 两份保留 APK 均通过 APK Signature Scheme v2/v3 验证。

## 旧包处理

旧的 `preview-all-abis`、`preview-universal` 和 `preview-parcel-loading-fix` 在归档目录中保留，仅供追溯；它们在修复前构建并声明横屏特性，不应安装。

交付目录和完整命令输出见覆盖构建目录的 `delivery/README-APK.md` 与审计记录。
