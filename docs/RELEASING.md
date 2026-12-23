# Release procedure

This runbook covers the GitHub Android APK and browser-extension bundle. It does not publish to Google Play or browser stores. Release publication requires explicit authorization; do not treat a green test run as authorization to publish.

## Prepare the candidate

1. Agree on scope and checks, including physical-device, accessibility, tracking, battery, upgrade and backup/restore checks appropriate to the changes. Record what was actually tested and what remains untested; emulator results are not device validation.
2. Calculate the version from commits since the last stable tag, measured **before** release-preparation commits: `git rev-list --count LAST_STABLE_TAG..main` includes merged commits. Normalize the candidate using the bounded carry-over rule below. Once prepared, retain its base version for fixes unless a new version is explicitly chosen.
3. Set `appVersionName` and a monotonically increasing `appVersionCode` in `app/build.gradle.kts`. Check previously distributed builds, including betas, when choosing the code; the validator only checks that it is positive, not that it is newer. Keep the package ID, signing identity, OAuth callbacks and stored-data compatibility intact.
4. Synchronize `browser-extension/manifest.json` (`version` and `version_name`), `browser-extension/package.json`, and both the top-level and root-package versions in `browser-extension/package-lock.json`. Update `Changelog.md`, add `docs/releases/vVERSION.md`, and maintain [the release catalog](releases/README.md). Notes should identify scope, minimum Android version, APK type, upgrade/signing considerations, validation and known limitations. The workflow appends links to the source commit and validation run.
5. Review and merge the candidate to `main`. Confirm the intended commit and CI results before dispatching; a release run checks out and tags its own triggering SHA, not an arbitrary prior validation run. Avoid overlapping release requests and changes to `main` while preparing publication.

### Version rules

New beta display versions are `MAJOR.MINOR.PATCH-beta` and tags are `vMAJOR.MINOR.PATCH-beta`; stable omits `-beta`. There is one named beta per base version: use a new base version for another public beta, not `beta.1`. Historical numbered beta and `4.8.16-fork.*` tags remain unchanged.

Patch ranges from 0 to 99 and minor from 0 to 10 inclusive: carry each 100 patches into minor, then each 11 minors into major, retaining the remainder. For example, `4.9.125` becomes `4.10.25`, `4.10.125` becomes `5.0.25`, and `4.10.99` plus one patch becomes `5.0.0`. Components must be numeric, without leading zeroes, and at most 65535. `.github/scripts/tempo_versioning.py` and `.github/scripts/release-bundle.py` enforce the release format and normalization; Android versionCode is independent.

Browser manifest versions are numeric: use `X.Y.Z.0` for beta and `X.Y.Z.1` for stable, with public `X.Y.Z-beta` or `X.Y.Z` in source `version_name`. The fourth component is not a numbered beta. npm package and lockfile versions use the public SemVer label. Chromium retains `version_name`; the Firefox build strips it. The stable numeric version must sort after the beta.

## Signing prerequisites

GitHub releases use the signed, minified Gradle `:app:assembleRelease` APK, not a debug APK or an AAB. Configure the established keystore as Actions secrets `TEMPO_DEBUG_KEYSTORE_BASE64`, `TEMPO_DEBUG_STORE_PASSWORD`, `TEMPO_DEBUG_KEY_ALIAS`, and `TEMPO_DEBUG_KEY_PASSWORD`; the stable workflow requires these secrets even for validation-only runs. The same credentials remain available to the separate manual debug-build workflow. Never publish the keystore, passwords or tokens. The optional repository variable `GOOGLE_WEB_CLIENT_ID` is passed to the build; Google Android OAuth configuration must match the installed APK's signer.

Obtain the SHA-256 certificate fingerprint independently from a trusted previously distributed APK with `apksigner verify --print-certs trusted.apk`. Stable pins `fa14beee34664d2c41bc5db00f630b564992da649fa66cb4e62c523915c95407` in the workflow. Beta defaults to the same fingerprint, but the repository variable `TEMPO_BETA_SIGNER_SHA256` can override it; use 64 hexadecimal digits, optionally colon-separated. An override is not a stable signer change: confirm in-place upgrade and OAuth implications before intentionally changing identity, and do not bypass the stable pin.

