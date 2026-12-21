#!/usr/bin/env bash
# Fail closed and retain evidence if instrumentation stalls before its first result.
set -uo pipefail
mkdir -p device-test-diagnostics
# Install only on this disposable CI emulator and answer runtime GPS permissions
# before ActivityScenario waits for the map activity to become idle/resumed.
adb install -r -t app/build/outputs/apk/debug/app-debug.apk || exit 1
adb shell pm grant com.krabz.rallyrun.next android.permission.ACCESS_COARSE_LOCATION || exit 1
adb shell pm grant com.krabz.rallyrun.next android.permission.ACCESS_FINE_LOCATION || exit 1
adb logcat -c
adb logcat -v threadtime TestRunner:I AndroidJUnitRunner:I AndroidRuntime:E ActivityManager:W '*:S' \
  > device-test-diagnostics/logcat.txt 2>&1 &
log_pid=$!
cleanup() {
  kill "$log_pid" 2>/dev/null || true
  wait "$log_pid" 2>/dev/null || true
}
trap cleanup EXIT
# Report test starts while Gradle is waiting, not just once a test finishes.
tail -n +1 -F device-test-diagnostics/logcat.txt &
tail_pid=$!
python3 .github/scripts/watch_device_tests.py &
watchdog_pid=$!
trap 'kill "$watchdog_pid" "$tail_pid" 2>/dev/null || true; wait "$watchdog_pid" 2>/dev/null || true; cleanup' EXIT
timeout --signal=TERM --kill-after=20s 8m \
  gradle :app:connectedDebugAndroidTest \
    -Pandroid.testInstrumentationRunnerArguments.timeout_msec=60000 \
    --no-daemon --console=plain --stacktrace \
  2>&1 | tee device-test-diagnostics/gradle.txt
result=${PIPESTATUS[0]}
echo "Android test command exit code: $result"
if [ "$result" -ne 0 ]; then
  echo '::error title=Android device tests stopped::Tests failed or exceeded the eight-minute limit. This build will not be published. See device-test-diagnostics.'
  timeout 15s adb shell dumpsys activity lastanr > device-test-diagnostics/last-anr.txt 2>&1 || true
  timeout 15s adb shell dumpsys window windows > device-test-diagnostics/windows.txt 2>&1 || true
  tail -n 160 device-test-diagnostics/logcat.txt
fi
exit "$result"