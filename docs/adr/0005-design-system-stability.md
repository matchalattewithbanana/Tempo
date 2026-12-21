# 0005. Keep the design system Compose stability budget

## Context

The design system module is used across frequently updated screens. A small
change there can have a larger effect on recomposition than a change inside a
single screen. CI tracks restartable and skippable composables for the design
system separately from the app.

## Decision

Keep the existing limit of one non-skippable restartable composable in
`core:designsystem`. Retain the compiler reports on a failed gate. Inspect both
the module totals and the per-composable report because the totals also include
compiler-generated groups. See the [Compose compiler metrics
reference](https://github.com/JetBrains/kotlin/blob/master/plugins/compose/design/compiler-metrics.md).

When adding composable slots, let their parent layout stay shared and keep the
slot content independently skippable where the compiler can do so. Verify the
effect with a fresh report from CI and check that screenshot comparisons still
pass. Avoid stability annotations on types whose mutation contract cannot be
guaranteed.

## Evidence

During Phase 2 validation, three inline column content blocks increased the
module count to four even though its named restartable functions remained
skippable. Moving those content blocks through a shared layout brought the count
back to one. The first run retained the failing report and the second run
retained the passing report.

- [Failing compiler report](https://github.com/matchalattewithbanana/Tempo/actions/runs/50750219324)
- [Passing stability check](https://github.com/matchalattewithbanana/Tempo/actions/runs/50752717133)
