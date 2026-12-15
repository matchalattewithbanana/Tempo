# Exact-radius artwork migration

Base: main `013e7c8`. Replace only identical 4/8/12/16/24dp constructors with fixed shared TempoShapes values in ShareTheme and OnboardingMockups. Preserve existing artwork-specific radii, including 2/3/5/6/9/10/14/20/22/28dp, and all adaptive or dynamic geometry. This batch does not change the intended geometry of exported artwork or mockups.

Raw shape baseline: 413 → 399. Existing CI must verify the exact baseline. Targeted screenshot recording remains unavailable locally; existing golden checks do not prove artwork equivalence.

Validation: the original formatting run 49599595422 found a legacy constant naming violation. Commit 025c677 corrected the private constant name; formatter commit 83f06a1 then applied Kotlin formatting. Bot run 49601056371 required approval and did not validate the result. This documentation update requests normal validation. Formatting expanded the diff beyond the preferred size; no additional product changes were introduced.
