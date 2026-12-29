"""Link a private campus preview with the owner's local Qingguai 0.1.5 module.

Python 3.11+, Java 17+, Android build-tools 36.0.0. Uses no remote executables.
Only accepted dependency binaries are pinned here. No guest APK is installed,
loaded dynamically, placed in assets or included in the source distribution.
"""
from pathlib import Path
import argparse
import hashlib
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import urllib.request
import zipfile

APP = 'com.schedule.rachelding.campus.pro'
MODULE = '3f5aa452f2056a5b50594a8c4c237d3851280849553bfc358a9616b5121be364'
MODULE_CERT = '7debd539c08baaa05d26bc126a968e9c5814866334746792862cbd70d296aef0'
PINS = {
    # Coordinates, binary extension, SHA-256, repository.
    'com.android.tools.smali:smali-dexlib2:3.0.9': ('jar', '8b547506f62f91d74b70f4beb4989b99e1ff61fc50b2525e9796ca35f0a351dc', 'google'),
    'com.android.tools.build:aapt2-proto:8.13.2-14304508': ('jar', 'a6cda82d508ec3b325a9e37f78f9fa84556ff340cf43bb23c627b0f39e746f0e', 'google'),
    'com.google.protobuf:protobuf-java:3.25.5': ('jar', '8540247fad9e06baefa8fb45eb313802d019f485f14300e0f9d6b556ed88e753', 'central'),
    'com.google.guava:guava:33.3.1-jre': ('jar', '4bf0e2c5af8e4525c96e8fde17a4f7307f97f8478f11c4c8e35a0e3298ae4e90', 'central'),
    'com.google.guava:failureaccess:1.0.2': ('jar', '8a8f81cf9b359e3f6dfa691a1e776985c061ef2f223c9b2c80753e1b458e8064', 'central'),
    'com.google.code.findbugs:jsr305:3.0.2': ('jar', '766ad2a0783f2687962c8ad74ceecc38a28b9f72a2d085ee438b7813e928d0c7', 'central'),
    'androidx.camera:camera-core:1.4.1': ('aar', '6c77068806cf259bbaa7ed955935bf2cd16dc103feb32f7ae3d55823fc9fcfc7', 'google'),
    'com.google.mlkit:barcode-scanning:17.3.0': ('aar', '64c5cf48bb94b6c54f2c785c660640a7d167aff6ad72bc2c920706dc4187b79a', 'google'),
}
REPOS = {'google': 'https://dl.google.com/dl/android/maven2/',
         'central': 'https://repo.maven.apache.org/maven2/'}


def require(value, why):
    if not value:
        raise ValueError(why)


def sha(p):
    with p.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def command(args, **kwargs):
    args = [str(a) for a in args]
    print('+', subprocess.list2cmdline(args), flush=True)
    done = subprocess.run(args, stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
                          stderr=subprocess.PIPE, timeout=240, **kwargs)
    message = done.stdout.decode('utf8', 'replace')
    print(message, end='')
    print(done.stderr.decode('utf8', 'replace'), end='', file=sys.stderr)
    print('exit', done.returncode, flush=True)
    done.check_returncode()
    return message


def dependencies(cache, download):
    libs = []
    for coord, (ext, expected, repo) in PINS.items():
        group, artifact, version = coord.split(':')
        leaf = f'{artifact}-{version}.{ext}'
        target = cache / leaf
        if not target.exists() and download:
            cache.mkdir(parents=True, exist_ok=True)
            uri = REPOS[repo] + '/'.join((group.replace('.', '/'), artifact, version, leaf))
            with urllib.request.urlopen(uri, timeout=60) as stream:
                data = stream.read(24 * 1024 * 1024)
            require(hashlib.sha256(data).hexdigest() == expected, 'Dependency verification failed: '+leaf)
            with target.open('xb') as dest:
                dest.write(data)
        require(target.is_file() and sha(target) == expected, 'Require verified dependency: '+leaf)
        libs.append(target)
    return libs


def convert(exe, origin, target, output):
    command([exe, 'convert', '--output-format', output, '-o', target, origin])


def merge_resources(hr, lr, stage):
    # Let AAPT2 build the global string pool and process all compiled XML resources.
    # No component, package query, provider or permission is taken from the module.
    result = stage / 'both.proto.zip'
    with zipfile.ZipFile(hr) as h, zipfile.ZipFile(lr) as l, zipfile.ZipFile(result, 'x') as out:
        out.write(stage / 'resources.pb', 'resources.pb')
        out.write(stage / 'AndroidManifest.xml', 'AndroidManifest.xml')
        for package, prefix in ((h, ''), (l, 'life_')):
            for item in package.infolist():
                name = item.filename
                if not name.startswith('res/') or item.is_dir():
                    continue
                target = 'res/' + prefix + name[4:]
                require(target not in out.NameToInfo, 'Duplicate resource '+target)
                out.writestr(target, package.read(name))
    return result


