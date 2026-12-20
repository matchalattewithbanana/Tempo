# Tempo recovery ledger

Statuses record evidence, not release acceptance: **IMPLEMENTED**, **STATICALLY REVIEWED**, **COMPILED**, **TESTED**, **DEVICE VERIFIED**, **MERGED**, **SUPERSEDED**, **BLOCKED**, **PENDING**. Missing, skipped, cancelled and failed checks are not passes.

## Current checkpoint — 2026-12-20

### Phase 0 — remote branch review

At `main` commit `2d286d76`, automatic head deletion was enabled and there were no open PRs. The review covered all 45 other branches. Five tips were saved locally under `archive/2026-12-20/<branch>`, verified by full commit ID and deleted remotely in one atomic push with an exact lease per ref. The before/after comparison showed 46 → 41 remote heads including main, with all other tips unchanged. This count precedes the ledger PR.

| Removed branch | Archived commit | Evidence |
| --- | --- | --- |
| `adopt/designsystem-appearance` | `69b02a813626fc862a27359be91956507ebc6c42` | Superseded by #183, which explicitly recovered #172. |
| `prepare/appearance-format-recovery` | `09859e7e3d45a44a0967ed05e766134f5c559ad6` | Superseded by #183. Both files in the formatter commit match the merged versions. |
| `adopt/designsystem-history` | `8b88472062e50781e2e1859c5e0d9f88cdc2ed66` | Superseded by #182, which explicitly recovered #177. |
| `beta/appearance-2026-11-17` | `53b19094574bb0ba411a2e6508c8add292553865` | Merged #3. The one-shot workflow is absent on main. |
| `ci/repository-routing` | `47aee336b3fb05c0d257ec8f8f59afd63fc26edc` | The only changed file, settings.gradle.kts, matches #163 and main. |

The other 40 branches were retained because full integration or supersession was unproven. For example, #185 explicitly recovered only part of #184. A closed PR alone did not qualify a branch for deletion. The earlier rounds below account for 110 more removals. #223 was closed as superseded by #224 and #228 delivered the debt allowlists and metrics.

### Phase 1 — whole-tree formatting

