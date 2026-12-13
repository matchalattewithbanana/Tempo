# Native UI technical audit — December 5, 2026

Baseline: `2ad7bcb41759fd11a04433c58d057a27144601cc`. Scope: Home, Stats, History, Profile, primary navigation (bar, dock and rail), shared loading states, artwork and motion. This is a source audit, not a screenshot or runtime certification. No Android build or CI was requested. PRODUCT.md and DESIGN.md were not found in the repository tree; existing Compose code and Material 3 roles are the incumbent design reference. README screenshots are not established as current regression goldens.

## Platform verdict

Native architecture passes the source-level conformance check: Material 3 components, labeled tabs, adaptive rail, system-bar handling, semantic color roles and motion policy. Actual predictive Back behavior, TalkBack order, IME layout, cutout and hinge behavior are not certified.

| Dimension | Provisional score /4 | Evidence |
|---|---:|---|
| Accessibility | 3 | Shared loading semantics, labeled icon buttons; fixed row heights and untranslated descriptions need review |
| Performance | 2 | Lazy lists, bounded images, shared policy; redundant loading UI and remaining continuous effects |
| Appearance/theming | 3 | Material roles, dynamic palette, explicit contrast helper; actual light/dark contrast not measured |
| Platform conformance | 3 | Native navigation and search; measured host insets coexist with redundant local padding |
| Adaptivity | 3 | Width caps and wide rail; fixed-height row and toolbar clearance need large-font/landscape tests |
| Total | 14/20 | Good, address weak dimensions; provisional only |

## Findings and acceptance criteria

| Severity | Location at baseline | Evidence and impact | Action / acceptance |
|---|---|---|---|
| P1 | `ui/stats/StatsScreen.kt:259–286,380–382` | Initial loading produces both shared skeleton and central spinner; two visual indicators for one state. | Keep shared skeleton for empty initial load; keep existing results on refresh; use pagination indicator only for pagination. Verify empty/error/search states and a single initial loading announcement. |
| P1 | `ui/navigation/AppNavigation.kt:187–201`; `ui/home/HomeScreen.kt:180`; `ui/stats/StatsScreen.kt:185,433`; `ui/history/HistoryList.kt:200`; `ui/history/HistoryScreen.kt:208–213` | Host measures bottom bar and wide strip, but pages additionally reserve 116–180dp and snackbars 100–160dp. Likely excessive blank space or high snackbar placement; exact viewport impact requires rendering. | Define one owner of navigation clearance; retain only local content spacing. Test all navigation styles, absent/present compact strip, rail, gesture and three-button system navigation. |
| P1 | `ui/history/HistoryRows.kt:193–218` | Fixed 52dp column contains timestamp and 48dp delete button. Both children cannot fit naturally at standard or enlarged text sizes. | Remove restrictive fixed height; preserve 48dp delete target, clear separation and readable timestamp. Test 1.0, 1.3 and 2.0 font scales. |
| P2 | `ui/effects/TempoExpressiveEffects.kt:136–187,200–225` | Optional ambient animation redraws two gradients continuously; entrance animations run for composed items. Render-phase reads, caching and safety policy are already good; actual GPU/frame cost is unknown. | Measure with effects off/on at 60/120Hz. Avoid removing user customization without data; verify inactive screens and scrolling do not sustain unnecessary animation. |
| P2 | `ui/stats/StatsItems.kt:41–46`; `ui/history/HistoryRows.kt:104`; `ui/history/HistoryList.kt:614` | English play-count string and artwork descriptions bypass string resources; descriptions repeat title read by adjacent row text. | Use existing localized plural/string resources; decorative artwork should follow Stats image semantics when adjacent text conveys identity. Validate TalkBack in a non-English locale. |
| P2 | `ui/stats/StatsScreen.kt:185,192–203,400–417`; `ui/history/HistoryList.kt:200`; `ui/history/HistoryScreen.kt:248–291` | Fixed top list offsets coexist with status-bar-padded overlay search/header. Potential clipping or excess space with cutout, keyboard and large font; not a reproduced overlap. | Measure header clearance or use the existing native scaffold pattern. Check sticky selector, search focus and IME in portrait/landscape and split screen. |

No P0 was established. Three P1 and three P2 findings, with risks distinguished from observed source defects. Existing issue #98 is the performance umbrella; #103 and #107 cover relevant Home and browsing state work, and #16 tracks manual visual checks. Do not close those issues on source evidence alone.

## Consistency checklist — focused Stats loading correction

