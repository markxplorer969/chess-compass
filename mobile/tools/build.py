"""Build Chess Compass Mobile without Gradle.

Uses Android SDK build-tools directly: aapt2 -> javac -> d8 -> package -> zipalign -> apksigner.
Usage:
  python tools/build.py            # arm64-v8a only (for phones) -> dist/ChessCompass-mobile.apk
  python tools/build.py --universal  # arm64-v8a + x86_64 (emulator) -> dist/ChessCompass-mobile-universal.apk
"""
import os
import shutil
import subprocess
import sys
import zipfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..'))
SDK = r'D:/hermes_data/android-sdk'
BT = os.path.join(SDK, 'build-tools', '34.0.0')
D8 = os.path.join(SDK, 'build-tools', '36.0.0', 'd8.bat')  # 34.0.0 d8 crashes on JDK 21 (R8 NPE)
ANDROID_JAR = os.path.join(SDK, 'platforms', 'android-34', 'android.jar')
JDK = r'C:/Program Files/Java/jdk-21.0.12'
KEYSTORE = r'C:/Users/UseR/.android/debug.keystore'
EXTRA_LIBS = {
    'x86_64': r'C:/Temp/opencode/sf-build/libstockfish-x86_64.so',
}

BUILD = os.path.join(ROOT, 'build')
DIST = os.path.join(ROOT, 'dist')


def run(cmd, cwd=None):
    env = os.environ.copy()
    env['JAVA_HOME'] = JDK
    env['PATH'] = os.path.join(JDK, 'bin') + os.pathsep + env.get('PATH', '')
    printable = ' '.join('"%s"' % c if ' ' in c else c for c in cmd)
    print('>', printable)
    p = subprocess.run(cmd, cwd=cwd, env=env)
    if p.returncode != 0:
        raise SystemExit('FAILED (%d): %s' % (p.returncode, printable))


