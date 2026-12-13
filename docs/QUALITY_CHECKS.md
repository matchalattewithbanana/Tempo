# Kotlin quality checks

Run `./gradlew qualityCheck` with JDK 21 before opening a pull request. It runs Spotless with ktlint using the repository’s `.editorconfig`, then Detekt with Compose rules. Android Lint and the Android test suites run as separate CI steps.

Spotless checks Kotlin files and Gradle Kotlin scripts changed since `origin/main`. CI uses the pull request’s base commit. To format only the files under that check, run `./gradlew spotlessApply`. Use `-Ptempo.formatBase=<ref>` when comparing to a different base.

Detekt checks Kotlin source throughout the repository. `config/quality/detekt-baseline.xml` tracks existing findings. When fixing one, remove its ID from the baseline. CI reports counts for Detekt and Android Lint and rejects additions to existing baselines, including a new finding substituted for an existing one. Detekt reports are retained with the CI run.