For stable release validation and publication, `beta-signing.sh check-config` requires all four secrets and a valid expected fingerprint; `verify` verifies the release APK and requires the expected single signer. Verification happens after assembly and again on the downloaded bundle. The stable workflow also archives and retains the R8 mapping as a separate 90-day Actions artifact; download and preserve it durably with the release record. Never distribute a runner-debug-signed or unsigned artifact as a publishable build.

## Validate

From the repository root, the lightweight metadata checks can be run before requesting Actions:

```sh
python3 .github/scripts/test_tempo_versioning.py
python3 .github/scripts/test_release_bundle_metadata.py
python3 .github/scripts/release-bundle.py beta
# For a stable candidate, use: python3 .github/scripts/release-bundle.py stable
```

The metadata validator checks the Android version/code, channel and normalized version, browser manifest and npm/lockfile versions, and presence of the matching notes. It does not build the app or prove upgrades. The staging mode additionally checks browser ZIP integrity, manifests and referenced files, then creates `release-bundle/` and checksums; it expects that directory not to exist already.

Dispatch the appropriate release workflow on **main** with its publication input false for validation only. Both workflows run version and metadata tests, Android debug unit tests and lint, assemble an APK and check its signature, package ID, version name and code, then run extension `npm ci`, typecheck, clean/build and smoke checks. The stable workflow assembles the minified Gradle `release` APK and archives its R8 mapping; the beta workflow currently assembles a debug APK. They stage the APK and two validated browser ZIPs as the `tempo-release-bundle` artifact (retained seven days). A separate API 35 Pixel 6 emulator job runs `:app:connectedDebugAndroidTest`. Stable also runs the signing-verification tests. Inspect both jobs and the retained unit, lint, Room schema and platform reports, not just the bundle.

Publication runs additionally require `check_room_schema.py` after compilation: the current compiler export must match `HEAD` and the schema directory must have no unexpected changes. Review and commit a correct export and migration when needed; do not suppress the guard. Stable release validation always requires the established signer because it must assemble and verify a signed release APK. Validation-only runs skip the schema publication guard.

CI is separate: `.github/workflows/ci.yml` runs for PRs to `main`, merge groups, pushes to `main`, on schedule and by manual dispatch. Review its `CI gate` and relevant reports for the candidate as well; release workflows do not depend on CI. The separate **Build debug APK (manual)** workflow produces a debug artifact, not a GitHub release.

## Request publication

After checks and explicit authorization, select `main` in Actions and choose:

- **Beta release (manual, main only)**: dispatch with `publish_beta=true`. With `false`, only validation runs. Beta has no push trigger; concurrent beta runs are not cancelled in progress.
- **Stable release (explicit request, main only)**: dispatch with `publish_stable=true`, or commit a matching `.github/stable-release-request.json` on `main`. The JSON must contain exactly `{"channel": "stable", "version": "X.Y.Z", "publish": false}` for validation-only or `{"channel": "stable", "version": "X.Y.Z", "publish": true}` for publication, with the version matching candidate metadata. A matching push with `publish:false` validates but does not publish; change it to `true` only with explicit publication authorization. An unchanged file does not create a path-change trigger. A dispatch with `publish_stable=false` only validates. A newer stable request for the same ref cancels an in-progress stable run.

Both publication jobs require successful validation and platform jobs. They download the bundle, check `SHA256SUMS.txt` and the APK signer, reject an existing release **or tag**, then create a new tag at the run's `GITHUB_SHA`. Beta is a GitHub prerelease; stable is marked latest. Assets are `Tempo-VERSION.apk`, `Tempo-Stats-Chromium-VERSION.zip`, `Tempo-Stats-Firefox-VERSION.zip`, and `SHA256SUMS.txt`. The workflow title is `Tempo VERSION`; release notes come from `docs/releases/vVERSION.md` plus source/run links.

After publication, inspect the release, tag target, prerelease/latest status, notes and all four assets. Download the assets and run `sha256sum --check --strict SHA256SUMS.txt` from their directory; independently compare the APK certificate with the trusted fingerprint. Checksums detect mismatched bytes but do not themselves authenticate the publisher. Record the source SHA, run and outstanding manual checks in the catalog or release notes without claiming tests that were not performed.