Family: Home, Stats, History (primary listening destinations); Profile is a separate identity surface. Reference: Home initial load and History list initial load. Each of the three primary pages has a shared layout-matched skeleton. Stats alone additionally overlays a central spinner for the same initial load among the inspected primary screens. Shared pieces take precedence over a private duplicate. Preserve Material roles, existing list and filters, search, retry, pagination, scroll behavior, and artwork settings. Do not create components, change the theme, adjust unrelated spacing or remove customization. Keep existing pull-to-refresh and pagination feedback. For a loading state with retained results, leave rows visible; an initial empty load uses only the existing shared skeleton. This is a small existing-page change, not a new design or broad navigation refactor.

## Verification gates

Use one source check and a device pass once a build is authorized: loading and error states, 320dp compact phone, landscape, medium/expanded window, light/dark/dynamic palettes, font scale 1.3 and 2.0, TalkBack, predictive Back, IME, all three navigation styles, artwork off/on, motion off/on and power saver. Measure frame timing, allocations, startup and battery under identical fixtures. Independent checker unavailable in this session; author source review is not independent verification. No screenshots, rendered contrast measurement, or physical-device tests were performed.

## Follow-up source corrections

The navigation host remains the single owner of actual bar/rail/compact-player clearance. Home, Stats and History now retain 16dp local bottom list spacing; snackbars retain 8dp instead of another bar-sized offset. Stats and History place the existing top/search header above the weighted scroll body, replacing fixed top offsets with real layout constraints. The sticky Stats tab selector therefore stays within the content viewport rather than pinning beneath a header overlay. The History timestamp/delete stack uses natural height with a 4dp gap and retains the 48dp delete target. Two adjacent-title artwork descriptions were removed as redundant decorative announcements, matching Stats. No new components, theme tokens, navigation styles or data behavior introduced. Verify first-frame navigation clearance, IME, font scaling, scroll positions, pull-to-refresh and light/dark appearance on device; source changes are not runtime certification.

## Focused follow-up audit — baseline fdfa679

Rechecked Stats ranked/featured rows, controls, navigation ownership, the theme, motion policy and effects. Existing Stats standard row is the reference for the duration position (the two ranking layouts form the focused family). No root PRODUCT.md or DESIGN.md found. Source-level native conformance remains positive: MaterialExpressiveTheme, semantic surface roles, adaptive rail selection, system bar icon appearance, and policy-controlled effects. The version catalog declares Compose BOM 2026.11.01; existing Expressive opt-ins are preserved, without claiming resolved dependency or runtime conformance.

| Priority | Location | Evidence / impact | Acceptance |
|---|---|---|---|
| P1 | StatsItems.kt:70–120 | Featured row allocates a separate non-weighted duration pill alongside 80dp artwork and title. Regular row already puts duration below the title. Long units, narrow windows and large fonts can squeeze the featured title. | Keep hero hierarchy and artwork setting, move duration into the text column, allow subtitle to wrap; verify 320dp, 600dp, 2.0 font scale, localized units and artwork off/on. |
| P2 | StatsItems.kt:171–175 | Rank text has fixed 36dp width, including at large font scale and ranks with many digits. | Keep the existing minimum alignment width but let rank expand; verify rank 1, 100, 1000 and five-digit rank with enlarged text. |
| P2 | AppearanceRuntimePolicy.kt:65–89 | Animator-enabled state refreshed on lifecycle and power broadcasts, not on direct system animator-scale setting changes while resumed. | Verify live changes, policy updates and resource release; use existing motion scheme rather than adding unrelated animation timings. |
| P2 | AppNavigation.kt:185–204 | Adaptive rail selection uses width; compact-height landscape and keyboard interaction need separate validation. | Test compact-height landscape, resize and IME with all user-selected navigation styles. |
| P2 | TempoExpressiveEffects.kt:136–225 | Continuous ambient drawing and per-item entrance are still opt-in and gated; no actual GPU/thermal measurement yet. | Compare identical on/off workloads, foreground and background, and keep effects preferences until measured. |

No additional P0 finding. Focused score is not a new whole-app score; earlier provisional 14/20 remains a historical baseline, not a rendered certification. No device screenshots, independent checker, dependency resolution or contrast measurement. Existing issues #16, #98 and #107 cover these findings; no duplicate issue created.

### Small-change checklist (Stats ranked rows)

- Keep clickable Material Surface, current theme colors/shapes, semantic content colors, emphasized hero title and existing artwork/downsampling controls.
- Use the regular row's full-width text-column duration position as reference, retaining the hero's secondary-container pill and current local spacing. This is a layout decision, not an official M3 token prescription.
- Preserve exact duration formatter, localized strings, rank order, callbacks and decorative artwork semantics.
- Remove restrictive rank width; use existing 36dp as minimum rather than fixed width. Do not introduce a new component, dependency or appearance preset.
- Verify source consistency separately from later rendered acceptance at compact widths, enlarged fonts, light/dark/dynamic schemes, and TalkBack. Author review does not substitute for an independent checker.

