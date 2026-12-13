#!/usr/bin/env bash
# Run from the project root with only a fresh, disposable emulator connected.
set -euo pipefail

app=me.avinas.tempo
fixture="$app.performance.BenchmarkFixtureTest#prepareFreshEmulatorAndVerifyPrimaryDestinations"

if [[ $(adb shell getprop ro.kernel.qemu | tr -d '\r') != 1 ]]; then
    echo 'Baseline Profile capture requires a disposable emulator.' >&2
    exit 1
fi
if [[ -n $(adb shell pm list packages --user 0 "$app" | tr -d '\r') ]]; then
    echo 'Use a fresh emulator with no Tempo installation.' >&2
    exit 1
fi

diagnostics=baselineprofile/build/capture-diagnostics
mkdir -p "$diagnostics"
capture_failure() {
    local status=$?
    if (( status != 0 )); then
        adb shell dumpsys activity activities > "$diagnostics/activities.txt" || true
        adb exec-out screencap -p > "$diagnostics/screen.png" || true
        adb logcat -d -t 1000 > "$diagnostics/logcat.txt" || true
    fi
}
trap capture_failure EXIT

# Cold CI builds can outlast the emulator's configured screen timeout.
adb shell svc power stayon true
bash ./gradlew :app:assembleDebug :app:assembleDebugAndroidTest --stacktrace
adb install app/build/outputs/apk/debug/app-debug.apk
adb install app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard

# Install explicitly so the instrumentation harness leaves the seeded app installed.
result=$(adb shell am instrument -w -r -e class "$fixture" \
    -e prepareTempoBenchmarkFixture yes \
    "$app.test/androidx.test.runner.AndroidJUnitRunner" | tr -d '\r')
printf '%s\n' "$result"
if [[ $result != *'OK (1 test)'* || $result == *'INSTRUMENTATION_STATUS_CODE: -3'* ]]; then
    echo 'Benchmark fixture preparation failed or was skipped.' >&2
    exit 1
fi
adb shell run-as "$app" test -s databases/tempo.db

# The generator verifies that the fixture is visible after the profiling APK is installed.
bash ./gradlew :app:generateBaselineProfile -Ptempo.captureBaselineProfile=true \
    -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=BaselineProfile \
    --stacktrace --no-configuration-cache
for profile in baseline-prof.txt startup-prof.txt; do
    file="app/src/main/generated/baselineProfiles/$profile"
    test -s "$file"
    grep -Fq 'Lme/avinas/tempo/' "$file"
done
