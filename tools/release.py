"""SchedR release checks, deterministic source archive and release notes.

Only a fully signed and verified public Android package can be included.
This program neither creates credentials nor calls a publishing API.
"""
from __future__ import annotations

import argparse
import base64
from datetime import datetime, timezone
from hashlib import sha256
from pathlib import Path
import io
import json
import os
import posixpath
import re
import subprocess
import sys
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
from tools import site

PROPS = (ROOT / "gradle.properties").read_text("utf8")
VERSION = re.findall(r"^appVersionName=(\d+\.\d+\.\d+)$", PROPS, re.M)
BUILD = re.findall(r"^appVersionCode=(\d+)$", PROPS, re.M)
if len(VERSION) != 1 or len(BUILD) != 1:
    raise ValueError("One semantic appVersionName and one integer appVersionCode are required")
TAG = "v" + VERSION[0]
STEM = "SchedR-" + TAG
APK = STEM + "-Android-arm64-v8a.apk"
SOURCE = STEM + "-Source.zip"
DEPLOY = STEM + "-Deploy.zip"
CERT = (ROOT / "tools/release-signing.sha256").read_text().strip()
ID = "com.schedule.rachelding.campus.pro"
URL = site.URL
FILES = (APK, SOURCE, DEPLOY)
BLOCKED = re.compile(r"(?i)(?:^|/)(?:\.git|\.gradle|\.dart_tool|node_modules|build|vault|audit|backup-private|\.env(?:\..*)?|local\.properties|keystore\.properties)(?:/|$)|\.(apk|jks|keystore|pfx|p12|sqlite3?|key|pem|db|dpapi|idsig|log)$")
LABELS = {"✨ 新增功能", "🎨 界面优化", "⚡ 性能优化", "🔧 功能改进", "🐛 问题修复", "📦 部署与兼容性", "⚠️ 重要变更"}


def require(ok, reason):
    if not ok:
        raise SystemExit(reason)


def run(*cmd):
    return subprocess.check_output([str(p) for p in cmd], cwd=ROOT).decode("utf-8", errors="replace").strip()


def digest(path):
    return sha256(path.read_bytes()).hexdigest()


def notes(stable: bool):
    raw = (ROOT / "CHANGELOG.md").read_text("utf8")
    headings = list(re.finditer(r"^## \[([^]]+)](?: - (\d{4}-\d{2}-\d{2}))?$", raw, re.M))
    require(headings and headings[0][1] == "Unreleased", "Keep Unreleased first")
    labels = [h[1] for h in headings]
    require(len(labels) == len(set(labels)), "Repeated version section")
    dates = [datetime.strptime(h[2], "%Y-%m-%d").date() for h in headings[1:] if h[2]]
    require(len(dates) == len(headings) - 1 and dates == sorted(dates, reverse=True), "Incorrect release dates")
    key = TAG if TAG in labels else "Unreleased"
    if stable:
        require(key == TAG and labels[1] == TAG, "Run 'python tools/release.py stamp' before tagging")
    head = headings[labels.index(key)]
    body = re.split(r"^## ", raw[head.end():], maxsplit=1, flags=re.M)[0].strip()
    categories = re.findall(r"^### (.+)$", body, re.M)
    require(categories and set(categories) <= LABELS and len(categories) == len(set(categories)), "Unrecognized changelog categories")
    return head[2], body


def refresh_summary():
    when, body = notes(True)
    first = {}
    category = ""
    for line in body.splitlines():
        if line.startswith("### "):
            category = line[4:]
        elif line.startswith("- ") and category:
            first.setdefault(category, line)
    sample = [first[key] for key in ("🎨 界面优化", "✨ 新增功能", "🔧 功能改进", "🐛 问题修复", "⚠️ 重要变更") if key in first][:4]
    title = f"**[{TAG}]({URL}/releases/tag/{TAG}) · {when}**　[下载 Android 安装包]({URL}/releases/download/{TAG}/{APK})"
    summary = title + "\n\n" + "\n".join(sample)
    path = ROOT / "README.md"
    raw = path.read_text("utf8")
    start = "<!-- release-summary:start -->"
    end = "<!-- release-summary:end -->"
    require(raw.count(start) == raw.count(end) == 1, "Keep the release-summary anchors")
    raw = raw[:raw.index(start) + len(start)] + "\n" + summary + "\n" + raw[raw.index(end):]
    path.write_text(raw, encoding="utf8", newline="\n")


