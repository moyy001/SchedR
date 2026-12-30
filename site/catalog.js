// Static fallback for GitHub API rate limits/offline access. Keep in sync with the verified release.
window.SCHEDR_RELEASES = [{
  tag_name: 'v2.1.122',
  published_at: '2026-12-29T00:00:00Z',
  prerelease: false,
  draft: false,
  body: `# SchedR v2.1.122

SchedR 2.1.122 是当前校园版的同步发布版本。

### ✨ 新增功能
- 保留课程表、Excel / CSV 导入、WakeUp 导入、课程分享导出、校历与提醒逻辑。
- 保留快递、身份码、洗烘设备、关注和结束提醒。

### 🎨 界面优化
- 同步校园版液态玻璃导航、课程卡片圆角和生活模块视觉修复。

### ⚠️ 重要变更
- 移除无法可靠内置的原 App 学习平台入口；本版本不再保留只会跳转外部 App 的假入口。
- 更新版本号：versionCode 281、versionName 2.1.122。

### 📦 部署与兼容性
- Android 安装包：SchedR-v2.1.122-Android-arm64-v8a.apk（仅 arm64-v8a，Android 8.0+）。
- SHA-256：4bf2693f0fa07f4f0d0191182291452196572e18c7be72d4f1b4c439c2737b4d。
- 源码包：SchedR-v2.1.122-Source.zip。

覆盖安装前先备份本地课表和设置；此版本不会自动登录学习平台。`,
  assets: [
    {name: 'SchedR-v2.1.122-Android-arm64-v8a.apk', size: 46679734, state: 'uploaded', digest: 'sha256:4bf2693f0fa07f4f0d0191182291452196572e18c7be72d4f1b4c439c2737b4d'},
    {name: 'SchedR-v2.1.122-Source.zip', size: 3181476, state: 'uploaded', digest: 'sha256:2678ddbe0fef986addc654fc8e092f88ea414fb226bfcdb70c1bd04d32d34b41'},
    {name: 'SHA256SUMS.txt', size: 391, state: 'uploaded', digest: 'sha256:d8fff5e2d1eb70eabfacf9fd1f526eb9d8f86d8dc5693973e966fdf6588e03b8'}
  ]
}];
