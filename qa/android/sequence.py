"""Run ELVIA checks after proving the Android control is interactive."""
from pathlib import Path
import hashlib
from io import BytesIO
import sys
import time

from PIL import Image, ImageChops

OUT = Path(__file__).resolve().parent
import ui_helpers as smoke

smoke.OUT = OUT

def capture(name, package):
    data = smoke.adb('exec-out', 'screencap', '-p', timeout=35, binary=True)
    with Image.open(BytesIO(data)) as shot:
        rgb = shot.convert('RGB')
        print(name, shot.size, rgb.getextrema(), flush=True)
        (OUT / (name + '.png')).write_bytes(data)
        assert rgb.getbbox(), f'{name}: fully black screenshot'
    frames = smoke.adb('shell', 'dumpsys', 'gfxinfo', package, 'framestats', timeout=30)
    (OUT / (name + '-frames.log')).write_text(frames)

def focus(expected):
    deadline = time.monotonic() + 55
    while time.monotonic() < deadline:
        state = smoke.adb('shell', 'dumpsys', 'window', timeout=15)
        line = next((line for line in state.splitlines() if 'mCurrentFocus=' in line), '')
        print(line.strip(), flush=True)
        if 'Not Responding' in line:
            raise RuntimeError(f'Android ANR window: {line.strip()}')
        if expected in line:
            return
        time.sleep(2)
    raise RuntimeError(f'Expected window focus for {expected} did not appear')


def reset():
    smoke.adb('shell', 'dumpsys', 'gfxinfo', smoke.PROBE, 'reset', timeout=25)

def main():
    smoke.wait_ready()
    print(smoke.adb('shell', 'am', 'start', '-W', '-a', 'android.settings.SETTINGS', timeout=70), flush=True)
    focus('com.android.settings')
    nodes = smoke.dump('android-settings')
    assert any(n.get('package') == 'com.android.settings' for n in nodes)
    capture('android-settings', 'com.android.settings')
    apk = Path(sys.argv[1]) if len(sys.argv) > 1 else OUT.parent / 'os-display-recovery' / 'ELVIA-OS-12.7-test.apk'
    expected = hashlib.sha256(apk.read_bytes()).hexdigest()
    print(smoke.adb('install', '-r', apk, timeout=150), flush=True)
    path = smoke.adb('shell', 'pm', 'path', smoke.PROBE, timeout=25).strip().removeprefix('package:')
    actual = smoke.adb('shell', 'sha256sum', path, timeout=35).split()[0]
    assert expected == actual, f'Installed APK SHA256 differs: {actual}'
    print('Installed APK SHA256', actual, flush=True)
    with Image.open(OUT / 'android-settings.png') as control:
        width, height = control.size
    swipe = smoke.swipe
    smoke.swipe = lambda x, start, end: swipe(x * width // 1280, start * height // 720, end * height // 720)
    reset()
    smoke.start('OsdActivity')
    focus(smoke.PROBE)
    capture('osd', smoke.PROBE)
    reset()
    smoke.theme('sequence')
    capture('theme-center', smoke.PROBE)
    previous = smoke.adb('shell', 'cmd', 'uimode', 'night', timeout=25).strip().split()[-1]
    try:
        for mode in ('no', 'yes'):
            reset()
            smoke.adb('shell', 'cmd', 'uimode', 'night', mode, timeout=25)
            time.sleep(6)
            focus(smoke.PROBE)
            capture('day' if mode == 'no' else 'night', smoke.PROBE)
        with Image.open(OUT / 'day.png') as day, Image.open(OUT / 'night.png') as night:
            for image in (day, night):
                image.load()
            assert ImageChops.difference(day.convert('RGB'), night.convert('RGB')).getbbox()
    finally:
        if previous in ('auto', 'no', 'yes', 'custom'):
            smoke.adb('shell', 'cmd', 'uimode', 'night', previous, timeout=25)
    reset()
    smoke.widget('sequence')
    capture('external-widget', smoke.PROBE)

if __name__ == '__main__':
    main()