def stamp():
    path = ROOT / "CHANGELOG.md"
    text = path.read_text("utf8")
    when, _ = notes(False)
    require(when is None, "Already stamped")
    text = text.replace("## [Unreleased]\n", "## [Unreleased]\n\n## [" + TAG + "] - " +
                        datetime.now(timezone.utc).date().isoformat() + "\n", 1)
    path.write_text(text, encoding="utf8", newline="\n")
    refresh_summary()
    print("Prepared", TAG, "· commit before creating this tag")


def tracked():
    paths = run("git", "ls-files", "-z").rstrip("\0").split("\0")
    for key in paths:
        path = ROOT / key
        require(not BLOCKED.search(key) and path.exists() and not path.is_symlink(), "Unexpected tracked path: " + key)
        require(not re.search(rb"(?:gh[pousr]_[A-Za-z0-9]{30,}|github_pat_\w{20,}|-----BEGIN (?:EC |RSA )?PRIVATE KEY)", path.read_bytes()),
                "Review potential secret in " + key)
    return paths


def check(tag=None):
    require(not tag or tag == TAG, f"Expected tag {TAG}, got {tag}")
    when, body = notes(bool(tag))
    if tag:
        require(f"/releases/download/{TAG}/{APK}" in (ROOT / "README.md").read_text("utf8"), "Refresh release summary first")
        require(when == datetime.now(timezone.utc).date().isoformat(), "Release heading must use today's UTC publication date")
    require(bool(re.fullmatch("[0-9a-f]{64}", CERT)), "Certificate digest required")
    gradle = (ROOT / "app/build.gradle.kts").read_text("utf8")
    require(f'applicationId = "{ID}"' in gradle and "minSdk = 26" in gradle and '"arm64-v8a"' in gradle, "Check Android package metadata")
    require('name="app_name">SchedR</string>' in (ROOT / "app/src/main/res/values/strings.xml").read_text("utf8"), "Wrong label")
    paths = tracked()
    required = {"README.md", "CHANGELOG.md", "LICENSE", "USE-POLICY.md", "THIRD_PARTY_NOTICES.md", "BUILD.md",
                "INSTALL.md", "parcly/LICENSE", "gradlew", "gradle/wrapper/gradle-wrapper.jar", "site/index.html",
                "site/assets/share.png", "site/app.js", "site/style.css", "docs/RELEASING.md", "docs/GUIDE.md",
                "CONTRIBUTING.md", ".github/workflows/pages.yml", ".github/workflows/android.yml"}
    require(required <= set(paths), "Missing files: " + str(required - set(paths)))
    print("Release metadata:", TAG, "build", BUILD[0], "date", when or "pending", "files", len(paths))


def binary(tool):
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    require(sdk, "Set ANDROID_HOME")
    prefix = Path(sdk) / "build-tools" / "36.0.0"
    if tool == "apksigner":
        return [Path(os.environ["JAVA_HOME"]) / "bin" / "java", "-jar", prefix / "lib/apksigner.jar"]
    return [prefix / (tool + (".exe" if os.name == "nt" else ""))]


def verify(path: Path, signed=True):
    require(path.is_file(), f"Missing package: {path.name}")
    info = run(*binary("aapt2"), "dump", "badging", path)
    for required in (f"package: name='{ID}' versionCode='{BUILD[0]}' versionName='{VERSION[0]}'",
                     "minSdkVersion:'26'", "application-label:'SchedR'", "native-code: 'arm64-v8a'"):
        require(required in info, "Package mismatch: " + required)
    require("application-debuggable" not in info, "Release must not be debuggable")
    manifest = run(*binary("aapt2"), "dump", "xmltree", path, "--file", "AndroidManifest.xml")
    require(".LauncherStar" in manifest and "android.intent.category.LAUNCHER" in manifest, "Launcher missing")
    require("com.qiekj.lite.MainActivity" not in manifest, "Private component in public APK")
    with zipfile.ZipFile(path) as z:
        keys = z.namelist()
        require(z.testzip() is None and len(keys) == len(set(keys)), "Corrupt APK")
        require(not any(BLOCKED.search(key) for key in keys if key != "META-INF/com/android/build/gradle/app-metadata.properties"), "Unexpected private or binary asset")
        require({"lib/arm64-v8a/libapp.so", "lib/arm64-v8a/libflutter.so", "assets/LICENSE.txt",
                 "assets/THIRD_PARTY_NOTICES.txt"} <= set(keys), "Missing Flutter engine or attributions")
        require(all(not key.startswith("lib/") or key.startswith("lib/arm64-v8a/") for key in keys), "Unexpected ABI")
    if signed:
        result = run(*binary("apksigner"), "verify", "--verbose", "--print-certs", path)
        require("Verified using v2 scheme (APK Signature Scheme v2): true" in result, "APK v2 signing is required")
        require("certificate SHA-256 digest: " + CERT in result and "Number of signers: 1" in result, "Wrong signing identity")
        run(*binary("zipalign"), "-c", "-P", "16", "4", path)
    print("Verified", path.name, path.stat().st_size, digest(path))


