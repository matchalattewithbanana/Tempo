# Tempo design system

`:core:designsystem` contains Compose tokens and reusable components. `TempoTheme` continues to resolve saved appearance settings and applies the core shape and motion mappings. The design system reads the active Material theme, so the same component follows preset colors, light and dark tones, font scaling, corner preferences and reduced motion.

Use `TempoSpacing` for spacing, `TempoElevation` for depth and `MaterialTheme.shapes` for component corners. Use `TempoMotion.spatial()` for movement and `TempoMotion.effects()` for visual effects. Component state colors come from the Material color scheme and `tempoSemanticColors`. Keep text on the paired foreground when using a hero surface.

`TempoCard` supports flat, tonal, elevated and hero surfaces. `TempoBadge` provides a noninteractive label and `TempoIcons.externalLink` marks actions that open another app. About settings is the first feature using these components. Keep external links distinguishable from navigation within Tempo, and label the action on the parent when its trailing icon is decorative.

Use `TempoCircularProgress` and `TempoLinearProgress` for loading and progress. They preserve Material progress semantics and use flat indicators when the screen requests reduced motion. App callers can use the existing loading indicators to inherit the current appearance and power policy.

## Shared interactive controls

Use `TempoActionButton` to select primary, secondary or tertiary action emphasis.
A busy action is disabled and retains its caller-provided label. Pass localized
busy-state copy if useful. `TempoIconAction` requires a nonblank localized label.
`TempoFilterChip` owns its selected state semantics while the caller owns state.
`TempoSwitchRow` owns a single toggle action and haptic feedback; decorative
thumb icons never create independent actions. The existing SettingsSwitch API
adapts to the shared component without changing persisted settings or callers.

The app's DesignControlSemanticsTest covers busy state, icon action labels,
filter selection, and single-node switch semantics. Validate API 26 and 35
before merging; a gallery and remaining inputs are separate increments.

## Inputs and modal surfaces

`TempoTextField` owns text-field styling, labels and error presentation; callers
own input state and validation. `TempoSearchField` adds a labelled clear action
and explicit IME search without submitting on clear. `TempoConfirmationDialog`
keeps visibility caller-owned and disables actions, platform Back dismissal and
outside-tap dismissal while busy.
`TempoModalSheet` shares surface shape and delegates gestures, back and insets
to Material. All visible copy is supplied by callers. Do not use this dialog
for progress operations that must remain cancelable; retain their specialized
behavior. Existing screens remain unchanged until reviewed migrations.

DesignInputSemanticsTest checks search clearing, disabled search, validation
message visibility, caller-owned confirmation, and busy confirmation. Real
system Back/outside-tap and modal-sheet gestures require further instrumented
coverage.

## Corner roles and fixed artwork geometry

Ordinary cards, dialogs, sheets, buttons and interactive surfaces must resolve
their corner roles from the active `MaterialTheme.shapes`. Use
`TempoShapes.pill` for intentionally pill-shaped controls, `CircleShape` for
circular controls, and `RectangleShape` for deliberately square surfaces.
Keep clipping, borders and backgrounds on the same resolved shape.

Fixed geometry is appropriate only when it describes the content rather than
the app's surface. Examples reviewed during P1 include:

- Spotlight illustrations, instrument dials, vinyl spines, artwork crops and
  story progress segments whose radii depend on their track height.
- Google Takeout and onboarding mockups depicting a device or another app's
  interface, including the simulated phone bezel.
- QR code frames, share artwork and badge silhouettes whose geometry is part
  of the representation.
- Animated shapes whose radius is driven by animation state, rather than a
  hard-coded replacement for a component corner role.

Review each retained occurrence in context; a file containing artwork is not
a blanket exemption for its buttons, dialog containers or navigation controls.
Keep fixed geometry at the smallest necessary scope. Avoid changing the
appearance or crop of exported art as an incidental part of UI token adoption.

The generated [adoption metrics](design/adoption-metrics.md) deliberately
retain raw fixed-shape matches, including decorative geometry. These regex
counters are not a count of confirmed defects. Report actual measured
changes separately from the number of replacements (which can include legacy
tokens and percentage pills). CI prints the current report in the build log
and job summary; regenerate the checked-in snapshot using
`python3 scripts/debt_report.py --markdown > docs/design/adoption-metrics.md`.
