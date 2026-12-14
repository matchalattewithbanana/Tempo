# Kotlin quality checks

Run `./gradlew qualityCheck` with JDK 21 before opening a pull request. It runs Spotless with ktlint using the repository’s `.editorconfig`, then Detekt with Compose rules. Android Lint and the Android test suites run as separate CI steps.

Spotless checks Kotlin files and Gradle Kotlin scripts changed since `origin/main`. CI uses the pull request’s base commit. To format only the files under that check, run `./gradlew spotlessApply`. Use `-Ptempo.formatBase=<ref>` when comparing to a different base.

Detekt checks Kotlin source throughout the repository. `config/quality/detekt-baseline.xml` tracks existing findings. When fixing one, remove its ID from the baseline. CI reports counts for Detekt and Android Lint and rejects additions to existing baselines, including a new finding substituted for an existing one. Detekt reports are retained with the CI run.

## Android lint baseline burn-down

The successful app lint report from [CI run 49169445386](https://github.com/matchalattewithbanana/Tempo/actions/runs/49169445386), artifact 16700017254, reports `LintBaselineFixed`: all 60 historical `NonObservableLocale` entries are unmatched. Current Compose source uses observable locale reads in previously affected components. The stale suppressions are removed, leaving an empty tracked baseline so the existing ratchet rejects additions. Full lint must pass again with this empty baseline before merging. This does not imply the warning inventory is empty; translation, resource and other warnings still require their own remediation.

## Compose compiler reports

CI checks separate stability budgets and retains compiler reports for both
modules. The app uses the aggregate module counts. The design system logs its
aggregate and applies a budget of one non-skippable restartable named
declaration from the compiler CSV. The aggregate also counts compiler-generated
lambda bodies, including inline layout content that has no independent skip
scope. CI logs the named declarations that count toward the budget and retains
the design-system reports after compilation, including when the budget fails.

Generate both reports locally with
`./gradlew :app:compileDebugKotlin :core:designsystem:compileDebugKotlin -Ptempo.composeReports=true`.
Each module writes its reports under `build/reports/compose/`.