def payload(path: Path):
    # Compare every file inside the archive, ignoring only JAR signature records.
    with zipfile.ZipFile(path) as z:
        return {n: sha256(z.read(n)).hexdigest() for n in z.namelist()
                if not re.fullmatch(r"META-INF/(?:MANIFEST\.MF|[^/]+\.(?:SF|RSA|EC|DSA))", n, flags=re.I)}


def same(unsigned: Path, signed: Path):
    verify(unsigned, False)
    verify(signed)
    require(payload(unsigned) == payload(signed), "Signed payload differs from this build")


def sign(unsigned: Path, output: Path):
    verify(unsigned, False)
    output.parent.mkdir(parents=True, exist_ok=True)
    require(not output.exists(), "Refusing to overwrite a signed APK")
    with tempfile.TemporaryDirectory(prefix="android-signing-") as scratch:
        temp = Path(scratch)
        key = temp / "release.p12"
        key.write_bytes(base64.b64decode(os.environ.pop("PRO_KEYSTORE_B64"), validate=True))
        key.chmod(0o600)
        aligned = temp / "aligned.apk"
        run(*binary("zipalign"), "-P", "16", "4", unsigned, aligned)
        run(*binary("apksigner"), "sign", "--ks", key, "--ks-key-alias", "schedr-pro",
            "--ks-pass", "env:PRO_STORE_PASS", "--key-pass", "env:PRO_STORE_PASS",
            "--v4-signing-enabled", "false", "--out", output, aligned)
    same(unsigned, output)


def archive(dest, entries):
    require(not dest.exists(), "Refusing to overwrite " + dest.name)
    with zipfile.ZipFile(dest, "x") as out:
        for name, data in sorted(entries):
            require(not name.startswith(("/", "\\")) and ".." not in Path(name).parts, "Unsafe archive path")
            item = zipfile.ZipInfo(name, (1980, 1, 1, 0, 0, 0))
            item.create_system = 3
            item.external_attr = (0o100755 if name.endswith("/gradlew") else 0o100644) << 16
            out.writestr(item, data, compress_type=zipfile.ZIP_DEFLATED, compresslevel=9)
    with zipfile.ZipFile(dest) as reopened:
        require(reopened.testzip() is None and len(reopened.namelist()) == len(entries), "Archive verification failed")
    print("Verified", dest.name, dest.stat().st_size, digest(dest))


def deployment_docs(site_files: set[str]):
    """Relink the bundled guides: local text and pictures, tagged URLs for source-only files."""
    names = ("README.md", "INSTALL.md", "CHANGELOG.md", "BUILD.md", "CONTRIBUTING.md",
             "PRIVACY.md", "THIRD_PARTY_NOTICES.md", "USE-POLICY.md", "LICENSE",
             "parcly/LICENSE", "parcly/UPSTREAM.md", "tools/release-signing.sha256")
    copies = {key: "docs/" + key for key in names}
    copies.update({"docs/RELEASING.md": "docs/DEPLOY.md", "docs/GUIDE.md": "docs/GUIDE.md"})
    refs = re.compile(r'(\]\(|(?:href|src)=")([^")\s]+)')
    bundled = []

    for src, dest in copies.items():
        def relative(match):
            prefix, link = match.groups()
            if link.startswith(("https://", "#")):
                return match[0]
            path, sep, anchor = link.partition("#")
            key = posixpath.normpath(posixpath.join(posixpath.dirname(src), path))
            require(not key.startswith(("/", "../")) and ":" not in key and "\\" not in key,
                    f"Invalid reference {link} in {src}")
            target = copies.get(key)
            if key.startswith("site/") and key[5:] in site_files:
                target = key[5:]
            if target:
                result = posixpath.relpath(target, posixpath.dirname(dest))
            else:
                require((ROOT / key).exists(), f"Broken link {link} in {src}")
                view = "tree" if (ROOT / key).is_dir() else "blob"
                result = f"{URL}/{view}/{TAG}/{key}"
            return prefix + result + sep + anchor

        data = (ROOT / src).read_bytes()
        if src.endswith(".md"):
            data = refs.sub(relative, data.decode("utf8")).encode("utf8")
        bundled.append((dest, data))
    return bundled


