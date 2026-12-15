#!/usr/bin/env bash
# Fail closed and retain evidence if instrumentation stalls before its first result.
set -uo pipefail
mkdir -p device-test-diagnostics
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
trap 'kill "$tail_pid" 2>/dev/null || true; cleanup' EXIT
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