'''Frozen apps stay visible while the launcher lacks the permission to enable them.'''

import pytest

from emulator import Emulator
from launcher import OVERLAY, PACKAGE, Launcher
from test_frozen import ALPHA, PAIR, SYSTEM, place_apps, place_pair


@pytest.fixture(scope='module', autouse=True)
def unprivileged(device: Emulator):
    '''Undoes what QuickSwitch sets up, as a ROM update does until the device is rooted again.'''
    device.sh(f'mv /system/priv-app/{PACKAGE} /system/app/; mv /system/{OVERLAY} /data/local/tmp/')
    device.restart_framework()
    Launcher(device).restart()
    yield
    device.sh(
        f'mv /system/app/{PACKAGE} /system/priv-app/;'
        f'mv /data/local/tmp/test.recents /system/{OVERLAY}'
    )
    device.restart_framework()


def test_icons_stay(launcher: Launcher):
    launcher.freeze('test.ice.a', 'test.ice.s')
    place_apps(launcher, ALPHA, SYSTEM)
    assert launcher.app_icons() == [ALPHA, SYSTEM]
    launcher.icon('Ice Alpha').click(timeout=5)
    assert not launcher.is_open('test.ice.a')
    assert not launcher.is_enabled('test.ice.a')
    launcher.search('ice', 'Ice Alpha')


def test_app_pair_stays_closed(launcher: Launcher):
    place_pair(launcher)
    launcher.freeze('test.ice.a', 'test.ice.b')
    launcher.restart()
    for _ in range(2):
        launcher.icon(PAIR).click(timeout=5)
        assert not launcher.is_open('test.ice.a')
        assert not launcher.is_enabled('test.ice.a')
        assert not launcher.is_enabled('test.ice.b')