def assemble(app, module, compiled, stage, libs):
    seen = set()
    dest = stage / 'team-unsigned.apk'
    with (zipfile.ZipFile(app) as h, zipfile.ZipFile(module) as l,
          zipfile.ZipFile(compiled) as r, zipfile.ZipFile(dest, 'x') as out):
        def add(name, value, compress=zipfile.ZIP_DEFLATED):
            require(name not in seen and not name.lower().endswith(('.apk','.jks','.p12','.keystore')),
                    'Unexpected file '+name)
            entry = zipfile.ZipInfo(name, (2026, 12, 26, 0, 0, 0))
            out.writestr(entry, value, compress_type=compress, compresslevel=9)
            seen.add(name)

        # Keep every JNI library, including the scanner, in the packaging mode
        # chosen by AGP. Do not compress assets that need file-descriptor access.
        jni_mode = h.getinfo('lib/arm64-v8a/libflutter.so').compress_type
        require(jni_mode in (zipfile.ZIP_STORED, zipfile.ZIP_DEFLATED), 'JNI ZIP method')
        for item in h.infolist():
            name = item.filename
            if name.startswith('lib/') and name.endswith('.so'):
                require(item.compress_type == jni_mode, 'Mixed JNI storage: ' + name)
            if item.is_dir() or name.startswith('res/') or name in ('AndroidManifest.xml','resources.arsc'):
                continue
            require(not re.fullmatch(r'META-INF/[^/]+\.(?:MF|SF|RSA|DSA|EC)', name, re.I), 'Expected unsigned host')
            add(name, h.read(item), item.compress_type)
        for item in r.infolist():
            n = item.filename
            if n in ('AndroidManifest.xml','resources.arsc') or n.startswith('res/'):
                add(n, r.read(item), zipfile.ZIP_STORED if n == 'resources.arsc' else item.compress_type)
        add('classes2.dex', (stage / 'classes2.dex').read_bytes(), h.getinfo('classes.dex').compress_type)
        for item in l.infolist():
            n = item.filename
            if n.startswith('META-INF/mochi-compose/') and n in seen:
                require(h.read(n) == l.read(item), 'Conflicting Mochi attribution: ' + n)
                continue
            if n.startswith(('assets/mlkit_barcode_models/', 'assets/mochi-icons/',
                             'META-INF/mochi-compose/', 'META-INF/services/')):
                add(n, l.read(item), item.compress_type)
            elif n.startswith('okhttp3/internal/publicsuffix/'):
                add('lifelibs/' + n, l.read(item), item.compress_type)
            elif n.endswith('.properties') and '/' not in n and n not in seen:
                add(n, l.read(item), item.compress_type)
            elif n.startswith('META-INF/') and n.endswith('/LICENSE.txt') and n not in seen:
                add(n, l.read(item), item.compress_type)
        # Use scanner libraries matching every ABI actually packaged by the host
        # and the supplied module. Compatibility builds include armeabi-v7a in
        # addition to arm64-v8a; normal builds can still include x86_64.
        abis = tuple(arch for arch in ('arm64-v8a', 'armeabi-v7a', 'x86_64')
                     if f'lib/{arch}/libapp.so' in seen)
        require(abis, 'No host ABI libraries')
        for arch in abis:
            shared = f'lib/{arch}/libandroidx.graphics.path.so'
            require(shared in l.namelist() and shared in h.namelist(), 'Graphics JNI missing: ' + arch)
            require(h.read(shared) == l.read(shared), 'Graphics JNI mismatch: ' + arch)
        names = {'libbarhopper_v3.so','libimage_processing_util_jni.so','libsurface_util_jni.so'}
        for arch in abis:
            remaining = set(names)
            for lib in libs:
                if lib.suffix != '.aar':
                    continue
                with zipfile.ZipFile(lib) as aar:
                    for stem in sorted(remaining):
                        path = f'jni/{arch}/{stem}'
                        target = f'lib/{arch}/{stem}'
                        if path not in aar.namelist():
                            continue
                        require(target in l.namelist() and l.read(target) == aar.read(path),
                                'JNI mismatch: ' + target)
                        if target not in seen:
                            add(target, aar.read(path), jni_mode)
                        remaining.remove(stem)
            require(not remaining, 'Missing scanner libraries: ' + arch)
    with zipfile.ZipFile(dest) as result:
        require(not result.testzip() and len(result.namelist()) == len(seen), 'ZIP integrity error')
    return dest

