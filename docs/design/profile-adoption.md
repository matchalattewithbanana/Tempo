# Profile adoption — preparation

Removed the duplicate streak warning from the progress tile; the existing timed banner is the single warning and follows the appearance preference. Current and best streak counts remain unchanged. Hero rotation uses shared motion with reduced-motion snap and clamped visual angles. Retry uses shared action with 48dp minimum height. XP/star chip corners follow the selected appearance. Raw tween 1 → 0, raw shapes 6 → 2 (dynamic skeleton geometry preserved). This is a preparation branch, not a validated PR; legacy wildcard imports, formatting, compilation and screenshot validation still need completion.

## Celebration motion follow-up

Badge entry fades and level-up entry/exit use theme motion effects. Level-up now uses one cancellation-aware effect for entry and dismissal, waits for the parallel exit fades before invoking the latest callback, and disables repeat action taps while closing. Reduced motion snaps to the complete entry state and dismisses without animated delay; the existing motion-aware orbital loop remains deliberately timed when enabled. Celebration springs and normal-motion entry staging are retained. Raw tween calls across both overlays drop 10→1 and raw rounded shapes 13→0. Android compilation, formatter and interaction tests pending; no change to reward/acknowledgement persistence.
