'''Apps that are disabled as a whole stay usable from the launcher.'''

import time

from collections import Counter
from collections.abc import Callable
from pathlib import Path

import pytest

from launcher import Launcher, settled

LAUNCHER_INTENT = (
    '#Intent;action=android.intent.action.MAIN;category=android.intent.category.LAUNCHER;'
    'launchFlags=0x10200000;component={};end'
)
SHORTCUT_INTENT = (
    '#Intent;action=android.intent.action.MAIN;category=com.android.launcher3.DEEP_SHORTCUT;'
    'launchFlags=0x10200000;package=test.ice.a;component=test.ice.a/test.ice.Main;'
    'S.shortcut_id=shortcut;end'
)
ALPHA = 'test.ice.a/test.ice.Main'
ALPHA_ALT = 'test.ice.a/test.ice.Alt'
BANK = 'test.ice.b/test.ice.Main'
SYSTEM = 'test.ice.s/test.ice.Main'
PAIR = 'Ice Alpha | Ice 銀行'


def place_apps(launcher: Launcher, *components: str):
    for x, component in enumerate(components):
        launcher.place(cellX=x, title='', intent=LAUNCHER_INTENT.format(component))
    launcher.restart()


def test_home_icon_stays_and_opens(launcher: Launcher):
    place_apps(launcher, ALPHA, BANK)
    launcher.freeze('test.ice.a', 'test.ice.b')
    assert launcher.app_icons() == [ALPHA, BANK]
    launcher.restart()
    assert launcher.app_icons() == [ALPHA, BANK]
    launcher.icon('Ice Alpha').click(timeout=5)
    assert launcher.is_open('test.ice.a')
    assert launcher.is_enabled('test.ice.a')
    assert not launcher.is_enabled('test.ice.b')


def test_icon_is_badged_and_uses_the_icon_pack(launcher: Launcher):
    launcher.set_icon_pack('test.pack')
    place_apps(launcher, ALPHA)
    area = launcher.icon('Ice Alpha').bounds()

    def green_pixels():
        image = launcher.emulator.screenshot().crop(area)
        return Counter(image.get_flattened_data())[0, 0xAA, 0]

    def until(is_drawn: Callable[[int], bool]):
        deadline = time.monotonic() + 10
        while not is_drawn(count := settled(green_pixels)):
            assert time.monotonic() < deadline, count
        return count

    enabled = until(lambda count: count > 0)
    launcher.freeze('test.ice.a')
    # The badge covers a corner of the green square.
    until(lambda count: 0 < count < enabled)


def test_search_finds_and_opens(launcher: Launcher):
    launcher.restart()
    launcher.freeze('test.ice.b')
    assert 'Ice 銀行 Alt' not in launcher.search('ginkou', 'Ice 銀行')
    launcher.icon('Ice 銀行').click()
    assert launcher.is_open('test.ice.b')
    assert launcher.is_enabled('test.ice.b')


def test_drag_from_the_drawer(launcher: Launcher):
    launcher.restart()
    launcher.freeze('test.ice.b')
    launcher.search('ginkou', 'Ice 銀行')
    launcher.icon('Ice 銀行').drag_to(700, 1300, duration=1)
    time.sleep(2)
    assert launcher.app_icons() == [BANK]
    assert not launcher.is_enabled('test.ice.b')
    launcher.restart()
    launcher.icon('Ice 銀行').click(timeout=5)
    assert launcher.is_open('test.ice.b')


def test_enabling_elsewhere_keeps_the_icon(launcher: Launcher):
    place_apps(launcher, ALPHA)
    launcher.freeze('test.ice.a')
    launcher.unfreeze('test.ice.a')
    time.sleep(1.5)
    assert launcher.app_icons() == [ALPHA]
    assert launcher.icon('Ice Alpha').exists


