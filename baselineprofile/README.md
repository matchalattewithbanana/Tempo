# Tempo performance harness

This test-only module captures real ART Baseline and Startup Profiles and compares cold startup and History/Stats scroll frame timings with and without the profile. It does not run on ordinary release assembly.

## Device preparation

Use a dedicated Android 13+ test device or emulator for capture, and a physical device for representative timings. Use a synthetic listening database and test signing for instrumentation.

On a fresh emulator, prepare the synthetic fixture with:

```sh
./gradlew :app:connectedDebugAndroidTest \
  '-Pandroid.testInstrumentationRunnerArguments.class=me.avinas.tempo.performance.BenchmarkFixtureTest#prepareFreshEmulatorAndVerifyPrimaryDestinations' \
  -Pandroid.testInstrumentationRunnerArguments.prepareTempoBenchmarkFixture=yes
```

The fixture inserts 60 tracks, 12 albums, 6 artists, and 672 plays across 14 days, with recent plays in the default Stats window. It prepares onboarding and coach-mark preferences and checks that Home, History and Stats open and that History and Stats render fixture tracks. Preparation requires a fresh emulator installation with an empty library. CI compiles the profile and benchmark harness and runs this smoke test when the harness or fixture changes. The fixture also has database regressions in the ordinary emulator suites.

## Explicit commands

Inspect tasks first with `./gradlew :baselineprofile:tasks --all`. Generate using `./gradlew :app:generateBaselineProfile` on the prepared device. The capture variant must preserve the fixture when it is installed. The primary navigation selectors work across locales and navigation styles, and a missing destination fails the test. Review and commit the generated text files in `app/src/main/generated/baselineProfiles/` (baseline-prof.txt and startup-prof.txt).

Run the benchmark variant on the same physical device, e.g. `./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=me.avinas.tempo.baselineprofile.TempoBenchmarks`. Confirm exact task names from the task listing. Run before/after on the same fixture, OS, thermal conditions and build type. Preserve benchmark JSON and Perfetto traces. Verify the release APK contains assets/dexopt/baseline.prof and baseline.profm. Sideload installation and actual ART compilation still need verification.

Current coverage: cold launch and primary Home/History/Stats navigation and scrolling. Song/Album/Artist detail routes require stable selectors and deterministic seeded records; they are not covered yet. No measured performance claims until a real run. AGP compatibility and module compilation must be validated before release.
