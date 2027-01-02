<div align="center">

<a href="https://moyy001.github.io/SchedR/"><img src="site/assets/share.png" alt="SchedR · 校园的一天，一目了然。Android 应用实测画面" width="100%"></a>

# SchedR

**把课表、作息、取件和生活扫码放在一起的 Android 校园助手。**

<a href="https://github.com/moyy001/SchedR/releases/latest"><img alt="正式版" src="https://img.shields.io/github/v/release/moyy001/SchedR?color=176edc&amp;label=release&amp;style=flat"></a>
<a href="https://github.com/moyy001/SchedR/releases"><img alt="Release 文件总下载量" src="https://img.shields.io/github/downloads/moyy001/SchedR/total?color=358665&amp;label=downloads"></a>
<a href="https://github.com/moyy001/SchedR/actions/workflows/android.yml"><img alt="Android 构建及测试状态" src="https://github.com/moyy001/SchedR/actions/workflows/android.yml/badge.svg?branch=main"></a>
<a href="https://github.com/moyy001/SchedR/actions/workflows/pages.yml"><img alt="官网构建状态" src="https://github.com/moyy001/SchedR/actions/workflows/pages.yml/badge.svg"></a>
<a href="parcly/LICENSE"><img alt="含 Parcly 的组合版本 GPL v3" src="https://img.shields.io/badge/bundle-GPL_v3-63539d"></a>
<a href="LICENSE"><img alt="原有代码 MIT" src="https://img.shields.io/badge/upstream-MIT-52657c"></a>

