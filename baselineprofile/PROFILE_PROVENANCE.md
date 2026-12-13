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
