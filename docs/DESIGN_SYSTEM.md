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

## Connected choices

`TempoConnectedChoiceGroup` consolidates the existing time-period selector into
an appearance-aware single-choice component. Pass stable choice values with
localized labels and keep selection in the caller. The group preserves radio
selection semantics and existing haptics. At 150% font scale or under 240 dp
available width it uses single-column controls, and labels may wrap rather than
being ellipsized. Other breakpoints retain the previous layout policy. The
existing TimePeriodSelector API and pure policy tests remain in place.
