'''Shortcuts to launcher actions are drawn in the theme colors.'''

import json
import time

from collections import Counter
from collections.abc import Callable
from typing import cast

import pytest

from launcher import PACKAGE, Launcher, settled

type Area = tuple[int, int, int, int]
type Color = tuple[int, int, int]

ACTION = 'アプリ検索を開く'
WHITE = (255, 255, 255)
THEME = 'secure theme_customization_overlay_packages'


@pytest.fixture
def shortcut(launcher: Launcher):
    launcher.restart()
    launcher.ui.long_click(540, 1300, 1)
    launcher.icon('ウィジェット').click(timeout=5)
    launcher.ui(packageName=PACKAGE, className='android.widget.EditText').click(timeout=5)
    launcher.sh('input text Lunachair')
    launcher.icon('Lunachair, アクション').click(timeout=5)
    launcher.icon('アクション').click(timeout=5)
    launcher.icon('追加').click(timeout=5)
    launcher.icon(ACTION).click(timeout=5)
    launcher.ui(resourceId=f'{PACKAGE}:id/workspace').must_wait(timeout=10)
    icon = launcher.icon(ACTION)
    icon.must_wait(timeout=10)
    launcher.home()
    yield icon.bounds()
    launcher.sh(f'settings delete {THEME}; cmd uimode night no')


def background(launcher: Launcher, area: Area) -> Color:
    '''The color of the icon background, the largest part of the area in a single color.'''
    image = launcher.emulator.screenshot().crop(area)
    pixels = cast(tuple[Color, ...], image.get_flattened_data())
    return Counter(pixels).most_common(1)[0][0]


def is_same(a: Color, b: Color):
    # The launcher rounds differently between an icon that it just drew and one that it loaded.
    return all(abs(x - y) <= 2 for x, y in zip(a, b, strict=True))


def wait_change(read: Callable[[], Color], last: Color):
    deadline = time.monotonic() + 15
    while time.monotonic() < deadline:
        if not is_same(now := read(), last):
            return now
    raise TimeoutError(f'The icon background stayed {last}')


def test_colors_follow_the_theme(launcher: Launcher, shortcut: Area):
    def color():
        return settled(lambda: background(launcher, shortcut))

    first = color()
    assert first != WHITE

    palette = {
        'android.theme.customization.system_palette': 'FF7A00',
        'android.theme.customization.color_source': 'preset',
    }
    launcher.sh(f"settings put {THEME} '{json.dumps(palette)}'")
    orange = wait_change(color, first)
    launcher.restart()
    assert is_same(color(), orange)

    launcher.sh('cmd uimode night yes')
    dark = wait_change(color, orange)
    launcher.pause()
    launcher.sh('cmd uimode night no')
    launcher.restart()
    assert is_same(color(), orange)
    assert WHITE not in (orange, dark)


def test_colors_stay_during_a_drag(launcher: Launcher, shortcut: Area):
    color = settled(lambda: background(launcher, shortcut))
    left, top, right, _ = shortcut
    x, y = (left + right) // 2, top + (right - left) // 2
    launcher.ui.touch.down(x, y).sleep(1).move(x + 50, y + 100).move(540, 1100).sleep(0.5)
    dragged = settled(lambda: background(launcher, (440, 1000, 640, 1200)))
    launcher.ui.touch.up(540, 1100)
    assert is_same(dragged, color)
