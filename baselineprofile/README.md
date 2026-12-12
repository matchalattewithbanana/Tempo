# Tempo performance harness

This test-only module captures real ART Baseline and Startup Profiles and compares cold startup and History/Stats scroll frame timings with and without the profile. It does not run on ordinary release assembly.

## Device preparation

Use a dedicated Android 13+ test device or emulator for capture, and a physical device for representative timings. Never use a personal listening database or production signing key: instrumentation installs test variants and may replace the app. Complete onboarding, dismiss coach marks and other overlays, and seed a reproducible nonempty listening history in the target test variant. The primary navigation selectors are independent of locale and navigation style. A missing destination fails the test rather than silently profiling onboarding.

## Explicit commands

Inspect tasks first with `./gradlew :baselineprofile:tasks --all`. Generate using `./gradlew :app:generateBaselineProfile` with the prepared device connected. If the test variant is not already prepared, the first run may fail at the onboarding guard; prepare that installed variant and rerun. Review and commit the generated text files in `app/src/main/generated/baselineProfiles/` (baseline-prof.txt and startup-prof.txt). Do not hand-write placeholder rules.

Run the benchmark variant on the same physical device, e.g. `./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=me.avinas.tempo.baselineprofile.TempoBenchmarks`. Confirm exact task names from the task listing. Run before/after on the same fixture, OS, thermal conditions and build type. Preserve benchmark JSON and Perfetto traces. Verify the release APK contains assets/dexopt/baseline.prof and baseline.profm. Sideload installation and actual ART compilation still need verification.

Current coverage: cold launch and primary Home/History/Stats navigation and scrolling. Song/Album/Artist detail routes require stable selectors and deterministic seeded records; they are not covered yet. No measured performance claims until a real run. AGP compatibility and module compilation must be validated before release.