def test_shortcut_and_widget_disappear(launcher: Launcher):
    launcher.place(cellX=1, itemType=6, title='', intent=SHORTCUT_INTENT)
    launcher.place(cellX=2, itemType=4, restored=1, appWidgetProvider='test.ice.a/test.ice.Widget')
    place_apps(launcher, ALPHA)
    types = 'select itemType from favorites where container = -100 order by 1'
    assert launcher.sql(types) == ['0', '4', '6']
    launcher.freeze('test.ice.a')
    assert launcher.sql(types) == ['0']


def test_uninstalling_removes_the_icon(launcher: Launcher, apps: dict[str, Path]):
    place_apps(launcher, ALPHA, BANK)
    launcher.freeze('test.ice.a')
    launcher.sh('pm uninstall test.ice.a')
    time.sleep(1.5)
    icons = launcher.app_icons()
    launcher.emulator.adb('install', apps['test.ice.a'])
    assert icons == [BANK]


def test_icon_follows_a_renamed_activity(launcher: Launcher):
    '''An app can switch its launcher icon by enabling another activity.'''
    place_apps(launcher, ALPHA)
    launcher.freeze('test.ice.a')
    launcher.sh(f'pm enable {ALPHA_ALT}; sleep 0.3; pm disable {ALPHA}')
    time.sleep(2)
    try:
        assert launcher.app_icons() == [ALPHA_ALT]
        launcher.icon('Ice Alpha Alt').click(timeout=5)
        assert launcher.is_open('test.ice.a')
    finally:
        launcher.sh(f'pm default-state {ALPHA}; pm default-state {ALPHA_ALT}')


def test_system_app_is_only_on_the_home_screen(launcher: Launcher):
    place_apps(launcher, SYSTEM)
    launcher.search('ice', 'Ice System')
    launcher.freeze('test.ice.a', 'test.ice.s')
    assert 'Ice System' not in launcher.search('ice', 'Ice Alpha')
    launcher.restart()
    launcher.icon('Ice System').click(timeout=5)
    assert launcher.is_open('test.ice.s')
    launcher.search('ice', 'Ice System')


def test_app_pair_opens(launcher: Launcher):
    place_pair(launcher)
    launcher.freeze('test.ice.a', 'test.ice.b')
    launcher.restart()
    launcher.icon(PAIR).click(timeout=5)
    time.sleep(3)
    assert launcher.is_enabled('test.ice.a')
    assert launcher.is_enabled('test.ice.b')
    packages = {node.attrib['package'] for node in launcher.ui.xpath('//*[@package]').all()}
    assert {'test.ice.a', 'test.ice.b'} <= packages
    # On Android 17 the animation of upstream crashes the launcher, even with enabled apps.
    launcher.clear_crashes()


def place_pair(launcher: Launcher):
    launcher.place(_id=910, cellX=0, itemType=10, title='')
    # The rank holds the side of the split screen and its ratio, as AppPairsController encodes them.
    for component, rank in ((ALPHA, 1), (BANK, 65537)):
        intent = LAUNCHER_INTENT.format(component)
        launcher.place(container=910, cellX=0, cellY=0, title='', intent=intent, rank=rank)


@pytest.mark.parametrize('delay', [0, 0.02, 0.05, 0.1, 0.15, 0.2, 0.3])
def test_icon_survives_quick_state_changes(launcher: Launcher, delay: float):
    place_apps(launcher, ALPHA)
    freeze, unfreeze = 'pm disable-user --user 0 test.ice.a', 'pm enable test.ice.a'
    launcher.sh(f'{freeze}; sleep 0.5; {unfreeze}; sleep {delay}; {freeze}; sleep 1')
    assert launcher.app_icons() == [ALPHA]


@pytest.mark.parametrize('delay', [0, 0.05, 0.1, 0.15, 0.2, 0.3])
def test_tapping_during_the_uninstallation(launcher: Launcher, apps: dict[str, Path], delay: float):
    place_apps(launcher, ALPHA)
    launcher.freeze('test.ice.a')
    x, y = launcher.icon('Ice Alpha').center()
    launcher.sh(f'(pm uninstall test.ice.a) & sleep {delay}; input tap {x} {y}; wait')
    time.sleep(1)
    launcher.emulator.adb('install', apps['test.ice.a'])