## Follow-up: live motion, window height and Appearance Studio

- Live Android animator-duration-scale observation uses a main-thread ContentObserver, a direct settings read with ValueAnimator fallback, and unregisters when the theme leaves composition. Existing power, thermal, lifecycle and user preference restrictions remain. Device notification delivery and system-setting permission fallback remain to be tested.
- Navigation now supplies both measured width and height to the shared layout policy. Material compact height (<480dp) can select the existing collapsed rail if width is at least 480dp and exceeds height. The extra width guard is Tempo's own conservative choice, not a Material navigation prescription. Portrait width classes and route/back-stack ownership are unchanged. The existing now-playing strip remains available; very short windows and IME/rail overflow require rendered checks. Seven policy assertions added, unexecuted.
- Appearance Studio font cards now use selectable radio semantics, one selection group, an explicit disabled state while saving and a 48dp minimum target; existing labels, shapes and 1/2-column adaptive layout remain. Preset disclosure adds the same localized expanded/collapsed state used by existing AppearanceSection. No new component, color token, preset, dependency or motion style introduced.
- Verification scope: source only. Existing MaterialExpressiveTheme, AppearanceSection and shared layout policy were the references. Verify compact landscape, split screen, 2.0 font scale, TalkBack, live animation setting changes, saving/error states, light/dark/custom palettes and now-playing strip. No independent checker, compilation, emulator or hardware evidence. No builds, CI, releases or version changes.

## Insight data integrity and surface consistency

PeakTimeVisualizer previously replaced sparse observed hourly counts with a synthetic Gaussian curve. Removed that fallback; absent hours remain zero, repeated hour entries are summed, and negative counts are clamped. Existing peak label and curve styling remain; empty data and peak-label consistency need caller-level verification. Mood, binge and feature gauge backgrounds use Material surface container roles instead of translucent white; the valence gradient uses its existing accent rather than white. These are source corrections, not measured contrast certification. Verify sparse/empty/dense distributions, light/dark/custom palettes and large fonts on device. No build or release.

## Home trend interaction follow-up

- `78c8d55` keeps Long millisecond buckets through HomeScreen/HeroCard, using Float only for geometry. Selected index drives the summary; the existing Previous/Next accessible reader now uses displayStatsDuration and chosen unit/precision. The chart detects horizontal drags and uses drawWithCache for paths, brush and stroke. Single-point series now draws a visible point. Existing Compose interaction fixture checks index selection. Device gesture arbitration, actual draw allocations and boundary clipping remain unverified.
- Peak insights require observed positive counts in valid hours. The visualizer returns existing no-data text for empty distributions, preserves supplied peak ties but corrects mismatched highlights, closes fill at the line's zero baseline, and separates the peak label from axis ticks. Uses system 12/24-hour formatting. Check long localized times and enlarged text in rendered UI; five tick labels may still need responsive layout.
- Source review only. No Kotlin/Compose test execution, independent checker, Android build, CI or release. Chart accent uses existing Material primary role rather than fixed TempoSecondary. This is a theme consistency decision, not measured contrast certification.

## Settings listening-history accuracy dialog

Source baseline: `59e68656d978b7ca2db59a6a1eb602a5519890a8`. Scope: the audit and repair dialog in `SettingsDialogs.kt`, with Settings' language dialog and Appearance Studio's labeled checkbox row as local references. The dialog uses Material 3 components and the app's color roles. This is a provisional source audit of one surface.

| Dimension | Score | Source finding at the baseline |
|---|---:|---|
| Accessibility | 2/4 | The backup checkbox and its explanation are separate nodes. The checkbox owns the action without a label tied to its semantics. |
| Performance | 3/4 | The result is a short conditional column. Database work is delegated to suspend maintenance calls. Frame timing remains unmeasured. |
| Appearance and theming | 3/4 | Material 3 dialog, text and controls use the active theme. Rendered contrast remains unmeasured. |
| Platform conformance | 3/4 | Native modal and dismiss handler are present. Zero results offer both Close and Cancel. Error recovery requires reopening the dialog. |
| Adaptivity | 2/4 | The body contains multiple paragraphs and a consent row with no explicit scroll container. Short windows and enlarged fonts can make the consent text difficult to reach. |
| Total | 13/20 | Provisional score for this dialog before correction. |

