# Tempo Settings Design Spec

Basis: `main` at 1cdb5b83 (Dec 22, 2026), reviewed against six on-device Settings screenshots. Purpose: make every Settings screen read as one system, and as part of the same product as Home, Stats and Profile. Scope: Settings overview, all six category screens, About, Backup and Restore, the Import hub and Supported apps.

## 1. Principles

1. **One row system.** Every screen is built from the same header, group, row and status components. No screen invents its own layout.
2. **Emphasize entry points.** Tiles and headers carry personality (cookie shapes, tone color). Rows are dense and quiet.
3. **Tone carries through.** The tile color, header icon, section bar and status accents of a category all use the same tone.
4. **Status is a component.** Health, connection and battery states are chips with icon plus text, never plain text and never color alone.
5. **Forms get their own screen.** No text fields inside navigation rows.
6. **Human copy.** Sentence case, largest sensible time unit, locale-aware dates.

## 2. What exists today (reuse, do not rebuild)

`TempoSettingsGroup`, `SettingsSectionHeader` (4 by 18 dp tone bar), `SettingsOption` (min height 64 dp), `TempoSettingsCategoryHero` (used only in Backup and Restore), `TempoSettingsBento`, `TempoTileTone` (AQUA, SKY, LILAC, ROSE, AMBER) and `SettingsSection.tone`, plus `TempoSpacing` (8, 12, 16 dp), `TempoShapes` and the semantic colors success, warning and info.

## 3. Anatomy and sizes

| Element | Spec |
| --- | --- |
| Screen scaffold | Back arrow and title. Content max width 960 dp. Horizontal padding 16 dp. Gap between sections 24 dp, between groups 8 dp. Bottom content padding equals the navigation-bar inset plus 24 dp, and the list scrolls under the system bar (no hard clip above the gesture bar). |
| Category header | `TempoSettingsHeader` on every category screen: 56 dp cookie icon on the tone container, title (headlineSmall), one live status line, optional status chip. Wraps content, minimum 96 dp. |
| Overview hero tile | Tracking health. Minimum 152 dp. 48 dp cookie, title, status chip, one live status line, and a Fix button when not OK. |
| Overview tile | Row layout, not stacked. Minimum 88 dp, wraps content. 44 dp leading cookie, title (titleMedium), 1 to 2 line live status or description, trailing chevron. Two columns from 600 dp wide, 120 dp minimum height. Replaces the current fixed heights (featured 168, tall 266, short 128, square 168, single 104 dp) that leave about 40 percent of each tile empty. |
| Section header | 4 by 18 dp bar in the tone color, label in titleSmall SemiBold in onSurface. Sentence case. Top padding 24 dp (8 dp for the first on a screen), bottom 8 dp. One style on every screen, including About. |
| Group | Segmented: outer corners `MaterialTheme.shapes.extraLarge`, inner corners `shapes.small`, 2 dp gap between rows instead of divider lines. A single-row group uses the full outer radius. Container color surfaceContainer. |
| Row | Minimum 64 dp. Horizontal 16 dp, vertical 12 dp, content centered vertically, no phantom bottom padding. Title bodyLarge Medium. Subtitle bodyMedium in onSurfaceVariant, 2 lines maximum (3 only for explanatory text). Optional 40 dp cookie icon. Either every row in a group has one or none does. |
| Trailing slot | Exactly one of: switch, chevron (in-app), open-in-new icon (external), value text plus chevron, status chip. |
| Switch | `TempoSwitch` with thumb icons (check and close). Off-state track and outline at 3:1 contrast or better. Role Switch, haptics ToggleOn and ToggleOff. |
| Status chip | `TempoStatusChip`: 28 dp high, pill, 16 dp icon, labelMedium. States: OK (success), Info or Idle (info), Warning (warning), Error (error), Unknown (outline). Content description reads ‘Status: OK’ and so on. |
| Banner | Only when the user must act. Full width at the top of its group, same 16 dp padding as rows, shape follows the group’s outer corner, includes an action button, dismissible unless critical. ‘Everything is fine’ banners are not allowed; use a chip. |
| Forms | Credentials and IDs live on a dedicated screen with a persistent label, supporting text, paste button, validation, a Test connection button and Save disabled until valid. |
| Destructive | A final ‘Reset and delete’ section with error-tone titles and a confirmation dialog (`TempoConfirmationDialog`). |
| Touch targets | At least 48 dp. Navigation rows use Role Button via a shared clickable helper. |

## 4. Information architecture

1. **Tracking health** (hero): listener, last player activity, permissions, battery and OEM guidance, supported apps, content filters, pause rules, Spotify device broadcasts, merge live and remix versions.
2. **Appearance**.
3. **General**: profile, language, notifications, achievements.
4. **Connections and sync**: Spotify, Last.fm, Desktop, Browser extension.
5. **Library and data**: Backup and restore, Import history hub, history tools, Enrichment, Reset and delete.
6. **About and community**.

