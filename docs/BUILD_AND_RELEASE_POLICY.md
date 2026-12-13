# Build and release authorization policy

**Reviewed:** 18 November 2026. Integration uses `main`; validation work uses focused branches and pull requests.

## Default

Ordinary pushes do not start CI, lint, emulator tests or APK builds. `ci.yml` validates pull requests targeting `main` and supports manual dispatch. `build-apk.yml` remains manual. The stable release workflow also accepts an explicitly authorized change to `.github/stable-release-request.json` on `main`; ordinary source pushes do not match this path. This is a release-request mechanism, not automatic CI.

The scheduled Play crash-rate monitor is separate: it may query configured Android vitals and open an issue; it does not compile or publish the app. It is inert without its required credentials.

## Scope of authorization

An instruction to audit, edit, commit, push, merge or fix issues does not authorize a build or release. A build request does not authorize publication. Do not dispatch workflows, push publishing tags or upload APK/AAB assets without the corresponding request.

When a request already identifies the intended version/channel/action, carry it out without asking for the same decision again. Resolve routine implementation choices within the authorized scope. Verify the result and report failure honestly.

Release metadata and documentation can be maintained independently of a binary release. Preserve existing tags and assets. The [release procedure](RELEASING.md) defines versioning and evidence requirements.

## Re-enabling automation

PR validation is explicitly authorized by the December 13 continuation plan. Push-triggered builds and release workflows remain disabled unless separately authorized.

## Remote validation environment

The December 13 instruction authorizes GitHub Actions for development checks and artifact generation when local tooling is unavailable, including compilation, tests, Room exports, lint and supported benchmarks. Use the focused validation branch/PR and review outputs. This is not permission to publish releases, push release tags, change signing or distribute APK/AAB assets.
