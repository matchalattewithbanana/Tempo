# Onboarding appearance adoption

Welcome uses the current Material surface/onSurface and primary/onPrimary pairs, including the art scrim and skip action. Restore already uses an appearance-aware DeepOceanBackground; preserve it, use theme accent and shapes on backup actions, and reuse existing localized restore labels. No restore operation, source or storage logic changed. Counters in changed files: raw colors 2→0, raw shapes 2→0. Legacy RestoreScreen formatting/import cleanup and visual testing are pending.

## Motion and onboarding action refinements

Onboarding footer now uses the shared effects spec and the active theme's paired primary colors and large shape; minimum action height 48dp. Restore cards use shared spatial/effects specs, skip expand/collapse animation entirely under reduced motion, expose localized expansion state and retain their 48dp header target. Raw tween count 5→0 and raw rounded shape 1→0 in these two files. Existing indefinite onboarding illustrations and their timing remain unchanged. Formatting, Android compilation and UI verification pending.
