"""Compile the pinned Parcly module for the SchedR host; no standalone APK or Flutter launcher."""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import zipfile


ROOT = Path(__file__).resolve().parents[1]
# Generate both ARM variants. The host normally packages arm64 only, while the
# compatibility build opts into armeabi-v7a for Xiaomi devices whose CPU is
# 64-bit but whose Android userspace still exposes a 32-bit ABI.
ABI = {'android-arm': 'armeabi-v7a', 'android-arm64': 'arm64-v8a', 'android-x64': 'x86_64'}
PLUGINS = {'secure_store', 'path_provider_android', 'flutter_local_notifications',
           'webview_flutter_android', 'url_launcher_android', 'workmanager_android'}
ENGINE = '42d3d75a56efe1a2e9902f52dc8006099c45d937'


def sdk_root():
    explicit = os.environ.get('FLUTTER_ROOT')
    if explicit:
        return Path(explicit).resolve()
    cmd = shutil.which('flutter')
    if cmd:
        return Path(cmd).resolve().parents[1]
    raise SystemExit('Install Flutter 3.41.9 and set FLUTTER_ROOT or add flutter to PATH.')


def write_if_changed(path: Path, data: bytes):
    if path.is_file() and hashlib.sha256(path.read_bytes()).digest() == hashlib.sha256(data).digest():
        return
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as tmp:
        tmp.write(data)
    os.replace(tmp.name, path)


def stage_aot_sources(shadow: Path):
    """Give the generated plugin registrant a stable Dart package URI.

    Otherwise Flutter embeds the absolute checkout directory into both ARM
    and x64 images. Only a disposable copy of pub metadata is extended; the
    project, SDK, lockfile and plugin registrant stay untouched.
    """
    for folder in ('lib', 'plugins'):
        shutil.copytree(ROOT / folder, shadow / folder,
                        ignore=shutil.ignore_patterns('build', '.dart_tool', '.gradle', '.git'))
    for filename in ('pubspec.yaml', 'pubspec.lock', 'LICENSE', '.metadata', '.flutter-plugins-dependencies'):
        shutil.copyfile(ROOT / filename, shadow / filename)
    metadata = shadow / '.dart_tool'
    (metadata / 'flutter_build').mkdir(parents=True)
    for filename in ('package_graph.json', 'version'):
        original = ROOT / '.dart_tool' / filename
        if original.is_file():
            shutil.copyfile(original, metadata / filename)
    config = json.loads((ROOT / '.dart_tool/package_config.json').read_text('utf8'))
    if config['configVersion'] != 2 or any(p['name'] == 'schedr_generated' for p in config['packages']):
        raise ValueError('Review Flutter package layout before building.')
    config['packages'].append({
        'name': 'schedr_generated', 'rootUri': 'flutter_build/',
        'packageUri': './', 'languageVersion': '3.6',
    })
    (metadata / 'package_config.json').write_text(json.dumps(config), encoding='utf8')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--offline', action='store_true')
    args = parser.parse_args()
    sdk = sdk_root()
    executable = sdk / 'bin' / ('flutter.bat' if os.name == 'nt' else 'flutter')
    if (sdk / 'bin/internal/engine.version').read_text().strip() != ENGINE:
        raise SystemExit('This release targets Flutter 3.41.9. See BUILD.md.')
    build = ROOT / 'build'
    stage = build / 'android_host'
    out = build / 'android_aot'
    build.mkdir(exist_ok=True)
    os.environ['FLUTTER_SUPPRESS_ANALYTICS'] = 'true'

    def flutter(*parts):
        subprocess.run([str(executable), *parts], cwd=ROOT, check=True)

    flutter('pub', 'get', '--enforce-lockfile', *(['--offline'] if args.offline else []))
    # Use the same AOT rules as Flutter's Gradle plugin. Do not load a second
    # Android Gradle plugin / Kotlin compiler into the host's build.
    if build.resolve().parent != ROOT or build.is_symlink():
        raise ValueError('The Android host build directory must be inside this project.')
    with tempfile.TemporaryDirectory(prefix='aot-', dir=build) as scratch:
        shadow = Path(scratch).resolve()
        if shadow.parent != build.resolve():
            raise ValueError('Unexpected temporary directory')
        stage_aot_sources(shadow)
        subprocess.run([
            str(executable), 'assemble', '--no-version-check', '--output', str(out),
            '-dTargetFile=lib/main.dart', '-dBuildMode=release', '-dTargetPlatform=android',
            '-dMinSdkVersion=26', '-dAndroidArchs=' + ' '.join(ABI),
            *['android_aot_bundle_release_' + a for a in ABI],
        ], cwd=shadow, check=True)
    expected = set()

    def put(name, data):
        target = stage / name
        if not target.resolve().is_relative_to(stage.resolve()):
            raise ValueError('Path outside generated output')
        expected.add(target)
        write_if_changed(target, data)

    for a, abi in ABI.items():
        source = sdk / 'bin/cache/artifacts/engine' / (a + '-release') / 'flutter.jar'
        with zipfile.ZipFile(source) as jar:
            put(f'jniLibs/{abi}/libflutter.so', jar.read(f'lib/{abi}/libflutter.so'))
            if a == 'android-arm64':
                from io import BytesIO
                binary = BytesIO()
                with zipfile.ZipFile(binary, 'w', compression=zipfile.ZIP_DEFLATED) as java:
                    for entry in sorted(jar.namelist()):
                        if entry.endswith('.class') or entry.startswith('META-INF/'):
                            java.writestr(zipfile.ZipInfo(entry, (2026, 1, 1, 0, 0, 0)), jar.read(entry))
                put('flutter-embedding.jar', binary.getvalue())
        image = (out / abi / 'app.so').read_bytes()
        if b'package:schedr_generated/dart_plugin_registrant.dart' not in image:
            raise ValueError('Check the generated Dart plugin registration URI.')
        put(f'jniLibs/{abi}/libapp.so', image)
    for f in (out / 'flutter_assets').rglob('*'):
        if f.is_file():
            put(Path('assets') / f.relative_to(out), f.read_bytes())

    # Compile the locked Android plugin sources against the host AndroidX versions.
    # Their manifest entries live explicitly in the non-exported Android host.
    plugins = json.loads((ROOT / '.flutter-plugins-dependencies').read_text('utf8'))['plugins']['android']
    if {p['name'] for p in plugins if p.get('native_build', True)} != PLUGINS:
        raise ValueError('Plugin list changed. Review the host manifest and Android dependencies first.')
    for plugin in plugins:
        if plugin['name'] not in PLUGINS:
            continue
        src = Path(plugin['path']) / 'android/src/main'
        for folder in ('java', 'kotlin'):
            base = src / folder
            for f in base.rglob('*'):
                if f.suffix not in ('.java', '.kt'):
                    continue
                data = f.read_bytes()
                if f.name == 'UrlLauncher.java':
                    data = data.replace(b'if (BuildConfig.DEBUG)', b'if (com.schedule.rachelding.BuildConfig.DEBUG)')
                put(Path('java') / f.relative_to(base), data)
    registrant = Path('io/flutter/plugins/GeneratedPluginRegistrant.java')
    put(Path('java') / registrant, (ROOT / '.android/Flutter/src/main/java' / registrant).read_bytes())

    # Only stale generated paths, never the module or user files.
    for f in stage.rglob('*'):
        if f.is_file() and f not in expected and f.resolve().is_relative_to(stage.resolve()):
            f.unlink()
    print('Parcly AOT:', ', '.join(ABI.values()), len(PLUGINS), 'Android plugins,', len(expected), 'generated files.')


if __name__ == '__main__':
    main()
