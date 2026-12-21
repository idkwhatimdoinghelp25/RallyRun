"""Capture evidence on a stalled test in the disposable Android CI emulator.

Does not stop, skip, retry or change any test. Never runs against a user's phone.
"""
from pathlib import Path
import re
import subprocess
import time

root = Path('device-test-diagnostics')
progress = root / 'logcat.txt'
last_marker = ''
last_change = time.monotonic()
captured = set()

def capture(name, args, binary=False):
    try:
        result = subprocess.run(args, stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=20)
        (root / name).write_bytes(result.stdout)
        (root / (name + '.stderr.txt')).write_bytes(result.stderr)
        print(f'Diagnostic {name}: exit={result.returncode}', flush=True)
        return result.stdout
    except subprocess.TimeoutExpired as error:
        (root / name).write_bytes(error.stdout or b'')
        print(f'Diagnostic {name}: timed out; retained partial output', flush=True)
        return b''

while True:
    time.sleep(15)
    text = progress.read_text(errors='replace') if progress.exists() else ''
    markers = [line for line in text.splitlines() if 'TestRunner:' in line]
    marker = markers[-1] if markers else ''
    if marker != last_marker:
        last_marker = marker
        last_change = time.monotonic()
    silence = int(time.monotonic() - last_change)
    print(f'Android test watchdog: {silence}s since last test-progress event; '
          + (marker[-220:] if marker else 'waiting for first test event'), flush=True)
    if silence < 90 or marker in captured:
        continue
    captured.add(marker)
    stamp = str(int(time.time()))
    print('No test-progress event for 90s: collecting emulator/app evidence; tests remain running.', flush=True)
    raw_pid = capture(f'{stamp}-app-pid.txt', ['adb', 'shell', 'pidof', 'com.krabz.rallyrun.next'])
    pids = raw_pid.decode(errors='replace').strip().split()
    if len(pids) == 1 and re.fullmatch(r'[0-9]+', pids[0]):
        # ART handles SIGQUIT as a diagnostic thread dump, not an app restart.
        capture(f'{stamp}-java-thread-dump-request.txt', ['adb', 'shell', 'kill', '-3', pids[0]])
        capture(f'{stamp}-native-thread-stacks.txt', ['adb', 'shell', 'debuggerd', '-b', pids[0]])
    capture(f'{stamp}-activity.txt', ['adb', 'shell', 'dumpsys', 'activity', 'activities'])
    capture(f'{stamp}-memory.txt', ['adb', 'shell', 'dumpsys', 'meminfo', 'com.krabz.rallyrun.next'])
    capture(f'{stamp}-windows.txt', ['adb', 'shell', 'dumpsys', 'window', 'windows'])
    capture(f'{stamp}-screen.png', ['adb', 'exec-out', 'screencap', '-p'], binary=True)
    capture(f'{stamp}-full-logcat.txt', ['adb', 'logcat', '-d', '-v', 'threadtime'])