def assembled(out: Path, previous, stable: bool):
    when, body = notes(stable)
    package = out / APK
    verify(package)
    if stable:
        check(TAG)
        require(run("git", "status", "--porcelain", "--untracked-files=no") == "", "Build differs from committed files")
        require(run("git", "rev-parse", "refs/tags/" + TAG + "^{commit}") == run("git", "rev-parse", "HEAD"),
                "Current revision is not the release tag")
    keys = tracked()
    source = out / SOURCE
    raw = subprocess.check_output(["git", "archive", "--format=zip", "HEAD"], cwd=ROOT)
    with zipfile.ZipFile(io.BytesIO(raw)) as src:
        entries = [(STEM + "/" + key, src.read(key)) for key in src.namelist() if not key.endswith("/")]
        require(len(entries) == len(keys), "Source tree is not the tagged revision")
    archive(source, entries)
    # Build the static deployment independently of the Release API's availability.
    # Self-hash of this ZIP is available on GitHub and in SHA256SUMS after upload.
    rows = list(previous)
    if when:
        rows.insert(0, dict(tag_name=TAG, body=body, published_at=when + "T00:00:00Z",
                           assets=[dict(name=p.name, size=p.stat().st_size, digest="sha256:" + digest(p))
                                   for p in (package, source)]))
    with tempfile.TemporaryDirectory(prefix="schedr-site-") as temp:
        folder = Path(temp)
        site.build(folder, rows, TAG if when else None)
        files = [(p.relative_to(folder).as_posix(), p.read_bytes()) for p in folder.rglob("*") if p.is_file()]
        files += deployment_docs({key for key, _ in files})
        archive(out / DEPLOY, files)
    lines = [digest(out / f) + "  " + f for f in FILES]
    (out / "SHA256SUMS.txt").write_text("\n".join(lines) + "\n", encoding="ascii", newline="\n")
    require((out / "SHA256SUMS.txt").read_text("ascii").splitlines() == lines, "Checksum output corrupted")
    return release_text(out, body)


def release_text(out, body):
    links = URL + "/releases/download/" + TAG
    git = URL + "/blob/" + TAG
    size = (out / APK).stat().st_size / (1024 * 1024)
    return f"""**[下载 Android 安装包 · {size:.1f} MiB]({links}/{APK})**　·　[官网]({site.PUBLIC})　·　[安装与迁移]({git}/INSTALL.md)

Android 8.0+ · arm64-v8a · 构建 {BUILD[0]}。手机只需下载 APK。请先备份，旧校园公开版与 SchedR 可并存。

{body}

## 下载与核验

| 文件 | 内容 |
| --- | --- |
| [APK]({links}/{APK}) | 正式签名 Android 安装包 |
| [Source]({links}/{SOURCE}) | 对应标签的完整项目源码、构建说明与许可 |
| [Deploy]({links}/{DEPLOY}) | 软件下载站静态文件，非移动端安装包 |
| [SHA256SUMS.txt]({links}/SHA256SUMS.txt) | 上述三个文件的 SHA-256 校验清单 |

安装包 SHA-256：`{digest(out / APK)}`

[使用指南]({git}/docs/GUIDE.md) · [发布记录]({git}/CHANGELOG.md) · [来源与许可]({git}/README.md#来源与许可) · [反馈]({URL}/issues)

非官方校园适配，保留 RachelDing、Youwu、MaShangQu 和 Parcly 等上游署名。详见使用政策及第三方声明。
"""


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("operation", choices=["version", "check", "stamp", "verify", "verify-unsigned", "sign", "compare", "package"])
    parser.add_argument("--tag")
    parser.add_argument("--unsigned", type=Path)
    parser.add_argument("--apk", type=Path)
    parser.add_argument("--out", type=Path, default=ROOT / "dist")
    parser.add_argument("--history", type=Path)
    parser.add_argument("--notes", type=Path, default=ROOT / "dist" / "NOTES.md")
    parser.add_argument("--preflight", action="store_true")
    args = parser.parse_args()
    op = args.operation
    if op == "version":
        print(TAG)
    elif op == "stamp":
        stamp()
    elif op == "check":
        check(args.tag)
    elif op == "verify":
        verify(args.apk)
    elif op == "verify-unsigned":
        verify(args.unsigned, False)
    elif op == "sign":
        sign(args.unsigned, args.apk)
    elif op == "compare":
        same(args.unsigned, args.apk)
    else:
        if not args.preflight:
            require(args.tag == TAG, "Supply the matching tag")
        prior = json.loads(args.history.read_text("utf8")) if args.history else site.history()
        result = assembled(args.out, prior, not args.preflight)
        args.notes.parent.mkdir(parents=True, exist_ok=True)
        args.notes.write_text(result, encoding="utf8", newline="\n")
        print("Release notes:", args.notes)
