'''The local search finds apps, shortcuts and settings pages by the labels on the screen.'''

import pytest

from launcher import Launcher


@pytest.fixture(autouse=True)
def list_settings_pages(launcher: Launcher):
    launcher.set_preference('boolean', 'pref_searchResultSettingsEntry', ' value="true"/>')
    launcher.restart()


@pytest.mark.parametrize(
    ('query', 'label'),
    [
        ('kamera', 'カメラ設定'),
        ('settei', 'カメラ設定'),
        ('kado', 'PayPayカード'),
        ('ginkou', '銀行アプリ'),
        ('yinyue', '网易云音乐'),
        ('gsyh', '中国工商银行'),
        ('mercari', 'メルカリ'),
        ('mrcl', 'メルカリ'),
        ('test.ice.b', 'Ice 銀行'),
    ],
)
def test_app(launcher: Launcher, query: str, label: str):
    launcher.search(query, label)


@pytest.mark.parametrize(('query', 'label'), [('memo', '新規メモ'), ('saoyisao', '扫一扫')])
def test_shortcut(launcher: Launcher, query: str, label: str):
    launcher.search(query, label)


def test_shortcuts_of_the_only_app(launcher: Launcher):
    launcher.search('ice alpha', 'Ice Alpha', 'Ice Alpha shortcut')


@pytest.mark.parametrize(('query', 'label'), [('wi-fi', 'Wi-Fi'), ('battery', 'バッテリー')])
def test_settings_page(launcher: Launcher, query: str, label: str):
    launcher.search(query, label)


def test_enter_opens_the_first_result(launcher: Launcher):
    launcher.search('ice alpha', 'Ice Alpha')
    launcher.sh('input keyevent ENTER')
    assert launcher.is_open('test.ice.a')
