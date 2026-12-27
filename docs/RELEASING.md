# 发布与网站维护

[构建环境](../BUILD.md) · [安装说明](../INSTALL.md) · [更新日志](../CHANGELOG.md) · [Actions](https://github.com/moyy001/SchedR/actions)

## 版本只改一处

`gradle.properties` 的 `appVersionName` 与 `appVersionCode` 是宿主版本来源。Dart 模块、Gradle 工具和第三方组件保留它们各自的版本号。Git 标签使用 `v` 加应用版本号；文件名、说明链接和签名核验由 [release.py](../tools/release.py) 生成。官网读取正式 Releases，不能手动写一个不存在的发布版本。

1. 新一轮开发开始时更新版本名，递增构建号，将变动写在 `CHANGELOG.md` 的 `Unreleased` 下。保留旧标题；不要把预览构建当作已发布版本。
2. 清洁构建并在隔离设备验证引导、作息、导航、快递与生活。检查截图和归档，不允许个人班级、密钥、令牌、真实订单或第三方 APK。准备好同日发布再执行下面的命令。
3. 从受信任的主分支推送标签；发布工作流校验 UTC 日期、标签、签名指纹、包名、ABI 和来源。跨日尚未发布，先更新未发布内容及日期，不要改写已发布标签。

```sh
python3 tools/release.py check
python3 tools/release.py stamp
TAG=$(python3 tools/release.py version)
python3 tools/release.py check --tag "$TAG"
git diff --check
git add gradle.properties CHANGELOG.md README.md
git commit -m "Prepare $TAG"
git push origin main
# 在 main 构建和 UI 检查通过后
git tag -a "$TAG" -m "SchedR $TAG"
git push origin "$TAG"
```

仓库中的工作流按提交哈希固定依赖。更新 Action 先核对来源和版本，再通过分支测试。不要在不受信任的 PR 中启用发布权限。

## Android 发布

[android.yml](../.github/workflows/android.yml) 对主分支和 Pull Request 运行校验、Flutter 分析和测试、Android 测试及 Release 编译。标签额外生成与提交绑定的未签名构建物，保留 5 天。**未签名文件只供维护者签名，不能公开分发。**

- **本机签名（默认）。** 仓库不需要保存私钥。标签任务在 CI 生成 `android-unsigned-<提交 SHA>`，未设置签名信息时不发布。下载、签名、安装实测后，使用草稿和同标签的二阶段核验。
- **受保护的 CI 签名（可选）。** 仅在受信任的仓库已经安全设置 `PRO_KEYSTORE_B64` 与 `PRO_STORE_PASS` 时，标签流程会自动签名并发布。格式为 PKCS#12 的 Base64、别名 `schedr-pro`、一致的密钥及存储口令。证书必须与版本库的 [公开指纹](../tools/release-signing.sha256) 一致。未授权时不要上传密钥，未配置时不会自动生成另一份签名。
- 维护者须保管证书、私钥和口令的独立安全备份。签名密钥缺失时，不能靠更改指纹文件来使旧用户覆盖升级。

### 本机签名与发布核验

在可信构建机检出同一标签，使用 GitHub CLI 和 Android SDK。下列命令以 Bash 为例，`RUN` 是该标签已成功执行的 Android 工作流运行编号。若用离线签名工具，请同样运行 `compare`。签名环境变量请由本机受保护的凭据工具临时提供，不写进仓库、不粘贴到 Issue 或聊天中。

```sh
TAG=$(python3 tools/release.py version)
SHA=$(git rev-parse HEAD)
APK="SchedR-$TAG-Android-arm64-v8a.apk"
gh run download "$RUN" -n "android-unsigned-$SHA" -D dist/input
python3 tools/release.py sign --unsigned dist/input/unsigned.apk --apk "dist/$APK"
python3 tools/release.py compare --unsigned dist/input/unsigned.apk --apk "dist/$APK"
# 先安装并验证签名后的确切文件，再建立只含该 APK 的草稿
gh release create "$TAG" --verify-tag --draft --title "SchedR $TAG" --notes "待校验" "dist/$APK"
gh workflow run android.yml --ref "$TAG" -f build_run="$RUN"
```

续发时不重新编译另一份 APK。它下载原构建与草稿 APK，逐文件比对（仅排除签名元数据），再生成 Source、Deploy 和 SHA256SUMS，提取该版发布说明，发布后回读下载并重验。无草稿、签名不同、构建不匹配或标签无效时停止。若续发中断，不要直接把残缺草稿设为正式版本；先核查已上传文件。

### 本地核验备用路径

如果 GitHub Actions 暂时不可用，可在完全相同的、已提交的标签上依照 [BUILD.md](../BUILD.md) 本地运行所有构建与测试。把同一产物签名并用 `compare` 核对。把签名 APK 放入 `dist/`，使用已获授权的 GitHub CLI：

```sh
TAG=$(python3 tools/release.py version)
python3 tools/release.py package --tag "$TAG"
(cd dist && sha256sum -c SHA256SUMS.txt)
gh release create "$TAG" --verify-tag --draft --title "SchedR $TAG" --notes-file dist/NOTES.md dist/*.apk dist/*.zip dist/SHA256SUMS.txt
# 最后核对标签、说明、大小和下载文件，确认无误后才发布
gh release edit "$TAG" --draft=false --latest
```

Source 是标签对应的 Git 文件归档。Deploy 只含静态站点和必要说明，部署包自身的 SHA 不写进自身，由 GitHub 与外部校验文件提供。Release 不包含本机配置、个人生活二进制或签名私钥。已公开的文件、标签不要原位替换；更正版本请递增构建号。

## 网站

**生产地址：** [SchedR](https://moyy001.github.io/SchedR/)。在仓库 Settings → Pages 选择 GitHub Actions。只上传 `_site/`，不上传项目根目录。若使用发布页的 `Deploy.zip`，解压后应让 `index.html` 直接位于发布目录，不要额外套一层文件夹。压缩包里的 `docs/README.md` 是说明入口；使用指南、安装、许可、截图和版本记录随包提供，代码链接指向对应标签。站点不需要付费服务器、前端 Token、npm 或第三方 CDN。

- 如果要迁移到组织根站，先核实自己能管理目标组织与同名的 `<组织名小写>.github.io` 仓库。用 `python tools/site.py --pages-owner <组织名> --output <全新空目录>` 构建，部署该目录到目标仓库的 Pages 根路径。此选项只改变站点的规范网址、分享图与搜索元数据，下载地址和更新源仍属于 SchedR 源码仓库。新站通过 HTTPS 和下载验证后再替换旧入口；不要把另一个 github.io 地址写入 CNAME。
- 修改 [site/](../site) 并提交到主分支，或在 Actions 手动运行 [GitHub Pages](../.github/workflows/pages.yml)。
- 工作流在部署前读取正式 Releases，校验文件和相对链接，生成 `catalog.js` 与首屏直链。运行时从公开 API 交叉核对最新正式版；请求超时或限流回退部署快照。发布流程显式调用 Pages，不依赖令牌触发二次事件。
- 单独部署 Deploy 包时，保留目录结构，站点入口是 `index.html`。迁移至其他仓库需同时检查 `tools/site.py`、`site/` 中项目名、API、SEO 和 Actions 的仓库限定。
- 本地验证用空输出目录。端口只监听回环地址。打开 `http://127.0.0.1:8000/SchedR/`。重建请指定新的空目录。

```sh
node --check site/app.js
python3 tools/site.py --output _site/SchedR
python3 -m http.server 8000 --bind 127.0.0.1 --directory _site
```

验收：手机与桌面、浅色与深色、跟随系统、减少动态效果、键盘聚焦、滑动预览与大图、APK 和压缩包直链、哈希复制、历史版本、API 故障降级。修改页面回滚应从主分支回退对应的站点提交后重新部署，不需要删除历史 Release。
