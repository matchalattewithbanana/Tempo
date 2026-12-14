# Appearance Studio adoption (P1)

Based on main 4ad714c. This is a partial adoption pending Android compilation, formatting and UI tests. Keep the existing draft/save and three-choice exit flow. No schema, release or guardrail changes.

- Preset explainer wraps without a two-line cap; expand/collapse uses a chevron with the existing parent state description.
- Preview pending caption is shown only while draft differs from saved settings.
- Shared actions, text field, switches, filter chips, cards, progress and spacing/motion/shape tokens replace matching local controls. The custom color input and three-action exit dialog remain specialized to preserve their behavior.
- Raw rounded shapes in the three changed Kotlin sources: 5 to 1 (animated dock radius retained). Raw hex color constructor: 1 to 0 (validated swatch parsed directly). Architecture baseline lowered accordingly. Decorative icon descriptions are retained where the parent conveys meaning.
- Settings PR #171 contains the shared action minimum-target fix; Appearance also supplies a minimum height on bottom-bar actions while that PR remains open.
- Remaining: local/CI formatting, compile, preview semantics tests, font scaling/device verification, and integrate with the Settings adoption record after merge.