def build(args, temporary):
    here = Path(__file__).resolve().parent
    app, module, dest = args.host.resolve(), args.module.resolve(), args.out.resolve()
    require(sha(module) == MODULE, 'Not the pinned original Qingguai 0.1.5')
    require(dest.name.endswith('.apk') and not dest.exists(), 'Use a new local output path')
    require(args.keystore.is_file() and args.keystore.name == 'debug.keystore', 'Personal preview signing only')
    libs = dependencies(args.cache, args.fetch)
    cp = os.pathsep.join([str(temporary)] + [str(p.resolve()) for p in libs if p.suffix == '.jar'])
    ext = '.exe' if os.name == 'nt' else ''
    bt = args.sdk / 'build-tools/36.0.0'
    aapt, align = bt / ('aapt2'+ext), bt / ('zipalign'+ext)
    java, javac = args.jdk / 'bin' / ('java'+ext), args.jdk / 'bin' / ('javac'+ext)
    signer = [java, '-jar', bt / 'lib/apksigner.jar']
    signed_by = command(signer + ['verify', '--verbose', '--print-certs', module])
    require('certificate SHA-256 digest: '+MODULE_CERT in signed_by and
            'Verified using v2 scheme (APK Signature Scheme v2): true' in signed_by, 'Module identity')
    badge = command([aapt, 'dump', 'badging', app])
    settings = (Path(__file__).resolve().parents[2] / 'gradle.properties').read_text('utf-8')
    code = re.search(r'^appVersionCode=(\d+)\s*$', settings, re.M).group(1)
    version = re.search(r'^appVersionName=([\d.]+)\s*$', settings, re.M).group(1)
    require(f"package: name='{APP}' versionCode='{code}' versionName='{version}'" in badge, 'Wrong personal campus host')
    manifest = command([aapt, 'dump', 'xmltree', '--file', 'AndroidManifest.xml', app])
    require('com.qiekj.lite.MainActivity' in manifest and 'com.qiekj.lite.QrScannerActivity' in manifest and
            'REQUEST_INSTALL_PACKAGES' not in manifest and 'QUERY_ALL_PACKAGES' not in manifest,
            'Build the campusLifeModule preview first')
    command([javac, '-encoding', 'UTF-8', '--release', '17', '-cp', cp, '-d', temporary, here / 'LifeLink.java'])
    hr, lr = temporary / 'host.proto.zip', temporary / 'life.proto.zip'
    convert(aapt, app, hr, 'proto')
    convert(aapt, module, lr, 'proto')
    command([java,'-Xmx1024m','-cp',cp,'LifeLink',app,module,hr,lr,temporary])
    proto = merge_resources(hr,lr,temporary)
    table = temporary / 'compiled.zip'
    convert(aapt, proto, table, 'binary')
    unsigned = assemble(app, module, table, temporary, libs)
    aligned = temporary / 'aligned.apk'
    command([align, '-P', '16', '4', unsigned, aligned])
    signed = temporary / 'signed.apk'
    # The existing local preview identity, never the author's or a release identity.
    environment = os.environ.copy()
    environment.setdefault('CAMPUS_DEBUG_PASS', 'android')
    command(signer + ['sign', '--ks', args.keystore, '--ks-key-alias', 'androiddebugkey',
                       '--ks-pass','env:CAMPUS_DEBUG_PASS', '--key-pass', 'env:CAMPUS_DEBUG_PASS',
                       '--v4-signing-enabled', 'false', '--out', signed, aligned], env=environment)
    command([align, '-c', '-P', '16', '4', signed])
    command(signer + ['verify', '--verbose', '--print-certs', signed])
    new_badge = command([aapt, 'dump', 'badging', signed])
    for key in ('package:', 'minSdkVersion:', 'targetSdkVersion:', 'application-label:', 'native-code:', 'uses-permission:'):
        def present(text):
            return sorted(line for line in text.splitlines() if line.startswith(key))
        require(present(new_badge)==present(badge) and present(badge), 'Badging mismatch '+key)
    with zipfile.ZipFile(signed) as z:
        require(z.testzip() is None, 'Corrupt ZIP')
        native = [i for i in z.infolist() if i.filename.startswith('lib/') and i.filename.endswith('.so')]
        extracts = not re.search(r'android:extractNativeLibs\([^)]*\)=false', manifest)
        expected = zipfile.ZIP_DEFLATED if extracts else zipfile.ZIP_STORED
        require(native and all(i.compress_type == expected for i in native), 'JNI manifest mismatch')
        require([n for n in z.namelist() if n.lower().endswith('.apk')] == [], 'Nested APK')
    dest.parent.mkdir(parents=True, exist_ok=True)
    with signed.open('rb') as origin, dest.open('xb') as target:
        shutil.copyfileobj(origin, target)
    require(sha(dest) == sha(signed), 'Readback')
    print(json.dumps({'signed': dest.name, 'bytes': dest.stat().st_size, 'sha256': sha(dest),
                      'host': sha(app), 'module': sha(module)}, ensure_ascii=False))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    for arg in ('host','module','out','sdk','jdk','keystore','cache'):
        parser.add_argument('--'+arg, type=Path, required=True)
    parser.add_argument('--fetch', action='store_true', help='Download only missing pinned build dependencies')
    args = parser.parse_args()
    # No user binaries, generated class files or signing material in the source tree.
    args.out.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix='life-assembly-', dir=args.out.parent) as scratch:
        build(args, Path(scratch))
