'''The Android SDK that builds the launcher, and the fixture apps built with it.'''

import os
import shutil
import subprocess

from pathlib import Path
from string import Template
from zipfile import ZipFile

HERE = Path(__file__).parent


def _sdk_dir():
    for line in (HERE.parent / 'local.properties').read_text().splitlines():
        if line.startswith('sdk.dir='):
            return Path(line.removeprefix('sdk.dir='))
    raise LookupError('local.properties has no sdk.dir')


def _newest(directory: Path):
    def version(path: Path):
        return [int(n) for n in path.name.removeprefix('android-').split('.') if n.isdecimal()]

    return max(directory.iterdir(), key=version)


SDK = _sdk_dir()
BUILD_TOOLS = _newest(SDK / 'build-tools')
ANDROID_JAR = _newest(SDK / 'platforms') / 'android.jar'
JAVA_BIN = Path(os.environ['JAVA_HOME']) / 'bin'


def _run(*command: str | Path):
    subprocess.run(command, check=True, capture_output=True, text=True, timeout=60)


def make_keystore(path: Path):
    _run(
        JAVA_BIN / 'keytool', '-genkeypair', '-keystore', path, '-storepass', 'android',
        '-alias', 'test', '-keyalg', 'EC', '-validity', '10000', '-dname', 'CN=test',
    )  # fmt: skip


def build_app(template: str, package: str, label: str, keystore: Path, work: Path):
    '''Builds `apps/<template>` with its placeholders filled in and returns the APK.'''
    work /= package
    shutil.copytree(HERE / 'apps' / template, work)
    for xml in work.rglob('*.xml'):
        xml.write_text(Template(xml.read_text()).substitute(package=package, label=label))

    apk, aligned = work / 'unsigned.apk', work / f'{package}.apk'
    _run(BUILD_TOOLS / 'aapt2', 'compile', '--dir', work / 'res', '-o', work / 'res.zip')
    _run(
        BUILD_TOOLS / 'aapt2', 'link', '-o', apk, '-I', ANDROID_JAR,
        '--manifest', work / 'AndroidManifest.xml', work / 'res.zip',
    )  # fmt: skip
    if sources := list(work.rglob('*.java')):
        classes = work / 'classes'
        _run(JAVA_BIN / 'javac', '--release', '17', '-cp', ANDROID_JAR, '-d', classes, *sources)
        _run(
            BUILD_TOOLS / 'd8', '--min-api', '31', '--lib', ANDROID_JAR, '--output', work,
            *classes.rglob('*.class'),
        )  # fmt: skip
        with ZipFile(apk, 'a') as archive:
            archive.write(work / 'classes.dex', 'classes.dex')
    _run(BUILD_TOOLS / 'zipalign', '4', apk, aligned)
    _run(BUILD_TOOLS / 'apksigner', 'sign', '--ks', keystore, '--ks-pass', 'pass:android', aligned)
    return aligned


def permissions_of(apk: Path):
    output = subprocess.check_output(
        [BUILD_TOOLS / 'aapt2', 'dump', 'permissions', apk], text=True, timeout=60
    )
    prefix = "uses-permission: name='"
    return [
        line.removeprefix(prefix).partition("'")[0]
        for line in output.splitlines()
        if line.startswith(prefix)
    ]
