# 0003. Check Kotlin formatting across the repository

Accepted during [Phase 1](https://github.com/matchalattewithbanana/Tempo/pull/246).

## Context

Checking only files changed since a Git revision made the first person editing
an older file responsible for its accumulated formatting differences. Automatic
commits also changed the revision under review and could invalidate CI results.

## Decision

Use the [root Spotless configuration](../../build.gradle.kts) as the source of
truth. It pins ktlint 1.7.1 for Kotlin sources and the configured Gradle scripts.
Source files under build directories are excluded. The check needs no comparison
branch or history fetch.

Run `./gradlew spotlessCheck` to verify the tree. On a formatting failure,
[CI](../../.github/workflows/ci.yml) tries to generate a reviewable
`kotlin-formatting-patch` artifact. Apply it only to the revision that produced it
and review the diff. If the formatter cannot correct every violation, fix the
remaining diagnostics and rerun the check. CI leaves the PR head unchanged.

## Consequences

A formatter upgrade can affect unrelated files. Isolate mechanical edits in a
dedicated change, verify a second pass is clean and record the merged formatting
revision in [the blame exclusion list](../../.git-blame-ignore-revs). For example,
use `git blame --ignore-revs-file .git-blame-ignore-revs -- path/to/File.kt` to
trace earlier edits. Keep architecture baseline pruning independent of formatting.
