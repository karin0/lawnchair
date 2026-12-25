'''Drives the launcher under test.'''

import re
import shlex
import time

from collections.abc import Callable
from pathlib import Path

import uiautomator2  # pyright: ignore[reportMissingTypeStubs]  # It ships none.

import sdk

from emulator import Emulator

PACKAGE = 'io.github.karin0.lawnchair'
DATA = f'/data/data/{PACKAGE}'
PREFERENCES = f'{DATA}/shared_prefs/com.android.launcher3.prefs.xml'
WHITELISTS = {
    f'/system/etc/permissions/privapp-permissions-{PACKAGE}.xml': (
        '<permissions><privapp-permissions package="{package}">{permissions}'
        '</privapp-permissions></permissions>'
    ),
    f'/system/etc/sysconfig/{PACKAGE}-hiddenapi-package-whitelist.xml': (
        '<config><hidden-api-whitelisted-app package="{package}"/></config>'
    ),
}
OVERLAY = 'product/overlay/test.recents'
DESKTOP = -100


def settled[T](read: Callable[[], T]) -> T:
    '''Returns the value once it stayed the same for a second.'''
    deadline = time.monotonic() + 15
    last, since = read(), time.monotonic()
    while (started := time.monotonic()) < deadline:
        if (now := read()) != last:
            last, since = now, time.monotonic()
        elif started - since >= 1:
            return last
    raise TimeoutError(f'It keeps changing: {last}')


def install_like_quickswitch(emulator: Emulator, apk: Path, overlay: Path, work: Path):
    '''Makes the launcher a privileged app that provides the recent apps screen.

    The framework must restart afterwards.
    '''
    permissions = ''.join(f'<permission name="{p}"/>' for p in sdk.permissions_of(apk))
    for path, template in WHITELISTS.items():
        local = work / Path(path).name
        local.write_text(template.format(package=PACKAGE, permissions=permissions))
        emulator.adb('push', local, path)
    install_system_app(emulator, apk, f'priv-app/{PACKAGE}')
    install_system_app(emulator, overlay, OVERLAY)


def install_system_app(emulator: Emulator, apk: Path, directory: str):
    emulator.sh(f'mkdir -p -m 755 /system/{directory}')
    emulator.adb('push', apk, f'/system/{directory}/base.apk')
    emulator.sh(f'chmod 644 /system/{directory}/base.apk')


class Launcher:
    def __init__(self, emulator: Emulator):
        self.emulator = emulator
        self.sh = emulator.sh
        self.ui = uiautomator2.connect(self.emulator.serial)

    def pause(self):
        '''Suspends the launcher until the restart, so that its files can be written.

        The system starts a stopped launcher again at once, which would then read them too early.
        '''
        if not self.sh(f'pidof {PACKAGE} || true'):
            self.restart()
        for _ in range(20):
            self.sh(f'kill -STOP $(pidof {PACKAGE})')
            try:
                self.sql('begin immediate; rollback')
            except RuntimeError:
                # The launcher holds the lock of its database, so let it finish.
                self.sh(f'kill -CONT $(pidof {PACKAGE}); sleep 0.2')
            else:
                return
        raise TimeoutError('The database of the launcher stays locked')

    def restart(self):
        self.sh(f'am force-stop {PACKAGE}')
        # The screen can stay black if the key arrives while the system starts the launcher again.
        time.sleep(1)
        self.home()
        self.ui(resourceId=f'{PACKAGE}:id/workspace').must_wait(timeout=20)
        # The model binds the icons after the empty workspace is shown.
        self.ui(resourceId=f'{PACKAGE}:id/hotseat').child(
            className='android.widget.TextView'
        ).must_wait(timeout=20)
        # The launcher can handle the home key after that, and then closes what a test opened.
        time.sleep(1)

    def home(self):
        self.sh('input keyevent HOME')

    def set_preference(self, tag: str, name: str, content: str):
        '''Writes a shared preference. The launcher must be paused.'''
        entry = f'<{tag} name="{name}"{content}'
        self.sh(f"sed -i '/name=\"{name}\"/d; s#</map>#{entry}\\n</map>#' {PREFERENCES}")

    def set_icon_pack(self, package: str):
        self.set_preference('string', 'pref_iconPackPackage', f'>{package}</string>')

    def sql(self, statement: str):
        (database,) = self.sh(f'ls {DATA}/databases/launcher*.db').splitlines()
        return self.sh(f'sqlite3 {database} {shlex.quote(statement)}').splitlines()

    def place(self, **columns: str | int):
        '''Puts an item on the first row of the home screen. The launcher must be paused.'''
        row = {
            'container': DESKTOP, 'screen': 0, 'cellY': 1, 'spanX': 1, 'spanY': 1, 'itemType': 0,
        } | columns  # fmt: skip
        values = ', '.join(f"'{value}'" for value in row.values())
        self.sql(f'insert into favorites({', '.join(row)}) values({values})')

    def clear_desktop(self):
        self.sql('delete from favorites where container != -101')

    def app_icons(self):
        '''The components of the test apps on the home screen.'''
        rows = '\n'.join(self.sql('select intent from favorites where itemType = 0'))
        return sorted(re.findall(r'component=(test\.[^;]*)', rows))

    def icon(self, label: str):
        return self.ui(packageName=PACKAGE, text=label)

    def open_drawer(self):
        '''Opens the app drawer and returns its search field.'''
        field = self.ui(packageName=PACKAGE, className='android.widget.EditText')
        for _ in range(4):
            self.home()
            time.sleep(0.5)
            self.ui.swipe(540, 1500, 540, 300, 0.2)
            if field.wait(timeout=3):
                return field
        raise TimeoutError('The app drawer did not open')

    def search(self, query: str, *expected: str):
        '''Types the query in the drawer and returns the results once they hold the expected ones.

        The launcher finds Japanese readings only a while after it started.
        '''
        self.open_drawer().click()
        self.sh(f'input text {shlex.quote(query)}')
        deadline = time.monotonic() + 15
        while not set(expected) <= set(results := settled(self._results)):
            if time.monotonic() > deadline:
                raise TimeoutError(f'{query} finds {results} instead of {expected}')
        return results

    def _results(self) -> list[str]:
        results = f'//*[@resource-id="{PACKAGE}:id/search_results_list_view"]'
        return [node.text for node in self.ui.xpath(f'{results}//*[@text!=""]').all()]

    def is_open(self, package: str):
        return self.ui.app_wait(package, timeout=8, front=True) != 0

    def is_enabled(self, package: str):
        return f'package:{package}' not in self.sh('pm list packages -d').splitlines()

    def freeze(self, *packages: str):
        for package in packages:
            self.sh(f'pm disable-user --user 0 {package}')
        time.sleep(1.5)

    def unfreeze(self, *packages: str):
        for package in packages:
            self.sh(f'pm enable {package}')

    def clear_crashes(self):
        self.sh('logcat -b crash -c')

    def crashes(self):
        lines = self.sh('logcat -b crash -d').splitlines()
        return [line for line in lines if f'Process: {PACKAGE}' in line]

    def dump_threads(self):
        '''The stack of each thread, which shows where a launcher that does not respond hangs.'''
        self.sh(f'rm -f /data/anr/*; kill -QUIT $(pidof {PACKAGE}); sleep 2')
        return self.sh('cat /data/anr/* 2>&1 || true')
