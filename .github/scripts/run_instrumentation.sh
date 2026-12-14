#!/usr/bin/env bash
# Only adb and Python: no Gradle, no build or dependency resolution.
set -euo pipefail
apks="${1:?APK directory required}"
results="${2:?result directory required}"
mkdir -p "$results/blocking"
quarantined='me.avinas.tempo.ui.ProfileModalTest#backDismissesOnlyTheTopModal'
smoke='me.avinas.tempo.ui.ProfileModalTest#modalOpensAndClosesWithContentAction'

capture_diagnostics() {
    local destination="$1"
    mkdir -p "$destination"
    timeout 20 adb logcat -d -t 5000 > "$destination/logcat.txt" 2>&1 || true
    timeout 20 adb shell dumpsys window > "$destination/window.txt" 2>&1 || true
    timeout 20 adb exec-out screencap -p > "$destination/screen.png" 2>/dev/null || true
}

diagnostics() {
    local status=$?
    if (( status != 0 )); then
        capture_diagnostics "$results/blocking"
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

# ADB can exit zero on JUnit failure. Check both its exit status and the protocol.
run_suite() {
    local destination="$1" filter="$2" selection="$3" limit="$4"
    shift 4
    local status=0
    mkdir -p "$destination" || return 1
    timeout "$limit" adb shell am instrument -w -r -e "$filter" "$selection" \
        me.avinas.tempo.test/androidx.test.runner.AndroidJUnitRunner \
        > "$destination/instrumentation.txt" 2>&1 || status=$?
    python3 .github/scripts/instrumentation_report.py \
        "$destination/instrumentation.txt" "$destination/TEST-instrumentation.xml" "$status" "$@"
}

# Issue #159: exclude precisely the proven flaky method, not its entire test class.
run_suite "$results/blocking" notClass "$quarantined" 20m --require "$smoke" --exclude "$quarantined"

# Keep the exact flaky method executing, with independent nonblocking evidence.
# Never downgrade any failure from the blocking suite above.
if ! run_suite "$results/quarantine" class "$quarantined" 2m --require "$quarantined" --only "$quarantined"; then
    capture_diagnostics "$results/quarantine"
    echo "::warning::Quarantined ProfileModalTest failed; inspect diagnostics and issue #159."
else
    echo "Quarantined ProfileModalTest passed; quarantine remains until issue #159 is resolved."
fi