def main():
    universal = '--universal' in sys.argv
    os.makedirs(BUILD, exist_ok=True)
    os.makedirs(DIST, exist_ok=True)
    for sub in ('gen', 'classes', 'dex'):
        p = os.path.join(BUILD, sub)
        if os.path.isdir(p):
            shutil.rmtree(p)
        os.makedirs(p)

    # 1. resources
    res_zip = os.path.join(BUILD, 'res.zip')
    if os.path.exists(res_zip):
        os.remove(res_zip)
    run([os.path.join(BT, 'aapt2.exe'), 'compile', '--dir', os.path.join(ROOT, 'res'), '-o', res_zip], cwd=ROOT)
    base_apk = os.path.join(BUILD, 'base-unsigned.apk')
    if os.path.exists(base_apk):
        os.remove(base_apk)
    run([
        os.path.join(BT, 'aapt2.exe'), 'link',
        '-I', ANDROID_JAR,
        '--manifest', os.path.join(ROOT, 'AndroidManifest.xml'),
        '-R', res_zip,
        '--java', os.path.join(BUILD, 'gen'),
        '--min-sdk-version', '24',
        '--target-sdk-version', '34',
        '--auto-add-overlay',
        '-o', base_apk,
    ], cwd=ROOT)

    # 2. javac
    src_dir = os.path.join(ROOT, 'src', 'com', 'chesscompass', 'mobile')
    java_files = [os.path.join(src_dir, n) for n in sorted(os.listdir(src_dir)) if n.endswith('.java')]
    java_files += [os.path.join(BUILD, 'gen', 'com', 'chesscompass', 'mobile', 'R.java')]
    with open(os.path.join(BUILD, 'sources.txt'), 'w', encoding='utf-8') as f:
        for jf in java_files:
            f.write(jf.replace('\\', '/') + '\n')
    classes = os.path.join(BUILD, 'classes')
    run([
        os.path.join(JDK, 'bin', 'javac.exe'), '-encoding', 'UTF-8',
        '-source', '8', '-target', '8',
        '-bootclasspath', ANDROID_JAR,
        '-cp', os.path.join(ROOT, 'libs', 'chesslib-1.3.3.jar'),
        '-d', classes,
        '@' + os.path.join(BUILD, 'sources.txt'),
    ], cwd=ROOT)

    # 2b. package compiled classes into a jar (d8 accepts jars, not directories)
    classes_jar = os.path.join(BUILD, 'classes.jar')
    if os.path.exists(classes_jar):
        os.remove(classes_jar)
    run([os.path.join(JDK, 'bin', 'jar.exe'), 'cf', classes_jar, '-C', classes, '.'], cwd=ROOT)

    # 3. dex
    dexdir = os.path.join(BUILD, 'dex')
    d8_inputs = [classes_jar, os.path.join(ROOT, 'libs', 'chesslib-1.3.3.jar')]
    run([
        D8, '--lib', ANDROID_JAR, '--min-api', '24',
        '--output', dexdir,
    ] + d8_inputs, cwd=ROOT)
    dex_file = os.path.join(dexdir, 'classes.dex')
    if not os.path.isfile(dex_file):
        raise SystemExit('d8 produced no classes.dex')

    # 4. package APK (base resources + classes.dex + native engine libs)
    unsigned = os.path.join(DIST, 'unsigned.apk')
    libs = [('arm64-v8a', os.path.join(ROOT, 'jniLibs', 'arm64-v8a', 'libstockfish.so'))]
    if universal:
        libs.append(('x86_64', EXTRA_LIBS['x86_64']))
    with zipfile.ZipFile(base_apk, 'r') as zin, zipfile.ZipFile(unsigned, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as zout:
        for info in zin.infolist():
            data = zin.read(info.filename)
            zi = zipfile.ZipInfo(info.filename, date_time=info.date_time)
            zi.external_attr = info.external_attr
            if info.filename == 'resources.arsc':
                # targetSdk 30+ requires an uncompressed, 4-byte aligned resources.arsc
                zi.compress_type = zipfile.ZIP_STORED
                zout.writestr(zi, data)
            else:
                zi.compress_type = zipfile.ZIP_DEFLATED
                zout.writestr(zi, data, compresslevel=9)
        zi = zipfile.ZipInfo('classes.dex')
        zi.compress_type = zipfile.ZIP_DEFLATED
        zout.writestr(zi, open(dex_file, 'rb').read(), compresslevel=9)
        for abi, path in libs:
            if not os.path.isfile(path):
                raise SystemExit('missing native lib: ' + path)
            data = open(path, 'rb').read()
            zi = zipfile.ZipInfo('lib/%s/libstockfish.so' % abi)
            zi.compress_type = zipfile.ZIP_DEFLATED
            zout.writestr(zi, data, compresslevel=9)
            print('packed lib/%s/libstockfish.so (%d bytes)' % (abi, len(data)))

    # 5. zipalign
    aligned = os.path.join(BUILD, 'aligned.apk')
    if os.path.exists(aligned):
        os.remove(aligned)
    run([os.path.join(BT, 'zipalign.exe'), '-f', '4', unsigned, aligned], cwd=ROOT)

    # 6. sign
    name = 'ChessCompass-mobile-universal.apk' if universal else 'ChessCompass-mobile.apk'
    out = os.path.join(DIST, name)
    if os.path.exists(out):
        os.remove(out)
    run([
        os.path.join(BT, 'apksigner.bat'), 'sign',
        '--ks', KEYSTORE, '--ks-pass', 'pass:android', '--key-pass', 'pass:android',
        '--v1-signing-enabled', 'true', '--v2-signing-enabled', 'true', '--v3-signing-enabled', 'true',
        '--out', out, aligned,
    ], cwd=ROOT)

    run([os.path.join(BT, 'apksigner.bat'), 'verify', '--verbose', out], cwd=ROOT)
    print('DONE', out, '%.1f MB' % (os.path.getsize(out) / 1024 / 1024))


if __name__ == '__main__':
    main()