- P1 · Backup consent. Match the existing labeled checkbox pattern. The full row owns the checkbox action and label, with at least a 48 dp target. Each repair checks and clears live consent before dispatch, so a second action cannot reuse it before the buttons refresh.
- P1 · Height constraints. Make the body scroll while the dialog actions remain reachable. Verify a short landscape window and font scales 1.3 and 2.0.
- P2 · Action and state feedback. Keep a consistent dismiss action, show Retry after a scan error and keep repair actions out of loading and error states.
- P2 · Localization. Use Android string and plural resources for counts, outcomes and confirmation. Verify wording in a locale with plural distinctions and longer text.

Material control roles and backup confirmation are the conventions for this change. Verify TalkBack label and state, keyboard focus order, semantic light/dark contrast, loading/error/success actions, and the full confirmation text on a device. Source checks cover the declared semantics and action wiring. They cannot establish actual clipping, focus restoration or frame timing.


### Phase 44 — targeted accessibility controls

Verified on main 3a31829 before editing: AlbumMergeSearchDialog clear icon had null description; its close button was 32dp. Last.fm error dismissal and restore reminder dismissal were 24dp; Spotlight and momentum share buttons were 36dp and 32dp. All five explicitly sized targets now occupy 48dp with smaller glyphs retained; clear/dismiss names are resource-backed. Spotify Client ID already has persistent label plus supporting text, so no redundant change. Shared SettingsOption announces button role; SettingsSwitch remains a single row toggle action, with decorative check/close thumb icons and platform semantic toggle haptics. Engagement ring exposes one localized labeled percentage rather than an isolated numeral. Added Compose regression fixtures for role, action count, toggle state and labeled gauges. Source changes only; Android compile, accessibility tree, screen reader, font scaling and visual acceptance are not yet validated. Other generic clickables, chart semantics, contrast and focus order remain open; no conformance claim.


### Phase 45 — targeted theme consistency

Source baseline main 0e7aa63. DeepOceanBackground already follows LocalTempoPalette and selected backdrop; no replacement needed. RestoreTopBar, RestoreHeader, RestoreSectionTitle and ExpandableRestoreCard used fixed white foregrounds over live palette surfaces. Use Material onSurface/onSurfaceVariant and outlineVariant, preserving card layout and brand accents. Four restore dialogs adopt surfaceContainerHigh, semantic title/body/action colors, and the live extraLarge shape, matching TempoDialogSurface. Five restore loading indicators use the existing motion-policy-aware TempoCircular/LinearLoadingIndicator; no new loading component. Spotify bright green button and placeholder use existing dark brand foreground rather than white; connecting indicator uses the shared loader. Static brand pair contrast separately checked; no rendered palette contrast claim. Source-only preparation, pending Android compile, device screenshots across light/dark/OLED/custom themes, fonts and reduced motion. More fixed colors/shapes in other screens remain open.

Follow-up at `d7afb8e0`: Spotify's disabled connecting button pairs the active `surfaceContainerHigh` and `onSurface` roles so the shared spinner inherits a readable foreground. `RestoreAppearanceTest` captures the rendered header, section label, and card text under dark, light, and custom-accent palettes with reduced motion enabled.

[CI run 49100561559](https://github.com/matchalattewithbanana/Tempo/actions/runs/49100561559) passed Room schema verification, 1,376 JVM tests, debug APK and instrumentation APK assembly, lint, and browser checks. API 26 and API 35 each passed 151 instrumented tests, including the new pixel check, with two skipped per API and zero failures. Full-screen visual review of restore dialogs, loading states, OLED, and large fonts remains open.

The onboarding restore dialogs now use the shared scrollable dialog surface. The conflict dialog stacks Skip Duplicates, Replace Everything, and Cancel, and the cloud confirmation uses the adaptive action layout. Cloud download, cloud restore, and local import progress share a single modal, with determinate and indeterminate states. The existing conflict-strategy callbacks are preserved.

[CI run 49105436872](https://github.com/matchalattewithbanana/Tempo/actions/runs/49105436872) validated code head `b4a6745e`. All 1,376 JVM tests passed. API 26 and API 35 each passed 154 instrumented tests, with two skipped per API. The restore tests verified OLED screen pixels, cloud confirmation and conflict actions at 200% font scale, and both progress states. API 35 also verified the rendered conflict dialog title color. The first API 35 attempt passed all four restore checks and timed out in the existing profile-modal test. That test passed on retry.

### Phase 46 — localized duration and timestamp labels

Album track lengths and Today's Listening totals use the same clock notation with the current app locale's digits. Tracking limits use localized unit names. History and Drive backup timestamps share relative labels through the first week and use localized dates for older entries. A clock discrepancy over one minute into the future displays the recorded date and time. Calendar-day labels use the device time zone. Stats listening-time unit and precision settings retain their own display policy.
