# SchedR v2.1.122

SchedR 2.1.122 是当前校园版的同步发布版本。

## 重点变更

- 移除无法可靠内置的原 App 学习平台入口。WFUHUB 的学习同步依赖其 APK 内的原生插件、登录会话和加密流程；本版本不再保留只会跳转外部 App 的假入口。
- 保留课程表、Excel / CSV 导入、WakeUp 导入、课程分享导出、校历与提醒逻辑。
- 保留快递、身份码、洗烘设备、关注和结束提醒。
- 同步校园版液态玻璃导航、课程卡片圆角和生活模块视觉修复。
- 更新版本号：`versionCode 281`、`versionName 2.1.122`。

## 下载

- 兼容版 Android 安装包（arm64-v8a）：`SchedR-v2.1.122-Android-arm64-v8a.apk`
- 源码包：`SchedR-v2.1.122-Source.zip`
- 校验清单：`SHA256SUMS.txt`
- 使用说明：`SchedR-v2.1.122-Usage.md`
- 课表导入说明：`SchedR-v2.1.122-Course-Import.md`

## SHA-256

```text
4bf2693f0fa07f4f0d0191182291452196572e18c7be72d4f1b4c439c2737b4d  SchedR-v2.1.122-Android-arm64-v8a.apk
2678ddbe0fef986addc654fc8e092f88ea414fb226bfcdb70c1bd04d32d34b41  SchedR-v2.1.122-Source.zip
```

## 升级说明

覆盖安装前先备份本地课表和设置。不要卸载旧版本；如果系统提示签名不同或已安装更高版本，请停止安装并保留现有数据。此版本没有接入 WFUHUB 的账号密码，也不会自动登录学习通、智慧树或优学院。