[#245](https://github.com/matchalattewithbanana/Tempo/pull/245) **MERGED** at `2d286d76`. Head `8e4c143a` was **COMPILED** and **TESTED** in CI, including API 35 emulator tests. The CI gate and CodeQL passed. The profile capture and dependency candidate jobs were skipped. No physical-device verification is claimed.

Full-tree Spotless enforcement replaced the ratchet. The formatting commit `13a2b846` is in the blame ignore list and main history. The draft formatter was retired and baseline pruning remains enabled.

## Previous checkpoint — 2026-12-19

| Work | Disposition and evidence |
| --- | --- |
| Performance integration [#224](https://github.com/matchalattewithbanana/Tempo/pull/224) | **MERGED** at `73221644`. [Post-merge CI](https://github.com/matchalattewithbanana/Tempo/actions/runs/50447884882) passed after a targeted API 26 retry; the initial API 26 job stopped before instrumentation (`adb` exit 137). The retry reported 186 tests, no failures or errors, and three skipped. API 35 and the CI gate passed. This is emulator evidence, not physical-device validation. |
| CI gate hardening [#225](https://github.com/matchalattewithbanana/Tempo/pull/225) | **MERGED** at `089dfa31`. The Profile modal quarantine [#159](https://github.com/matchalattewithbanana/Tempo/issues/159) remains separate. |
| History archive refresh [#223](https://github.com/matchalattewithbanana/Tempo/pull/223) | **SUPERSEDED**, closed without merging. The History refresh and retry behavior and regression coverage landed via #224. The divergent branch was retained. |
| Architecture baseline maintenance [#226](https://github.com/matchalattewithbanana/Tempo/pull/226), [#227](https://github.com/matchalattewithbanana/Tempo/pull/227) | **MERGED** at `b23bd634` and `156e2e22` after green PR CI. The review-patch workflow was [verified live](https://github.com/matchalattewithbanana/Tempo/actions/runs/50450658417). Compaction removed 161 allowances (718 → 557), with no additions or increases. |
| Remote branch cleanup | Automatic deletion of merged PR heads is enabled. The 14 refs listed under **Consolidated branch ancestry** below were removed only after verifying their live tips matched the fetched tips, were reachable from `main` at `73221644`, and were not used by any open PR. [Cleanup record](https://github.com/matchalattewithbanana/Tempo/pull/224#issuecomment-7862514678). Local branches and commit history were preserved; broader cleanup is still pending. |

### Verified branch cleanup and formatting checkpoint

- Automatic deletion of merged PR heads was verified enabled. The live PR inventory had no open PRs after #230 merged. The live branch count went from 142 to 46 after deleting the 96 exact tips listed below, excluding this ledger PR’s temporary branch.
- “Ancestor” means the recorded tip was reachable from main at `6e5b72b67a55913001e1507bf9e891604d50c3be`. A merged PR also qualified when its exact head matched the live branch tip and its merge commit was reachable from that main commit. The ledger records #223 as superseded by #224. The 41 divergent tips were preserved locally as `archive/2026-12-19/<branch>` before remote deletion. The remaining names still need review where disposition is unproven.
- The debt allowlists and adoption metrics landed in [#228](https://github.com/matchalattewithbanana/Tempo/pull/228). The first mechanical format batch [#230](https://github.com/matchalattewithbanana/Tempo/pull/230) is **MERGED** at `6e5b72b6`, with the ignored formatting commit `5ba9eaf3` preserved in history. The exact PR head `b38d4802` is **COMPILED** and **TESTED** by [CI 50463325913](https://github.com/matchalattewithbanana/Tempo/actions/runs/50463325913), including API 35 emulator tests. [CodeQL](https://github.com/matchalattewithbanana/Tempo/actions/runs/50463325858) passed on that head. Physical-device validation and full-tree formatting remain outstanding.

<details>
<summary>Deleted remote heads and their last verified tips</summary>

| Branch | Tip | Evidence |
| --- | --- | --- |
| `adopt/designsystem-appearance-v2` | `dcd41cf0e480fc487c79a1cc37d04d78bfedb5b6` | [Merged #183](https://github.com/matchalattewithbanana/Tempo/pull/183) |
| `adopt/designsystem-home` | `66a46770b476b19e23031fad63474d0d1085a554` | [Merged #174](https://github.com/matchalattewithbanana/Tempo/pull/174) |
| `adopt/shapes-artist-dialogs` | `e08b63af29a30c50a97bc8bc3cad5cbb364c3611` | [Merged #196](https://github.com/matchalattewithbanana/Tempo/pull/196) |
| `adopt/shapes-audio-features` | `abddecceb70da7e45444ea0e5f8ea98074371820` | [Merged #193](https://github.com/matchalattewithbanana/Tempo/pull/193) |
| `adopt/shapes-components` | `fe8044790b7bcf74af76ef3b1e9c689d44351a1c` | Ancestor |
| `adopt/shapes-desktop-controls` | `a097ab194b781561f6e62d3657bf1b4b36739843` | [Merged #199](https://github.com/matchalattewithbanana/Tempo/pull/199) |
| `adopt/shapes-details-profile` | `a0d50739b3c33eecc5d145a4ab8c6f7f6326ef9e` | Ancestor |
| `adopt/shapes-details-profile-followup` | `10478f072063b78992a761713b50657d5106c4bd` | Ancestor |
| `adopt/shapes-exact-artwork` | `2345c8fa1ec7708c1cca2a3ab8df66266ecba7ca` | [Merged #189](https://github.com/matchalattewithbanana/Tempo/pull/189) |
| `adopt/shapes-feature-packages` | `c00046b41ee0874f1dcce85ca4caea8b8ebed25a` | Ancestor |
| `adopt/shapes-home-stats-settings` | `29f332d5122fcf952c7264b77053299f61a943a9` | Ancestor |
| `adopt/shapes-lastfm` | `a6d971d2829729573855359d824c3cd8c84fb96d` | [Merged #192](https://github.com/matchalattewithbanana/Tempo/pull/192) |
| `adopt/shapes-lastfm-completion` | `e1bcc6804d38abe949319ca185ad44bd513de5fe` | [Merged #197](https://github.com/matchalattewithbanana/Tempo/pull/197) |
| `adopt/shapes-share-pills` | `63511462b79e81ca1acf2d2a88b039c584300a6c` | [Merged #194](https://github.com/matchalattewithbanana/Tempo/pull/194) |
| `adopt/shapes-spotify-rating` | `1149fa27978db086d06ca00491dcb81a8b478ce7` | [Merged #200](https://github.com/matchalattewithbanana/Tempo/pull/200) |
| `adopt/shapes-spotlight` | `79db464582f7184035ba74dde6f3a5781edad5be` | Ancestor |
| `adopt/shapes-supported-apps` | `de3fb24d35bc6a8a59ded80a55f384b36847fd3b` | [Merged #195](https://github.com/matchalattewithbanana/Tempo/pull/195) |
| `adopt/stats-share-tokens` | `301d33be76b802bc57ed69ba3740b10f1469da1e` | [Merged #185](https://github.com/matchalattewithbanana/Tempo/pull/185) |
| `ci/artifact-only-instrumentation` | `45d7395afdc7a5bb8e307217883e1ddbbd7c5ca4` | [Merged #160](https://github.com/matchalattewithbanana/Tempo/pull/160) |
| `ci/clean-avd-snapshot-main` | `016c8099437e43f551fe1d8739a143e9a8906d1a` | [Merged #165](https://github.com/matchalattewithbanana/Tempo/pull/165) |
| `ci/gitleaks-historical-uuid-fixture` | `a751ab4704fc3da0588d13a25b9cbbd838a9339d` | [Merged #168](https://github.com/matchalattewithbanana/Tempo/pull/168) |
| `ci/main-cache-warming` | `5816e73f93f7316b13c0e32122d4e9ddedd69820` | [Merged #161](https://github.com/matchalattewithbanana/Tempo/pull/161) |
| `ci/merge-queue-gate` | `8227037772dd819b5e5f844dd6d31ca6d17195f1` | [Merged #170](https://github.com/matchalattewithbanana/Tempo/pull/170) |
| `ci/on-demand-baseline-capture` | `0813475373fd33d8991c353a9901b5502712cb04` | Ancestor |
| `ci/repository-routing-main` | `794a3def0b165b0f75241216a12e6d1f41555791` | [Merged #163](https://github.com/matchalattewithbanana/Tempo/pull/163) |
| `ci/safe-repository-telemetry` | `0a1cedd82c21f179326c9b68645270985ab6b147` | [Merged #167](https://github.com/matchalattewithbanana/Tempo/pull/167) |
| `ci/sbom-path-selection-main` | `9a074a8893504db3e1ab9f10892c7400849b83ce` | [Merged #164](https://github.com/matchalattewithbanana/Tempo/pull/164) |
| `ci/stable-required-gate` | `f9e6672c114c28c0db335e5e53c56ea6b637dbe7` | [Merged #166](https://github.com/matchalattewithbanana/Tempo/pull/166) |
| `design/tempo-inputs-and-modals` | `4e9430b8c7cad1aa2c2e32810af2d54c19b782df` | Ancestor |
| `design/tempo-interactive-controls` | `51595658e917f68e2767a255182e05204531e376` | Ancestor |
| `design/tempo-system-foundation` | `178318a3772198ff8867d63f1d359478d17964cd` | Ancestor |
| `docs/architecture-release-runbook` | `cb074e31e2065ca67c7792a871db51cbc1c18d55` | Ancestor |
| `docs/p0-guardrail-audit` | `a3519222f6e17b40276f3350a10a4023f3a11138` | Ancestor |
| `docs/roborazzi-reference-inventory` | `a55f1c4586ba911080488da6609113fee8dd57ea` | [Merged #148](https://github.com/matchalattewithbanana/Tempo/pull/148) |
| `feat/now-playing-artwork-performance-2026-11-17` | `ae90bec31ad184b7b7bbb958f78b6a3fd16d2d1c` | Ancestor |
| `feature/manual-track-artist-metadata` | `478449a683ee4b100963e4bc52e2b1950190cad4` | Ancestor |
| `feature/persistent-album-aliases` | `8ecb89d95cf73cb18c5a944aba22f786492c72b7` | Ancestor |
| `fix/accessibility-controls` | `7eb105b4de6f773bfb63416e34c2db894635e55d` | Ancestor |
| `fix/album-poster-responsiveness` | `b66c36c96df8fac98a58b3d1cb7efa6a052a7408` | Ancestor |
| `fix/background-tracking-reliability-2026-11-16` | `152b887d40a630adc89e04efb798bc7ea5d82846` | Ancestor |
| `fix/lint-empty-icon-modifier` | `870a051b87fa6bb1da531c73dfd034717517f150` | Ancestor |
| `fix/localization-resource-labels` | `cf8e7c616ac71af6fe226acfab14b39294c46a1d` | Ancestor |
| `fix/localized-time-labels` | `2bd795e3bd43e510a6d4e2c5a4de32b7d870248a` | Ancestor |
| `fix/persistent-observation-reconciliation` | `76fc1681205c400554c3f5185d4f8a334d7a8b61` | Ancestor |
| `fix/power-aware-tracking` | `0623e8392513ee002335808c392821a2088a1ad7` | Ancestor |
| `fix/restore-theme-consistency` | `ea7b763e3fab2e549bbaa66ec6d7eb3c263e02bc` | Ancestor |
| `fix/shape-codemod-geometry` | `fb5401f6769826845932d9860c9eff7eba40bc24` | Ancestor |
| `fix/spotlight-reminder-contrast` | `1986823b1ae1746cd0e33d194cca2ad1185531d0` | Ancestor |
| `fix/stable-debt-metrics` | `0fc26cd7a8b22b49edd3cfb62989f785cf50a16f` | Ancestor |
| `infra/one-way-architecture-ratchet` | `d061d0065720a77b7ef9511804dadc5a651d3424` | Ancestor |
| `integration/performance-stabilization` | `c7df1ba693d1dae3fde9f86ec4d3fd4cb2290e58` | Ancestor |
| `matchalattewithbanana-patch-1` | `bf553ee06bd0a98c6753c43965f93129b4788930` | [Merged #186](https://github.com/matchalattewithbanana/Tempo/pull/186) |
| `matchalattewithbanana-patch-2` | `a91951870f97fb1144cd804ff56568addccb686b` | [Merged #191](https://github.com/matchalattewithbanana/Tempo/pull/191) |
| `perf/baseline-profile-capture` | `59e838d4968aeccd0f1a260b41118cacef0df3d8` | Ancestor |
| `perf/benchmark-fixture` | `6a45552f25d59c9bf33da3d63eaabe83281fb0a7` | Ancestor |
| `perf/history-archive-refresh` | `50b099c3ac7903be2273b1428d95f2e522ac0ea6` | [#223](https://github.com/matchalattewithbanana/Tempo/pull/223) superseded by #224 |
| `perf/widget-render-state` | `e232d1f1871796fe21af17cab1dca5aa9f77550b` | Ancestor |
| `prepare/design-metrics` | `12ac785522f17b02b748b03027f0cbdf2c0b3530` | [Merged #187](https://github.com/matchalattewithbanana/Tempo/pull/187) |
| `prepare/design-shapes` | `345ecd51999857f966bef0b946a2808d2a1face6` | [Merged #188](https://github.com/matchalattewithbanana/Tempo/pull/188) |
| `prepare/history-format-recovery` | `dc7be38f3ae433f1203abff8cf3352d030333ab5` | [Merged #182](https://github.com/matchalattewithbanana/Tempo/pull/182) |
| `quality/android-resolution-retry` | `42356ae3133f4f411a50a91cbbb2c36030db8e0d` | [Merged #154](https://github.com/matchalattewithbanana/Tempo/pull/154) |
| `quality/architecture-tests` | `777ed08b3cf501f8f56a1e75ed4d9bea035be5e8` | Ancestor |
| `quality/ci-gate-fail-closed` | `26e64e95f2b43125bbdc2f48e57e343ef28353b9` | Ancestor |
| `quality/control-layout-bounds` | `733e27d882855c42c5149fd46f6b646a76c14199` | [Merged #145](https://github.com/matchalattewithbanana/Tempo/pull/145) |
| `quality/custom-ui-lint` | `d53b9cd9e7d0ac4f41842affe09bfcc1635d041a` | Ancestor |
| `quality/debug-diagnostics` | `ed34c9576e4f0a11657c3718afd09ba5e583e4d5` | Ancestor |
| `quality/dependabot` | `2361dbaa8cea061e68fafed08ae0b99d36892c30` | Ancestor |
| `quality/dependency-candidate-audit` | `b530a3d110332fe3b662df77c3b3ab77acb59020` | Ancestor |
| `quality/dependency-task-checksum-review` | `ca88952cdf749e6a211e827475fd1512711b9853` | [Merged #151](https://github.com/matchalattewithbanana/Tempo/pull/151) |
| `quality/dependency-verification-bootstrap` | `56179d9618c1da6719bfa94f5633e983ee9f0411` | Ancestor |
| `quality/design-system-architecture-checks` | `49567f6f1332b6c9ca97347547653a12a343798a` | [Merged #149](https://github.com/matchalattewithbanana/Tempo/pull/149) |
| `quality/design-system-compose-stability` | `72523c60674e1e40964548a030a3a38d90c108a4` | [Merged #147](https://github.com/matchalattewithbanana/Tempo/pull/147) |
| `quality/empty-lint-baseline` | `05744cd47fdfda7cdc54697355e35344cd42afa4` | Ancestor |
| `quality/installed-jdk-ci` | `a5b3eeca71f5247f890743824d98f1937a08acfc` | Ancestor |
| `quality/kotlin-checks` | `7347f8042883b8c8caef905f658a8424311e6468` | Ancestor |
| `quality/lint-baseline-ratchet` | `61283a466372c03de24a91d127bf9f8437e9dfeb` | Ancestor |
| `quality/repository-hygiene` | `acf67a928cc3b32b92b71eb833c31472f5c09103` | Ancestor |
| `quality/roborazzi-screenshots` | `5a11d07bff5afcd32bde18ab515d88f24ed1a1d2` | Ancestor |
| `quality/shared-click-roles` | `376eda66014e3990b021e4e38ac19471da6aa203` | Ancestor |
| `quality/shared-icon-accessible-label` | `3b9ba6af3b731721b47e47b2b5ee6615296186f9` | [Merged #150](https://github.com/matchalattewithbanana/Tempo/pull/150) |
| `quality/shared-icon-size` | `a9bc31e3b8e34b2831359523258246cfcfbd9859` | [Merged #144](https://github.com/matchalattewithbanana/Tempo/pull/144) |
| `quality/supply-chain` | `a0cf84773a93aa625aa9db949d3dc8514ef4475d` | Ancestor |
| `repair/artist-name-route` | `5ef01cbf4f0d819a39363545c442f3b193558926` | Ancestor |
| `repair/ui-audit` | `55cefbf9cd068cc98383774dcd77d8bd14980f54` | Ancestor |
| `security/codeql-pilot` | `b7fd33f52e4f19d3f93e1309175aef6af839a095` | [Merged #190](https://github.com/matchalattewithbanana/Tempo/pull/190) |
| `security/gradle-wrapper-checksum` | `03523d6c691828ba09244e24f33393bef19a6c51` | Ancestor |
| `security/gradle-wrapper-jar` | `b0c9bba6e9cdcff9b57515b14ecc2b24037ff977` | Ancestor |
| `test/backup-import-safety` | `465877d88b7abb55d090ef48003303ce6f8f7bf3` | Ancestor |
| `test/profile-modal-window-focus` | `f81158dfad1a7b8aac0a1da3c6645e35a3687d32` | Ancestor |
| `tools/dependency-inventory-diff` | `bfb6ef36f1b061643fceb78f5b3966a1b7124d54` | Ancestor |
| `validation/schema-59-60` | `ad6ddfcad9f62b1b950ce6292d3f11de3d40df3b` | Ancestor |
| `verify/settings-shape-evidence` | `2331673715bf29f8c3d37d6144bea0f419ca0bd3` | [Merged #198](https://github.com/matchalattewithbanana/Tempo/pull/198) |

| `adopt/shapes-share-spotlight` | `c679fbc3d17ef87a1471b5239c0a69648ad4afe5` | [#201](https://github.com/matchalattewithbanana/Tempo/pull/201) superseded by the revised P1 rollout |
| `adopt/shapes-merge-dialogs` | `dfce0f63b926ebe6b03fd9b72188bed571860d09` | [#202](https://github.com/matchalattewithbanana/Tempo/pull/202) superseded by the revised P1 rollout |
| `bot/prune-architecture-baseline` | `599f48c15845786199dfa82f9484ad0ffe9f9c77` | Same stable patch ID as `156e2e22` ([#227](https://github.com/matchalattewithbanana/Tempo/pull/227)) |
| `ci/clean-avd-snapshot` | `73a0147459a2e179642745ef1f4ab436b23f4f34` | Same stable patch ID as `9009a2a1` ([#165](https://github.com/matchalattewithbanana/Tempo/pull/165)) |

</details>

The checkpoints below are historical snapshots, not current PR status.

## Initial checkpoint — 2026-12-18

Fetched main `748688fa7e1043d78beabfc1919a876d6a94649c` and integration `b43c7b5c5f70561c7d290c6afa9b9fe9f8efe7db`. Integration was 96 commits ahead, zero behind, and changed 55 files with no workflow or exported Room schema changes. Its tip had no recorded checks before opening [draft #224](https://github.com/matchalattewithbanana/Tempo/pull/224). The active CI workflow targets PRs to main, main pushes and merge-group checks; the live main ruleset requires the Actions `CI gate`. Actual merge-queue operation has not been verified.

Initial API inventories, retained locally under `build/recovery-*.tsv` in the primary checkout: 155 remote branches plus symbolic `origin/HEAD`, 109 PR records, 38 open issues, 282 failed workflow runs and 1,953 artifact records visible at capture. These are raw inventories, not adjudications. No artifact contents or credentials are included.

| Work | Status and evidence | Next action |
| --- | --- | --- |
| Performance integration [#224](https://github.com/matchalattewithbanana/Tempo/pull/224) | **IMPLEMENTED**, **BLOCKED** on formatting and validation. At `b43c7b5c`, local `qualityCheck` failed Spotless in at least 31 files; isolated `spotlessApply` formatted a subset and reported 18 findings needing manual fixes. Focused JVM tests timed out compiling production Kotlin. No test pass or device evidence. | Resolve lint findings without exemptions; require CI on the exact revised head. Review durability, restore, concurrency, cache freshness and UI behavior before merge. |
| Consolidated branch ancestry | **STATICALLY REVIEWED**: `fix/bounded-crash-recovery`, `fix/history-archive-refresh-window`, `fix/home-period-state-isolation`, `fix/desktop-battery-policy`, `fix/migration-snapshot-publication`, `fix/offline-recovery-retry`, `fix/shutdown-pending-sessions`, `perf/artist-ranking-reuse`, `perf/mood-payload-memo`, `perf/profile-badge-metrics`, `perf/reactive-artist-artwork`, `perf/rollup-mixed-dirty-days`, `perf/stats-cache-memory-pressure`, and `perf/stats-history-change-range` are ancestors of integration. | Do not cherry-pick them again; validate the combined behavior. |
| History archive refresh [#223](https://github.com/matchalattewithbanana/Tempo/pull/223), #107 | **STATICALLY REVIEWED**, **BLOCKED**. At `50b099c3`, [CI 50022530290](https://github.com/matchalattewithbanana/Tempo/actions/runs/50022530290) failed formatting; Android tests skipped. The PR overlaps integration and conflicts in `HistoryViewModel`; integration preserves deeper windows but lacks equivalent refresh/retry regression tests. | Port scenarios without duplicating retry state; validate cancellation, summary publication and scroll behavior before disposition. |
| CI reliability | **PENDING**: repository throttling and retry classification, configuration cache, formatter, baseline compaction permissions, telemetry calibration, CI gate missing/skipped/cancelled handling, and Profile modal quarantine [#159](https://github.com/matchalattewithbanana/Tempo/issues/159). | Reproduce failures and fix root causes without weakening quality gates or trust review. |
| ART profiles | **PENDING**: `ci/import-verified-profiles-17103120329`, run `50021292045`, artifact `17103120329`, capture head `0813475373fd33d8991c353a9901b5502712cb04`. | Verify hashes, provenance, compatibility and performance; do not import the temporary workflow. |
| Remaining independent branches and quarantined PRs | **PENDING** patch and behavioral review. | Recover only genuinely missing behavior after validation and consolidation work; preserve branch history. |

For subsequent batches, record the exact head and base, CI run IDs, passed/failed/skipped jobs, fresh versus cached test results, API/device coverage and known limitations. No release, version change or Room schema bump was performed for this checkpoint.

### Batch 1: validation started

- [PR CI 50263522390](https://github.com/matchalattewithbanana/Tempo/actions/runs/50263522390) was observed running on exact head `b43c7b5c5f70561c7d290c6afa9b9fe9f8efe7db`. Formatting had already failed; browser extension validation, lint-baseline ratchet and path detection passed. The aggregate gate and downstream Android results were not yet available at inspection.
- In the detached worktree, applied formatter output and made narrow source corrections to SQL string wrapping, argument layout, a private property name and a parameter comment. Re-running `spotlessApply` reports 17 findings, including ten wildcard imports. The changes are local only and are not part of that CI run. No quality, compile or test pass is inferred.

### Batch 2: formatting recovery (local, uncommitted)

- CI 50263522390 completed **failure** on `b43c7b5c`: Build/Test/Lint and CI gate failed; Android platform tests, SBOM and dependency-candidate jobs were skipped. Browser checks, lint baseline and secret scanning passed. No Android test result is implied.
- Expanded wildcard imports and corrected several formatting findings in the detached worktree. `spotlessApply` remains **failed**: its latest run reports seven files with max-line-length findings. Each invocation reveals the next finding per file, not necessarily the total remaining; whole-file checks found additional violations. These changes are uncommitted, uncompiled, and have not been pushed or tested by CI.

### Batch 3: local formatting and quality

- On the detached worktree based on `b43c7b5c`, `spotlessApply spotlessCheck --offline -Ptempo.formatBase=748688fa7e1043d78beabfc1919a876d6a94649c` passed. Two composables gained caller-supplied root modifiers instead of adding Detekt baseline exceptions.
- Initial `:app:compileDebugKotlin` found missing imports and a broken return introduced during formatting; these were corrected. A subsequent combined offline `qualityCheck :app:compileDebugKotlin --max-workers=2` reported `:qualityCheck` complete and Detekt 0 unbaselined findings, but timed out after ten minutes during Kotlin compilation. Compilation and JVM tests remain unverified. The formatting changes have not been committed, pushed or tested in CI.

### Batch 4: local compilation and focused tests

- On the locally modified integration tree, `:app:compileDebugKotlin --offline --max-workers=2` passed (13m 7s; dependencies and prerequisite tasks mostly up to date). Kotlin emitted warnings; this is not a clean-build, CI or device result.
- Fixed `MoodAggregationTest` to assert nullable averages are present. Fixed a cache test's `Int`/`Long` inference mismatch by making the cache's result type explicit. The first focused run failed on that test; the subsequent run of `StatsResultCacheTest`, `PendingSessionFinalizationsTest`, and `MoodAggregationTest` passed 25 JVM tests. Prerequisite tasks were largely up to date; this is not full-suite validation.
- `spotlessApply spotlessCheck` and `git diff --check` passed on the modified tree. A fresh CI run, broader tests, schema check, Android instrumentation and physical-device evidence remain outstanding.

### Batch 5: tracking safety review

- Static review found that a failed durable-queue load could allow a stale recovered session to be inserted or replace a staged event before the queue was readable. Recovery now refuses those operations until the durable queue has loaded, with failure/cancellation regression cases. `stopAutoSaveAndCheckpoint` now samples sessions under the journal mutex; a race regression was added. **IMPLEMENTED**, not yet test- or device-verified.
- Additional review hypotheses remain **PENDING**: artist ranking and overview results can straddle cache invalidation; restored metadata may not notify active dashboards; migration snapshot publication may require directory durability barriers. Reproduce against current source and tests before deciding on changes.
- Local `spotlessApply spotlessCheck` and `git diff --check` passed after the tracking changes. The next PR CI must run on their exact committed head; prior results do not validate them.

### Batch 6: CI regression and queue ordering

- [PR CI 50305523772](https://github.com/matchalattewithbanana/Tempo/actions/runs/50305523772) on `4495bec19518c412827a3a99dc17f32b1ce91379` failed the unit suite: 1,454 tests completed, one failed (`restored pending play is not overwritten by a repeated queue request`). Platform tests were skipped; CI gate failed. The fixture allowed its restored play to be processed immediately, exposing the ordering between repeated requests, the worker and failed durable checkpoints.
- Queue staging now serializes with queue processing, checks already-persisted session events, and requires an outstanding durable checkpoint before staging. Regression coverage was extended and the pending-row fixture no longer becomes immediately due. These changes add a lookup/checkpoint to the staging path and need performance as well as correctness verification. **IMPLEMENTED**, not yet tested by CI or device.
- Local `spotlessApply spotlessCheck` and `git diff --check` passed; no new local tests were run for this revision.

### Batch 7: CI gate and follow-up fixes

- [PR CI 50307302266](https://github.com/matchalattewithbanana/Tempo/actions/runs/50307302266) on `cbf789d94174e74b706eacfd50bd3cada85283af` passed its CI gate, Build/Test/Lint and API 35 platform job; CodeQL passed separately. Profile capture, dependency candidate and SBOM were skipped by their path/dispatch policy. This does not verify API 26, physical devices or subsequent commits.
- `5c20ba18`: avoid scanning the offline queue on every enqueue; track failed checkpoints and propagate cancellation, with fake-store regressions. `b01e9ef7`: invalidate caches then notify dashboard metadata observers on restore exit, with ordered success/failure/cancellation tests. Both are **IMPLEMENTED**, awaiting CI on their new head; no Android or performance claims.
- Local Spotless and `git diff --check` passed for both follow-ups. Full-suite and instrumentation testing for these commits are deferred to the PR workflow.

### Batch 8: overview and snapshot publication

- [PR CI 50314400565](https://github.com/matchalattewithbanana/Tempo/actions/runs/50314400565) passed its CI gate, Build/Test/Lint and API 35 instrumentation on `895bdf10e1398fb2c0ca86a7739e90e215f0595d`; CodeQL passed. API 26 and physical-device validation remain outstanding. The profile, dependency-candidate and SBOM jobs were skipped under workflow policy.
- Migration snapshot publication now syncs the staging directory before rename and parent directory after rename, before the marker can be committed. Injected JVM ordering/failure tests and an Android default-path smoke test were added. **IMPLEMENTED**, pending CI and device/filesystem verification. Snapshotting remains best-effort: a sync failure does not prevent Room from opening, and filesystem power-loss guarantees are not proven.
- Local Spotless and `git diff --check` passed for the snapshot follow-up; no tests have yet run for it.

### Batch 9: History archive recovery

- `perf/history-archive-refresh` / #223 at `50b099c3` overlaps the newer integration implementation and conflicts in `HistoryViewModel`; it has not been merged or closed. Its last CI 50022530290 failed formatting before Android tests.
- Added ViewModel-level scenarios for retaining and replacing loaded pages, replacement and append retry, and search/cancellation behavior on the integration implementation. A test dispatcher seam defaults to the existing IO dispatcher. Local Spotless and `git diff --check` passed; tests are pending CI on the new head. Deep-window performance and device scroll behavior remain unverified.
- [CI 50319882966](https://github.com/matchalattewithbanana/Tempo/actions/runs/50319882966) passed on `a7f0d8e59a343a032feecae8d8906425454ad807`, including Build/Test/Lint and API 35 instrumentation; this does not validate the History follow-up.

### Batch 10: History validation

- [PR CI 50324478983](https://github.com/matchalattewithbanana/Tempo/actions/runs/50324478983) passed the CI gate, Build/Test/Lint and API 35 platform tests on `38e645d0e06e47115335ce37cc338cb879fba6d8`, including the recovered History JVM test suite. Profile capture, SBOM and dependency candidate were skipped per workflow policy. API 26, physical-device scroll and large-archive performance remain unverified.
- History fixture cleanup was subsequently hardened to reset the global Main dispatcher even when setup or ViewModelStore cleanup throws. Local Spotless and `git diff --check` passed; the cleanup change requires a fresh PR run.

### Batch 11: merge review blockers

- Review of `dbe1335061e569be9a6c991feb083abf1deab74a` found that journal recovery could stop for the service lifetime after a transient durable-queue load failure. `91f2ac16` introduces bounded-delay retry and tests. **IMPLEMENTED**, awaiting exact-head CI and process-death stress.
- Review found the opt-in mixed rollup missed the displaced day on a conflicting `UPDATE OR REPLACE`; `51bcdd1b` adds a trigger and an Android regression. Old rollup installations fall back to raw reads until explicitly reseeded. **IMPLEMENTED**, awaiting CI; this candidate remains disconnected from production reads.
- **BLOCKED:** desktop unpair can leave an authenticated receiver active when deactivation fails. Pairing, watchdog, request handling and asynchronous mDNS have separate lifecycle owners; a durable fail-closed fix and failure/restart/concurrency tests are needed. A server-only latch attempt was discarded because it could strand future pairing and could not guarantee safety after process restart. Do not merge the integration PR until this is resolved or safely separated.
- Artist-ranking invalidation semantics were disputed in independent reviews: one treats the cache lookup as the linearization point, another expects invalidation to fence sorting. **PENDING** explicit contract and deterministic reproduction; do not claim either conclusion as tested.
- Local Spotless and `git diff --check` passed for the above two fixes; no Gradle tests were run for these revisions locally.

### Batch 12: desktop disconnect mitigation

- A lifecycle coordinator now serializes pairing, disconnect and restoration; disconnect attempts network cleanup even if deactivation fails and blocks in-process restoration until retry or successful new pairing. Failed rollback exposes localized cleanup-required UI rather than claiming an unpaired state. Coordinator tests passed in standalone cached Kotlin/JUnit execution (10 tests); local Spotless and diff checks passed. Exact-head Gradle/Android CI is pending.
- **BLOCKED / limitation:** the restoration guard and cleanup-required state are process-local. If durable deactivation fails, an old session can survive process death and be restored after restart. Async mDNS registration and in-flight requests also require further lifecycle/device validation. No durable revocation is claimed on storage failure; do not merge until the residual risk is resolved or explicitly accepted with owner review.
