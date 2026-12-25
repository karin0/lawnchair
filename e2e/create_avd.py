'''Downloads the emulator and creates the virtual device that the tests start copies of.'''

import subprocess

import emulator
import sdk

IMAGE = 'system-images;android-37.0;google_apis;x86_64'
CONFIG = f'''\
abi.type=x86_64
disk.dataPartition.size=6G
hw.cpu.arch=x86_64
hw.cpu.ncore=4
hw.keyboard=yes
hw.lcd.density=420
hw.lcd.height=2400
hw.lcd.width=1080
hw.ramSize=3072
image.sysdir.1={IMAGE.replace(';', '/')}/
tag.id=google_apis
'''


def main():
    emulator.HOME.mkdir(parents=True, exist_ok=True)
    # The user answers the license prompts of sdkmanager.
    subprocess.run(
        [
            sdk.SDK / 'cmdline-tools/latest/bin/sdkmanager', f'--sdk_root={emulator.HOME}',
            'emulator', 'platform-tools', 'platforms;android-37.0', IMAGE,
        ],
        check=True,
    )  # fmt: skip

    avd = emulator.HOME / 'avd' / f'{emulator.AVD}.avd'
    avd.mkdir(parents=True)
    avd.with_suffix('.ini').write_text(f'path={avd}\ntarget=android-37.0\n')
    (avd / 'config.ini').write_text(CONFIG)

    with emulator.running(5554, emulator.HOME / 'create.log') as device:
        # The tests install the launcher in the system partition.
        device.adb('remount')
        device.adb('reboot')
        device.adb('wait-for-disconnect')
        device.adb('wait-for-device')
        device.wait_boot(240)
        device.sh('reboot -p')
        device.adb('wait-for-disconnect')


if __name__ == '__main__':
    main()
