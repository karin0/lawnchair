'''Starts the emulator and runs commands in it.'''

import os
import socket
import subprocess
import time

from collections.abc import Callable
from contextlib import contextmanager
from io import BytesIO
from pathlib import Path

from PIL import Image

HOME = Path(os.environ.get('XDG_CACHE_HOME', Path.home() / '.cache')) / 'lawnchair-emu'
AVD = 'e2e'
ADB = HOME / 'platform-tools/adb'


class Emulator:
    def __init__(self, port: int):
        self.serial = f'emulator-{port}'

    def adb(self, *args: str | Path, timeout: float = 60):
        result = subprocess.run(
            [ADB, '-s', self.serial, *args],
            capture_output=True, text=True, timeout=timeout, check=False,
        )  # fmt: skip
        if result.returncode:
            raise RuntimeError(
                f'adb {args} exited {result.returncode}: {result.stderr or result.stdout}'
            )
        return result.stdout.strip()

    def screenshot(self):
        png = subprocess.check_output(
            [ADB, '-s', self.serial, 'exec-out', 'screencap', '-p'], timeout=30
        )
        return Image.open(BytesIO(png)).convert('RGB')

    def sh(self, command: str, timeout: float = 60):
        return self.adb('shell', command, timeout=timeout)

    def _wait(self, is_done: Callable[[], bool], timeout: float):
        '''Waits through the refused connections of a device that is starting.'''
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            try:
                if is_done():
                    return
            except RuntimeError, subprocess.TimeoutExpired:
                pass
            time.sleep(1)
        raise TimeoutError(f'{self.serial} did not start within {timeout} s')

    def wait_boot(self, timeout: float):
        '''Waits for the home screen role, which the system serves much later than adb.'''
        command = 'getprop sys.boot_completed; cmd role get-role-holders android.app.role.HOME'
        self._wait(lambda: self.sh(command, timeout=10).startswith('1'), timeout)

    def root(self):
        def is_root():
            self.adb('root', timeout=10)
            return self.sh('id -u', timeout=10) == '0'

        self._wait(is_root, 60)

    def restart_framework(self):
        '''Makes the system read its partition again, in a third of the time of a reboot.'''
        self.sh('stop; setprop sys.boot_completed 0; start')
        self.wait_boot(120)
        # The server of uiautomator2 outlives the framework that it is connected to.
        if server := self.sh('pidof app_process || true'):
            self.sh(f'kill {server}')


@contextmanager
def _started(port: int, log: Path, options: tuple[str, ...]):
    # The commands would reach the emulator that already runs there.
    with socket.socket() as console:
        if console.connect_ex(('127.0.0.1', port)) == 0:
            raise RuntimeError(f'Another emulator uses the port {port}')
    env = os.environ | {'ANDROID_HOME': str(HOME), 'ANDROID_AVD_HOME': str(HOME / 'avd')}
    command = [
        HOME / 'emulator/emulator', '-avd', AVD, '-port', str(port), '-writable-system',
        '-no-window', '-no-audio', '-no-boot-anim', '-no-snapshot',
        '-gpu', 'swiftshader_indirect', *options,
    ]  # fmt: skip
    with log.open('w') as output:
        process = subprocess.Popen(command, env=env, stdout=output, stderr=subprocess.STDOUT)
    try:
        yield Emulator(port)
    finally:
        process.terminate()
        try:
            process.wait(60)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait(60)


@contextmanager
def running(port: int, log: Path, *options: str):
    # An emulator that starts together with others sometimes hangs before Android is up.
    for attempts_left in reversed(range(3)):
        with _started(port, log, options) as emulator:
            try:
                emulator.wait_boot(90)
            except TimeoutError:
                if attempts_left:
                    continue
                raise
            emulator.root()
            yield emulator
            return
