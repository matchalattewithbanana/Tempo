# Tempo performance harness

This test-only module captures real ART Baseline and Startup Profiles and compares cold startup and History/Stats scroll frame timings with and without the profile. It does not run on ordinary release assembly.

## Device preparation

Use a dedicated Android 13+ test device or emulator for capture, and a physical device for representative timings. Use a synthetic listening database and test signing for instrumentation.

On a fresh API 35 emulator, prepare the fixture and capture both profiles in one session:

```sh
bash baselineprofile/capture.sh
```

The fixture inserts 60 tracks, 12 albums, 6 artists, and 672 plays across 14 days, with recent plays in the default Stats window. It checks that Home, History and Stats open and that History and Stats render fixture tracks. The profiling tests check the fixture again after installing the profiling build. CI runs the capture when the harness or fixture changes and retains the two generated text profiles. The fixture also has database regressions in the ordinary emulator suites.

## On-demand CI capture

Open **Actions → CI → Run workflow**, choose the intended branch, and enable
`capture-baseline-profile`. The job uses the same disposable API 35 emulator,
verified synthetic fixture and capture script as scheduled and harness-change
runs. Ordinary manual validation does not request capture by default.
Both output profiles must be fresh, nonempty and contain Tempo-specific rules;
download the `tempo-art-baseline-profiles` artifact and verify provenance before
replacing any checked-in profiles. A failed manual capture is a failed CI job.
No release or publishing workflow is invoked.

## Explicit commands

Inspect tasks first with `./gradlew :baselineprofile:tasks --all`. Generate using `./gradlew :app:generateBaselineProfile -Ptempo.captureBaselineProfile=true` on the prepared emulator. The opt-in property gives `nonMinifiedRelease` the debug fixture's signing configuration so the app can be upgraded in place. The primary navigation selectors work across locales and navigation styles, and a missing destination fails the test. Review and commit the generated text files in `app/src/main/generated/baselineProfiles/` (baseline-prof.txt and startup-prof.txt).

Run the benchmark variant on the same physical device, e.g. `./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=me.avinas.tempo.baselineprofile.TempoBenchmarks`. Confirm exact task names from the task listing. Run before/after on the same fixture, OS, thermal conditions and build type. Preserve benchmark JSON and Perfetto traces. Verify the release APK contains assets/dexopt/baseline.prof and baseline.profm. Sideload installation and actual ART compilation still need verification.

Current coverage: cold launch and primary Home/History/Stats navigation and scrolling. Song/Album/Artist detail routes require stable selectors and deterministic seeded records; they are not covered yet. Use physical-device benchmark results to quantify any performance improvement.
