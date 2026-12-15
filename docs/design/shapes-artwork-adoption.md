# Exact-radius artwork migration

Base: main `013e7c8`. Replace only identical 4/8/12/16/24dp constructors with fixed shared TempoShapes values in ShareTheme and OnboardingMockups. Preserve existing artwork-specific radii, including 2/3/5/6/9/10/14/20/22/28dp, and all adaptive or dynamic geometry. This batch does not change the intended geometry of exported artwork or mockups.

Raw shape baseline: 413 → 399. Existing CI must verify the exact baseline. Targeted screenshot recording remains unavailable locally; existing golden checks do not prove artwork equivalence.
