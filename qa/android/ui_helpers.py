from pathlib import Path
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

OUT = Path(__file__).resolve().parent
SERIAL = os.environ.get('ELVIA_TEST_SERIAL', 'emulator-5558')
PROBE = 'org.elvia.probe'
ADB = ['adb', '-s', SERIAL]

def adb(*args, timeout=45, binary=False):
    return subprocess.check_output([*ADB, *map(str, args)], timeout=timeout, text=not binary)

def wait_ready():
    deadline = time.monotonic() + 550
    while time.monotonic() < deadline:
        try:
            if adb('shell', 'getprop', 'sys.boot_completed', timeout=10).strip() == '1' and adb(
                'shell', 'settings', 'get', 'global', 'device_provisioned', timeout=10
            ).strip() == '1':
                return
        except (subprocess.SubprocessError, OSError):
            pass
        time.sleep(5)
    raise RuntimeError('Android system services did not become ready')

def dump(name):
    for _ in range(4):
        try:
            remote = '/data/local/tmp/elvia-runtime-check.xml'
            adb('shell', 'rm', '-f', remote, timeout=10)
            result = adb('shell', 'uiautomator', 'dump', remote, timeout=35)
            if 'dumped to:' not in result:
                continue
            raw = adb('shell', 'cat', remote, timeout=15)
            start, end = raw.find('<?xml'), raw.rfind('</hierarchy>')
            if start >= 0 and end >= 0:
                xml = raw[start:end + len('</hierarchy>')]
                (OUT / f'{name}.xml').write_text(xml)
                return list(ET.fromstring(xml).iter('node'))
        except (subprocess.SubprocessError, ET.ParseError):
            pass
        time.sleep(3)
    raise RuntimeError(f'UI hierarchy unavailable for {name}')

def find(nodes, predicate):
    return next((n for n in nodes if predicate(n.get('text', '')) and n.get('enabled') == 'true'), None)

def tap(node):
    if node is None:
        raise RuntimeError('Expected UI control not found')
    left, top, right, bottom = map(int, re.findall(r'\d+', node.get('bounds')))
    adb('shell', 'input', 'tap', (left + right) // 2, (top + bottom) // 2)
    time.sleep(2)

def swipe(x, start, end):
    adb('shell', 'input', 'swipe', x, start, x, end, 450)

def start(activity):
    adb('shell', 'am', 'start', '-n', f'{PROBE}/.{activity}')
    time.sleep(5)

def screenshot(name):
    image = adb('exec-out', 'screencap', '-p', binary=True)
    assert image.startswith(b'\x89PNG\r\n\x1a\n')
    (OUT / f'{name}.png').write_bytes(image)

def theme(prefix):
    start('OsdActivity')
    for i in range(23):
        nodes = dump(f'{prefix}-osd-scan')
        edit = find(nodes, lambda t: t == '정차 상태 확인 · 편집 시작')
        if edit is not None:
            tap(edit)
            break
        swipe(620, 686, 180)
    else:
        raise RuntimeError('OSD edit button not found')
    tap(find(dump(f'{prefix}-edit-confirm'), lambda t: t == '정차 확인'))
    nodes = dump(f'{prefix}-edit')
    center = find(nodes, lambda t: t.startswith('테마 센터'))
    if center is None:
        swipe(620, 260, 600)
        center = find(dump(f'{prefix}-edit-return'), lambda t: t.startswith('테마 센터'))
    tap(center)
    nodes = dump(f'{prefix}-theme')
    labels = [node.get('content-desc', '') for node in nodes]
    assert any('주간 테마 예시' in label for label in labels)
    assert any('야간 테마 예시' in label for label in labels)
    screenshot(f'{prefix}-theme')
    print('Day and night theme previews and accessibility descriptions present.', flush=True)

def widget(prefix):
    adb('shell', 'am', 'force-stop', PROBE)
    start('ProbeActivity')
    tap(find(dump(f'{prefix}-home'), lambda t: t == '위젯 편집'))
    tap(find(dump(f'{prefix}-widget-slots'), lambda t: t.startswith('패널 1 ·')))
    for i in range(4):
        item = find(dump(f'{prefix}-widget-slot'), lambda t: t == '외부 앱 위젯 등록·해제')
        if item is not None:
            tap(item)
            break
        swipe(640, 570, 260)
    else:
        raise RuntimeError('External widget editor entry not found')
    tap(find(dump(f'{prefix}-external'), lambda t: t == '위젯 등록 / 교체'))
    provider = find(dump(f'{prefix}-widget-providers'), lambda text: text.startswith('Digital clock · '))
    if provider is None:
        raise RuntimeError('Digital clock widget provider not available')
    provider_package = provider.get('text').rsplit(' · ', 1)[1]
    tap(provider)
    nodes = dump(f'{prefix}-widget-bind')
    confirm = find(nodes, lambda t: t.upper() == 'CREATE')
    if confirm is not None:
        tap(confirm)
        nodes = dump(f'{prefix}-widget-bound')
    for _ in range(4):
        if any(node.get('package') == provider_package for node in nodes):
            break
        nodes = dump(f'{prefix}-widget-bound')
    else:
        raise RuntimeError(f'No RemoteViews from {provider_package} appeared after registration')
    screenshot(f'{prefix}-widget')
    print(f'Widget RemoteViews displayed from {provider_package} after registration.', flush=True)

def invalid(prefix):
    for i in range(18):
        nodes = dump(f'{prefix}-theme-import-scan')
        button = find(nodes, lambda t: t == '공유 코드 가져오기')
        if button is not None:
            tap(button)
            break
        adb('shell', 'input', 'swipe', 640, 600, 640, 160, 180)
    else:
        raise RuntimeError('Theme import button not found')
    nodes = dump(f'{prefix}-theme-import')
    tap(next(n for n in nodes if n.get('class') == 'android.widget.EditText'))
    adb('shell', 'input', 'text', 'ELVIA-INVALID-TEST')
    adb('shell', 'input', 'keyevent', 'KEYCODE_BACK')
    tap(find(dump(f'{prefix}-theme-import-filled'), lambda t: t == '검사'))
    nodes = dump(f'{prefix}-theme-import-invalid')
    assert any(n.get('text') == 'ELVIA-INVALID-TEST' for n in nodes)
    assert any('공유 코드 형식 검사 실패' in n.get('text', '') for n in nodes)
    screenshot(f'{prefix}-theme-import-invalid')
    print('Invalid theme import keeps text and displays a validation error.', flush=True)

if __name__ == '__main__':
    apk, prefix, *cases = sys.argv[1:]
    wait_ready()
    print('Android API', adb('shell', 'getprop', 'ro.build.version.sdk').strip(), flush=True)
    print(adb('install', '-r', apk, timeout=110), flush=True)
    adb('shell', 'input', 'keyevent', 82)
    failed = []
    for case in cases:
        try:
            {'theme': theme, 'widget': widget, 'invalid': invalid}[case](prefix)
        except (RuntimeError, AssertionError, StopIteration, subprocess.SubprocessError) as error:
            failed.append(case)
            print(f'{case}: {type(error).__name__}: {error}', flush=True)
    if failed:
        raise SystemExit('Failed runtime cases: ' + ', '.join(failed))
