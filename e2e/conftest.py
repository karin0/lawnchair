import os

from pathlib import Path

import pytest

import emulator
import launcher as launcher_module
import sdk

from launcher import Launcher

OUT = Path(__file__).parent / 'out'
RELEASE = sdk.HERE.parent / 'build/outputs/apk/lawnWithQuickstepGithub/release'


def pytest_addoption(parser: pytest.Parser):
    parser.addoption('--apk', type=Path, help='launcher to test, the last release build by default')


@pytest.fixture(scope='session')
def apk(request: pytest.FixtureRequest) -> Path:
    return request.config.getoption('--apk') or max(
        RELEASE.glob('*.apk'), key=lambda path: path.stat().st_mtime
    )


@pytest.fixture(scope='session')
def apps(tmp_path_factory: pytest.TempPathFactory):
    '''The APK of each fixture app by its package name.'''
    work = tmp_path_factory.mktemp('apps')
    keystore = work / 'test.jks'
    sdk.make_keystore(keystore)
    apps = [
        ('ice', 'test.ice.a', 'Ice Alpha'),
        ('ice', 'test.ice.b', 'Ice 銀行'),
        ('ice', 'test.ice.s', 'Ice System'),
        ('pack', 'test.pack', 'Pack'),
        ('labels', 'test.labels', 'Labels'),
        ('recents', 'test.recents', 'Recents'),
    ]
    return {
        package: sdk.build_app(template, package, label, keystore, work)
        for template, package, label in apps
    }


@pytest.fixture(scope='session')
def device(apk: Path, apps: dict[str, Path], tmp_path_factory: pytest.TempPathFactory):
    '''A copy of the virtual device with the launcher installed the way QuickSwitch does.'''
    worker = int(os.environ.get('PYTEST_XDIST_WORKER', 'gw0').removeprefix('gw'))
    work = tmp_path_factory.mktemp('device')
    with emulator.running(5554 + 2 * worker, work / 'emulator.log', '-read-only') as device:
        device.adb('remount')
        launcher_module.install_like_quickswitch(device, apk, apps['test.recents'], work)
        launcher_module.install_system_app(device, apps['test.ice.s'], 'app/test.ice.s')
        # The launcher of the system crashes once it no longer provides the recent apps screen.
        device.sh('settings put global hide_error_dialogs 1')
        # The tests search for settings pages by their Japanese titles.
        device.sh('setprop persist.sys.locale ja-JP')
        device.restart_framework()
        # A web suggestion can have the same text as the result that a test expects.
        device.sh('svc wifi disable; svc data disable')
        # An input method would compose the typed queries and cover the results.
        for method in device.sh('ime list -s').splitlines():
            device.sh(f'pm disable-user --user 0 {method.partition("/")[0]}')
        for package in ('test.ice.a', 'test.ice.b', 'test.pack', 'test.labels'):
            device.adb('install', apps[package])
        device.sh(
            f'cmd role add-role-holder android.app.role.HOME {launcher_module.PACKAGE};'
            'input keyevent WAKEUP; wm dismiss-keyguard'
        )
        Launcher(device).restart()
        yield device


@pytest.fixture
def launcher(device: emulator.Emulator, request: pytest.FixtureRequest):
    '''The launcher, paused, with a home screen that is empty but for its hotseat.'''
    launcher = Launcher(device)
    launcher.pause()
    launcher.unfreeze('test.ice.a', 'test.ice.b', 'test.ice.s')
    launcher.clear_desktop()
    launcher.set_icon_pack('')
    device.sh('logcat -b all -c')
    failures = request.session.testsfailed
    yield launcher
    crashes = launcher.crashes()
    if crashes or request.session.testsfailed > failures:
        OUT.mkdir(exist_ok=True)
        device.screenshot().save(OUT / f'{request.node.name}.png')
        (OUT / f'{request.node.name}.log').write_text(device.sh('logcat -b all -d'))
        (OUT / f'{request.node.name}.threads').write_text(launcher.dump_threads())
    assert not crashes
