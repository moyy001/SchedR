<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/campus/cover-dark.svg">
  <img src="docs/campus/cover.svg" width="100%" alt="SchedR 校园版 · 课表只排一次，作息跟着教学周走。">
</picture>

# SchedR 校园版

**不登录也能排课。** 早上看第一节课几点开始，课间看下一节在哪儿上，回宿舍前顺路查取件码。

**Android 8.0+**　·　**2.1.101 (258)**　·　Kotlin / Jetpack Compose　·　Flutter 内嵌模块

**[下载 Android 安装包 · 38.8 MiB](https://github.com/moyy001/SchedR-Campus/releases/download/v2.1.101/SchedR-Campus-2.1.101.apk)**　·　[版本说明与校验文件](https://github.com/moyy001/SchedR-Campus/releases/tag/v2.1.101)

[第一次使用](#第一次使用)　·　[课程与作息](docs/GUIDE.md)　·　[快递账号](#快递账号)　·　[常见问题](docs/GUIDE.md#常见问题)　·　[构建](BUILD.md)　·　[隐私](PRIVACY.md)　·　[来源与许可](#来源与许可)

> [!IMPORTANT]
> ## 使用声明（请先阅读）
>
> 本项目**仅供个人学习、研究与个人非商业使用**。
>
> **禁止任何形式的商业或盈利行为**，包括但不限于：
> - 出售、出租、收费分发本软件或其衍生作品；
> - 将本软件或修改版集成进任何商业产品、付费服务；
> - 利用本软件提供付费代做、代挂、代抢、代登录等服务；
> - 以本软件为载体投放广告、导流、售卖数据或账号。
>
> 二次分发须完整保留本声明、原作者信息与许可证文件。
> 如需商业授权，请先取得作者书面许可；违反者后果自负。
> 详细条款见 [`USE-POLICY.md`](./USE-POLICY.md)。

## 界面预览

| 今日安排 | 快递取件 | 平台账号 |
| :---: | :---: | :---: |
| [![首页：时间线和下一节课](docs/campus/home.png)](docs/campus/home.png) | [![取件助手：待取件、运输中、已完成](docs/campus/parcels.png)](docs/campus/parcels.png) | [![快递里的我的：三平台均未登录](docs/campus/accounts.png)](docs/campus/accounts.png) |

截图来自 2.1.101 的 Android 模拟器，未绑定个人账号。点击图片可查看原图。

## 第一次使用

1. **校准本周。** 在首次引导中选学期，核对第一周的周一和总周数。如果学校通知说现在是第 18 周，直接用「校准本周」，不要靠自然周推算。
2. **添加课程。** 打开「课程」，点右上角 **＋**。默认上午四节、下午两节；1–2、3–4、5–6 节各录一次，课间照常保留。
3. **设置作息。** 「我的 → 课程表设置 → 上课时间」可以改各节起止、检查时间和晚自习。只改某一天时，去「学校作息」做单日调整。
4. **按需开提醒。** 起床和上课提醒默认关闭，互不依赖。可在「课程表设置」发送测试通知，检查系统是否允许展示。

| 想做什么 | 从哪里进入 |
| :--- | :--- |
| 查看下节课、课间、晚自习后的休息安排 | 首页 → 今日时间线 |
| 改课程名、教室、老师或授课周次 | 我的 → 课程表设置 → 管理已添加课程 |
| 校准周次、改总周数或显示周末 | 我的 → 课程表设置 |
| 查包裹、复制取件码、查看物流 | 快递 → 快递 |
| 查看出库身份码，或切换快递账号 | 快递 → 身份码 / 我的 |

[查看单双周与冬夏季时间表、提醒设置和排查方法 →](docs/GUIDE.md)

## 快递账号

**一个平台登录一次，查件和亮码共用。** 这里的「我的」是打开快递后出现的独立底栏，不是校园版首页右下角的「我的」。

| 步骤 | 操作 |
| :--- | :--- |
| ① 登录 | 在「快递 → 我的」选淘宝／天猫、京东或拼多多，点「网页登录」。只绑定自己需要的平台。 |
| ② 找件 | 返回「快递」刷新。查看待取件、运输中和已完成的包裹，点包裹看物流详情。 |
| ③ 出库 | 在「身份码」选择已登录的平台。出库身份码由平台签发，不是包裹上的取件码。 |
| ④ 换号 | 在同一个「我的」页面切换或解除绑定。清空已同步的包裹和退出账号是两个不同操作。 |

同一安装内，只有**同一平台、同一账号且登录仍有效**时才能复用登录。过期或平台要求本人验证时仍需按提示操作。平台未返回取件码或不支持亮码时，应用不会生成替代码。

## 安装与开发

- 手机安装请在 [Releases](https://github.com/moyy001/SchedR-Campus/releases/tag/v2.1.101) 下载 `SchedR-Campus-2.1.101.apk`。仓库为私有时，下载前需登录有访问权限的 GitHub 账号。
- 需要自行编译时，请按 [BUILD.md](BUILD.md) 构建。GitHub 的源码 ZIP 不是安装包。
- 公开版应用 ID 是 `com.schedule.rachelding.campus.share`，与个人测试版独立。首装不预填个人课表、快递订单和账号。覆盖升级需应用 ID 与签名一致。
- 新装、迁移或提交反馈前，请阅读 [数据与权限](PRIVACY.md)。请勿在 Issue 或截图中展示身份码、手机号、运单、登录凭据或真实课表。

<details>
<summary><strong>开发者导航 · 作息规则、提醒、快递与测试</strong></summary>

| 模块 | 从这里读起 |
| :--- | :--- |
| 学期、跑操、晚自习和临时变动 | [CampusCalendar.kt](app/src/main/java/com/schedule/rachelding/data/model/CampusCalendar.kt) · [SchoolBells.kt](app/src/main/java/com/schedule/rachelding/data/model/SchoolBells.kt) |
| 首页状态与日程 | [agenda](app/src/main/java/com/schedule/rachelding/ui/agenda) |
| 课程提醒与起床闹钟 | [notify](app/src/main/java/com/schedule/rachelding/notify) |
| Android 快递页面与身份码 | [app/ui](app/src/main/java/com/aggapp/app/ui) · [BoundIdentity.kt](app/src/main/java/com/aggapp/app/di/BoundIdentity.kt) |
| 内嵌登录与包裹同步 | [campus](parcly/lib/campus) · [适配说明](parcly/UPSTREAM.md) |
| 测试 | [Android 单元测试](app/src/test) · [Flutter 共享登录测试](parcly/test/shared_identity_test.dart) |

提交改动请注明复现步骤、系统版本和测试结果。作息改动请同时检查单双周、跨天和临时调整；账号改动使用模拟会话，不要提交真实数据或签名文件。

</details>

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
