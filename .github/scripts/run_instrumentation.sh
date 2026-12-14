#!/usr/bin/env bash
# Only adb and Python: no Gradle, no build or dependency resolution.
set -euo pipefail
apks="${1:?APK directory required}"
results="${2:?result directory required}"
mkdir -p "$results"

diagnostics() {
    local status=$?
    if (( status != 0 )); then
        # Capture while the emulator runner still owns the device.
        timeout 20 adb logcat -d -t 5000 > "$results/logcat.txt" 2>&1 || true
        timeout 20 adb shell dumpsys window > "$results/window.txt" 2>&1 || true
        timeout 20 adb exec-out screencap -p > "$results/screen.png" 2>/dev/null || true
    fi
    exit "$status"
}
trap diagnostics EXIT

timeout 90 adb wait-for-device
booted=false
for (( attempt=0; attempt<60; attempt++ )); do
    if [[ "$(timeout 5 adb shell getprop sys.boot_completed | tr -d '\r')" == 1 ]]; then
        booted=true
        break
    fi
    sleep 2
done
if [[ "$booted" != true ]]; then
    echo "Emulator did not finish booting." >&2
    exit 1
fi
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard
for setting in window_animation_scale transition_animation_scale animator_duration_scale; do
    adb shell settings put global "$setting" 0
done

adb install -r "$apks/app.apk"
adb install -r -t "$apks/tests.apk"
adb shell pm list instrumentation | tr -d '\r' | grep -Fx \
    'instrumentation:me.avinas.tempo.test/androidx.test.runner.AndroidJUnitRunner (target=me.avinas.tempo)'

# ADB may exit zero even when JUnit fails. Parse the protocol as well.
set +e
timeout 20m adb shell am instrument -w -r \
    me.avinas.tempo.test/androidx.test.runner.AndroidJUnitRunner \
    > "$results/instrumentation.txt" 2>&1
status=$?
set -e
python3 .github/scripts/instrumentation_report.py \
    "$results/instrumentation.txt" "$results/TEST-instrumentation.xml" "$status"