Moves: ‘Device broadcasts’ and ‘Smart Merge Versions’ go to Tracking health (they affect capture and identity, not accounts or imports). The Spotify Client ID moves to a Spotify connect screen. ‘Data and diagnostics’ appears in exactly one place.

## 5. Tone system

- Keep the tones already defined in `SettingsSection.tone`. Apply each tone to the overview tile and its cookie, the category header cookie, and the section bars of that category.
- In the purple-preset screenshot all six tiles look the same blue-gray. Add a test that every preset and tone combination produces at least four visibly distinct tile container colors, and that foreground text stays at 4.5:1 or better (`tileForegroundFor`).
- Switch ON color stays the theme accent, not the tone.

## 6. Copy rules and rewrites

Sentence case. One concept per line. Durations: seconds, minutes, hours, days, in the largest sensible unit. Dates: locale medium format or relative (‘Yesterday, 6:37 PM’). ‘Experimental’ is a chip, not part of the title.

| Today | Target |
| --- | --- |
| Content Filtering, Filter Podcasts, Filter Audiobooks | Content filtering, Skip podcasts, Skip audiobooks |
| Manage Permissions, Manage Supported Apps | Permissions, Supported apps |
| Smart Merge Versions | Merge live and remix versions |
| Choose a provider / Import history | Import listening history / Spotify, Last.fm, YouTube Music, Deezer, Apple Music, Musicolet |
| Last player signal / 354 minutes ago | Last player activity / 5 h 54 min ago, with an Idle chip |
| Connected recently; not proof that a play was saved | Chip: Listener connected. Subtitle: Waiting for playback |
| Desktop sync is available (battery 88%). | Remove (show a banner only if sync is blocked) |
| Extended Audio Analysis (Experimental) | Extended audio analysis plus an Experimental chip; subtitle: Downloads 30 s previews; add a Wi-Fi only option |
| Enable Gamification | Achievements, levels and badges |
| Avatar badge plus a second pencil icon | A single edit affordance |
| Backup: 12/21/26 6:37 PM | Last Drive backup: Yesterday, 6:37 PM |

## 7. Behaviour

- **Search:** results use the same row component with a breadcrumb (‘Library and data > Import’).
- **Motion:** tile to screen uses a shared element on the cookie and title, with a fade fallback under reduced motion.
- **Accessibility:** headings are marked; TalkBack order is header, status, groups; at 200 percent font scale tiles go to one column and nothing clips.
- **Insets:** the overview shows all six destinations without scrolling on a 360 by 800 dp screen.

## 8. Acceptance checklist

1. Roborazzi screenshots for the overview and every category: light and dark, three presets, font scale 1.0, 1.5 and 2.0, plus a pseudo-locale.
2. Konsist rule: settings screens use only the `TempoSettings*` components for rows, groups and headers.
3. Lint: no hardcoded `Text` literals, no raw colors or shapes, no icon button under 48 dp in the settings package.
4. Layout test: every row is at least 64 dp and within 4 dp of its content-based height (no phantom padding).
5. No hard clip above the bottom inset on any scrolling screen.
6. One section-header style and one status-chip component used everywhere, including About.

## 9. Migration order

1. New components in `:core:designsystem` (`TempoSettingsHeader`, `TempoSettingsRow`, `TempoStatusChip`) and the segmented group.
2. Overview with Tracking health hero.
3. Music tracking (health first, then moved settings).
4. Connections and sync, with the Spotify connect screen.
5. Library and data.
6. General.
7. About and community.
8. Align the Appearance screen.
9. Reuse the header, row and chip vocabulary on Profile and Home cards.
10. Delete the old components and update the lint and Konsist baselines.

## 10. Component contract

Use the settings components in `:core:designsystem`. The app resolves each
category through `SettingsSection` and passes its icon and swatch to the header.
Tracking uses aqua, General lilac, Connections sky, Library amber and About
rose. Appearance keeps its palette icon and sky tone. The static header
scrolls away with the list. Rows omit leading icons unless they identify
distinct destinations throughout a group.

Use `TempoSpacing.small`, `medium`, `large` and `section` for 8, 12, 16
and 24 dp. Keep specialized dimensions in `TempoSettingsTokens`.
`TempoSettingsGroup` clips its children to the outer shape. Each child
provides a small inner radius and the group owns the space between rows.
A switch has a single accessible action on the row. A status chip is
informational. Localize its label and announce it once.

Use minimal heights and allow wrapping when a translation or larger type
needs space. At 200% prioritize access to all text over fitting the overview
in one viewport. The shared motion policy must respect reduced motion.
Each UI change includes the debt counters and a reviewed pair of captures.
