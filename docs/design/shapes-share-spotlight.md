# Shape adoption: Share and Spotlight

Rebased onto main `76a094c`. Replace 29 exact 50% rounded shapes with `TempoShapes.pill` in two share cards and five Spotlight story files. Keep responsive dimensions, nonstandard artwork geometry, colors and animations intact. Expand layout wildcard imports and provide default root modifiers for public story composables.

Independent baseline: 357 → 328. This is a larger mechanical batch, not a claim of completed visual review. GitHub Actions must run Spotless, Detekt, Kotlin compilation, existing tests, Roborazzi and CodeQL before merge. Targeted artwork verification remains outstanding.

CI 49694307346 and 49695642396 identified four residual formatting violations. The initial diagnostic reused cached configuration and did not produce formatted source. A fresh-process, draft-only diagnostic is required; restore the original workflow before merge.

Removed the temporary CI diagnostic and wrapped remaining long expressions. Strict Spotless, Detekt, compilation and full CI remain mandatory.