## Promote beta to stable

Promotion is a **new build and release**, not flipping the existing prerelease flag or reusing its APK. After beta feedback and the agreed gates are satisfied, prepare the stable metadata on `main`: remove `-beta`, increment Android versionCode beyond the beta, change the browser manifest from `.0` to `.1`, synchronize npm/lockfile versions and add stable notes. Revalidate the resulting stable commit and authorize its publication using the stable workflow. Verify signer continuity and test upgrade from beta; a different signer cannot normally update the installed package in place. Do not move the beta tag or replace its assets.

## Failure and recovery

- **Validation, emulator, schema or signing failure:** stop publication, inspect the failed step and retained reports, fix the cause on `main`, and run validation again for the new SHA. For schema failures review the compiler export and migration before committing. For signer failures verify the secrets and trusted fingerprint; never substitute a fresh key just to make the check pass.
- **Cancelled or failed publication:** inspect the run and check both the GitHub release and remote tag before retrying; a partial attempt may have created one. A rerun uses the original event/SHA, while a new dispatch uses the selected ref's current SHA. Confirm it is the intended candidate. A changed stable request can cancel an in-progress stable run.
- **Tag or release already exists:** the workflow intentionally refuses to overwrite it. Inspect its target, assets and run; do not move/delete a historical tag or replace published binaries/checksums to make a retry pass. If an incomplete or incorrect publication needs intervention, preserve evidence and decide on an authorized recovery; normally prepare a new version and versionCode, validate and publish a new release. Communicate any withdrawal or known-bad release clearly.
- **Bad public build:** stop recommending it, document the impact and safe upgrade/backup guidance, fix forward with a new version, and validate before publishing. Changing notes does not change an attached binary. If signing identity must change, plan data backup/restore and OAuth reconfiguration explicitly rather than promising an in-place update.

Correct misleading catalog titles, links or notes with dated substantive corrections, keeping historical tags and assets attached to their original builds. Repository edits do not update store listings, Play Console declarations, provider OAuth settings or upstream websites.

## Rollout checklist

Copy this section into the candidate record. Use one record per channel so a
GitHub download and a store rollout have separate evidence and owners.

- [ ] Identify the owner, channel, exact commit, version code, signing fingerprint
  and artifact checksums. Link the publication authorization and validation run.
- [ ] Record the previous build, observation window and signals available for this
  channel. Agree on who can pause distribution and when to review the results.
  GitHub downloads have no percentage rollout control.
- [ ] Exercise an in-place upgrade on a test library with known play counts,
  listening time and manual corrections. Confirm the counts after restart.
  Restore a copy of an older backup in an isolated installation and compare it
  with its source. Keep the original backup intact.
- [ ] Check permission recovery, background playback, pause/resume and a repeated
  import. Confirm that the repeat adds no duplicate plays. Record device, OS,
  player, expected result and actual result for each check.
- [ ] After authorized publication, verify the downloaded artifact against the
  recorded checksum and signer. Confirm the expected version and channel.
- [ ] Compare crashes, ANRs and reports of missing or duplicated history with
  the previous build. Record the signal source, sample size and time range.
  Play vitals may lag and do not cover every sideload. Mark unavailable signals
  as unknown.
- [ ] If history is lost, an upgrade fails, or a signer differs, pause any
  staged distribution and stop recommending affected downloads. Follow
  [failure and recovery](#failure-and-recovery). Preserve local data and
  investigate with a copy before considering repairs.
- [ ] Record the decision to expand, hold or fix forward, the evidence behind
  it, the decision owner and the next review time.

## Draft release notes

Run `python3 scripts/changelog.py PREVIOUS_TAG CANDIDATE_SHA` from the repository
root. The previous tag must be an ancestor of the candidate. The output groups
non-merge commits by conventional commit type, puts breaking changes first and
retains unclassified subjects for review. Squash commits appear once. Review
merge-only resolutions separately, verify user-visible changes against the
candidate and remove internal details before publication.
