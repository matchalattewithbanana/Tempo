# Verified ART profile provenance

The first generated profiles were captured using the disposable API 35 fixture in
[CI run 49134939442](https://github.com/matchalattewithbanana/Tempo/actions/runs/49134939442),
head `8508d9ec5a0ca49bdcf011882d999c1317474f30`. The entire capture CI passed.
Artifact ID: `16685527129`.

| File | Rules | Bytes | SHA-256 |
| --- | ---: | ---: | --- |
| baseline-prof.txt | 33146 | 3536194 | `0d774d893e44efba298b8b0b07a17aa9acb36e703a446a526d6c8639367cfccb` |
| startup-prof.txt | 27166 | 2771829 | `c5f5eb9d9d32df54580c8633e5d7462d46706b5a4efe910924a3b747ef49acf9` |

Both files contain Tempo-specific entries and no duplicate lines. Retain the
unmodified artifact bytes; the profile compiler and shrinker handle release
mapping. Profile capture proves generation, not speedup or successful packaging
in a signed release. Physical-device macrobenchmark results and release APK
profile verification remain separate acceptance steps.

Artifact import succeeded in [run 49137238613](https://github.com/matchalattewithbanana/Tempo/actions/runs/49137238613).
Commit `1c397ee69463e50090df66e0dae2a3694d2b7971` retains the exact Git blobs:

- Baseline: `708d30c6cc7468cd2ffed19f7c13479de2817277`
- Startup: `9c41537211cd7218e15d07cefb115ccf1f4ae45a`

The temporary artifact-import workflow removed itself in that commit. Run normal
PR CI on the retained profiles before merging.

A subsequent real fixture/profile capture passed in [run 49141532518](https://github.com/matchalattewithbanana/Tempo/actions/runs/49141532518). The normal build job in that run failed independently during dependency resolution. Actual Spotless formatting was applied and checked in [run 49166613794](https://github.com/matchalattewithbanana/Tempo/actions/runs/49166613794), producing commit `f3601c6685a5db8e50e958e42d39f308711bf5b8`. The retained profile blobs have not been regenerated or replaced by this formatting change. Combined CI remains required.

## 17 December 2026 refresh

Captured after the P1 migration in [CI run 50021292045](https://github.com/matchalattewithbanana/Tempo/actions/runs/50021292045),
head `0813475373fd33d8991c353a9901b5502712cb04`, artifact `17103120329`.
Full CI and CodeQL passed. The downloaded ZIP SHA-256 is
`5c599b2a7389e66783e1f9c195bea57eab7b0c76cd02f08f2e10a2734e6ad600`.

| File | Rules | Bytes | SHA-256 |
| --- | ---: | ---: | --- |
| baseline-prof.txt | 32515 | 3489250 | `87fd676cdfef55d0569e4abd3a22621d39e9f776dc59143c8de9a44640ee5702` |
| startup-prof.txt | 27208 | 2775802 | `3364b72ff6afffd505fea68cf24a17702749468e105b4dd1fd3c632fc2122773` |

Both files contain Tempo-specific entries and no duplicate lines. Exact Git blob IDs:
`2e224e92d2925547adf7760d206837c29a84d77d` and
`91201a1286d023a843fb25d5b17da3cbfb1c1951`, respectively.
Capture predates the independent widget optimization merge. Physical-device
speedup and signed-release packaging remain unverified.