[**SchedR 官网**](https://moyy001.github.io/SchedR/)　·　[**立即下载**](https://github.com/moyy001/SchedR/releases/latest)　·　[使用指南](docs/GUIDE.md)　·　[完整更新日志](CHANGELOG.md)　·　[反馈问题](https://github.com/moyy001/SchedR/issues)

</div>

---

打开首页，先看到今天还剩什么课。单周早上跑操、双周提前上课，不用每周重写课表。课间想查包裹、放学去取件或在宿舍扫设备，也不必先录入教务账号。

> **下载哪个？** Android 8.0 及以上、支持 `arm64-v8a` 的手机，请在 [下载中心](https://moyy001.github.io/SchedR/#download) 选择 **APK**。换自旧校园版，先[导出备份并迁移](INSTALL.md)，不要先卸载旧应用。此处提供公开版，首装不预置课表和账号。

## 从第一节课到晚自习

<table>
  <tr>
    <td width="33%" align="center"><a href="site/assets/home.webp"><img src="site/assets/home.webp" width="222" alt="首页：今天的日程与常用入口"></a><br><b>今天</b></td>
    <td width="34%" align="center"><a href="site/assets/course.webp"><img src="site/assets/course.webp" width="222" alt="课程：显示每节的起止时间、地点和课程"></a><br><b>这一周</b></td>
    <td width="33%" align="center"><a href="site/assets/night.webp"><img src="site/assets/night.webp" width="222" alt="课表深色模式实测"></a><br><b>深色模式</b></td>
  </tr>
</table>

| 需要时 | 可以这样用 |
| :--- | :--- |
| **先排好一周** | 从空课表开始，或导入可移除的示例。记录科目、教室、老师和周次，单双周的课程与钟点分别管理。 |
| **临时调课** | 在日历里调整指定日期，连堂课按节次更新。桌面小组件、课前提醒和课中状态按需开启。 |
| **下课去取件** | 在「快递 → 我的」登录对应平台。进入快递页自动发起更新，按待取件、在途、已完成查看。身份码与包裹复用同一平台有效登录。 |
| **出门前查空机** | 从「首页 → 常用应用 → 洗烘状态」查看枣庄校内各楼的洗衣机、烘干机。置顶常用楼栋、筛选空机，查看剩余时间和跟踪进度。点「关注」订阅本次结束提醒，无需登录。 |
| **宿舍楼下扫码** | 洗烘、饮水、淋浴、吹风使用一个入口，支持相机和相册识别。公开版只负责识别与引导，不会直接启动设备或扣费。 |
| **按习惯调整** | 在「我的」切换系统、浅色或深色主题，单独控制液态玻璃。可以调整底栏顺序、隐藏入口、备份本地数据。 |

<div align="center">
<a href="site/assets/periods.webp"><img src="site/assets/periods.webp" width="18%" alt="作息：单双周与冬夏季"></a>
<a href="site/assets/parcel.webp"><img src="site/assets/parcel.webp" width="18%" alt="快递：未绑定平台"></a>
<a href="site/assets/laundry.webp"><img src="site/assets/laundry.webp" width="18%" alt="洗烘状态：按楼栋看空闲、运行及异常设备"></a>
<a href="site/assets/life.webp"><img src="site/assets/life.webp" width="18%" alt="生活：统一扫码入口"></a>
<a href="site/assets/theme.webp"><img src="site/assets/theme.webp" width="18%" alt="我的：外观与材质"></a>

<sub>Android 模拟器上的公开版实测画面 · 课表为内置示例，不包含个人数据 · 点击图片放大</sub>

</div>

## 三步上手

1. **安装。** 从 [Releases](https://github.com/moyy001/SchedR/releases/latest) 下载 APK，按 [安装说明](INSTALL.md) 比对 `SHA256SUMS.txt`。仅授予所用功能需要的权限。
2. **校准。** 在「我的 → 课程表设置」配置学期、本周、上课时间，再到「课程」点右上角 **＋**。要试用，可在空白课表中导入示例。
3. **开提醒。** 先核对下一节课的日期和时间，再允许通知。在「快递 → 我的」登录需要的平台，其余平台可不登录。

[配置课程与作息](docs/GUIDE.md#第一天)　·　[排查通知](docs/GUIDE.md#提醒与后台)　·　[账号与隐私](PRIVACY.md)

## 更新速览

<!-- release-summary:start -->
**[v2.1.123](https://github.com/moyy001/SchedR/releases/tag/v2.1.123) · 2027-01-02**　[下载 Android 安装包](https://github.com/moyy001/SchedR/releases/download/v2.1.123/SchedR-v2.1.123-Android-arm64-v8a.apk)

> v2.1.123 使用新的正式签名。旧版 v2.1.122 使用 Debug 证书，安装新版本前请先导出课程与设置并卸载旧版。

- 主页、课程、快递、生活、我的统一圆角卡片与胶囊导航。按下、拖动选项和松手有连贯的反馈，课程和晚自习卡片保留圆角。
- 洗烘设备按空闲、运行、异常分组。运行卡片显示剩余分钟、预计完成时间和从首次查看起的进度。点「关注」即可订阅本次提醒，支持取消；到点未确认空闲时只提示核对。
- 每次进入快递页发起订单和物流更新。列表区分待取件、在途与已完成，保留平台返回的最近订单信息。
- 修复手动刷新紧挨自动刷新时，洗烘状态可能多等近一分钟才更新的问题。
<!-- release-summary:end -->

[阅读完整记录](CHANGELOG.md) · 日志分开标明 GitHub 正式版本、仅本地的开发构建和无法确认的历史信息。

## 安装包、源码和部署

| Release 文件 | 用途 | 入口 |
| --- | --- | --- |
| `SchedR-v…-Android-arm64-v8a.apk` | 已签名的 Android 安装包 | [手机下载](https://moyy001.github.io/SchedR/#download) |
| `SchedR-v…-Source.zip` | 对应 Git 标签的源码，含构建说明、许可证和 Gradle Wrapper | [源码构建](BUILD.md) |
| `SchedR-v…-Deploy.zip` | 静态官网、离线版本快照及说明文档，不是 App | [官网维护](docs/RELEASING.md) |
| `SHA256SUMS.txt` | 以上三个文件的校验清单 | [下载清单](https://github.com/moyy001/SchedR/releases/latest/download/SHA256SUMS.txt) |

没有 Windows 安装程序、iOS 客户端或便携版。GitHub 自动生成的 Source code 链接不等同于签名安装包。历史版本保留原有命名。

### 目录和技术实现

| 目录 | 职责 |
| --- | --- |
| [app](app) | Kotlin、Jetpack Compose、Mochi Compose；课程、配置、提醒、桌面组件与校园服务界面。 |
| [parcly](parcly) | Dart / Flutter 模块处理快递平台登录和同步；与 Android 宿主共享一个应用入口。 |
| [site](site) | 原生 HTML、CSS、JavaScript。使用本地实测截图、部署时生成的版本快照及 GitHub Releases API。 |
| [tools](tools) · [.github/workflows](.github/workflows) | 发行检查、签名核对、归档、校验清单、Pages 构建和部署。 |

在准备好 JDK 21、Android SDK 36、Flutter 3.41.9 与 Python 3.11+ 的环境中：

```sh
git clone https://github.com/moyy001/SchedR.git
cd SchedR
flutter precache --android
./gradlew -PpythonExe=python3 :app:testDebugUnitTest :app:assemblePreview
```

Windows 请使用 `.\gradlew.bat -PpythonExe=python`。预览包与正式包签名不同。详见[构建和验证](BUILD.md)及[如何发版](docs/RELEASING.md)。

## 常见问题

<details>
<summary>更新后桌面是不是会出现两个应用？</summary>

SchedR 与旧校园版的包名不同，可以同时存在。迁移后逐项检查课程、周次与作息。请重新登录所需平台，再决定是否移除旧版。
</details>

<details>
<summary>已经打开通知，为什么不一定看到实况或灵动岛？</summary>

先区分通知栏无消息、提醒延迟和系统未展示实况。核对通知分类、后台限制与任务时间，具体见[提醒排查](docs/GUIDE.md#提醒与后台)。各系统的展示与保活策略不同。
</details>

<details>
<summary>需要统一的学校、快递、生活账号吗？</summary>

不用。课表本地使用。购物平台按需分别授权，只有同一平台的有效会话才可复用。公开版不包含个人生活模块或测试凭据。
</details>

<details>
<summary>为什么官网能打开，但动态版本信息没更新？</summary>

页面在 GitHub API 不可用时保留最近一次部署快照。以 [GitHub Releases](https://github.com/moyy001/SchedR/releases) 为准，维护者可按[部署指南](docs/RELEASING.md)检查 Actions。
</details>

## 参与项目

欢迎报告问题或提交改进。请先阅读 [贡献指南](CONTRIBUTING.md)，提供机型、系统版本、复现步骤和脱敏截图。不上传签名文件、令牌、订单、手机号或未打码的身份码。

## 来源与许可

这是 [Alansmaolt/SchedR](https://github.com/Alansmaolt/SchedR) 的非官方校园适配版，不代表学校、购物或快递平台。保留原作者 RachelDing 署名。

- 上游基于 [f3ngka0/youwu](https://github.com/f3ngka0/youwu)（有梧，MIT License，Copyright (c) 2026 Youwu contributors）。
- 快递界面与身份码源自 [MaShangQu-APP](https://github.com/njpemo/MaShangQu-APP)（MIT），由 SchedR 适配。
- 三平台包裹同步、网页登录和相应设置基于 [Granter-z/parcly · 7f38825](https://github.com/Granter-z/parcly/tree/7f38825efbcb4be1c6d1fbedffea7601fdfc1311)。详见[适配说明](parcly/UPSTREAM.md)与[第三方声明](THIRD_PARTY_NOTICES.md)。

## 许可

SchedR 原有代码保留 [MIT License](LICENSE) 与原作者署名。Parcly 模块及包含它的组合版本按 [GNU GPL v3](parcly/LICENSE) 提供。本地班级版本不作为公开发布包。

**作者额外声明**：欢迎个人学习、下载、修改与自用；**禁止商用**（包括但不限于出售、打包收费分发、
引流变现、付费代做 / 代挂 / 代抢）。二次分发须保留本声明、原作者信息与 LICENSE 文件。

> 说明：上游部分继续遵循 MIT（MIT 本身允许商用）；上述「禁止商用」是作者对本仓库修改部分提出的
> 额外使用要求。完整条款见 [USE-POLICY.md](USE-POLICY.md)。
