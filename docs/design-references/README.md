# Design references

Use the [Android & Material UI Kit](https://www.figma.com/community/file/1520550877582063019/android-material-ui-kit) as the design reference for Tempo. Apply the kit wherever it fits Tempo’s workflows and existing Compose components, starting with Profile and album metadata editing. Use the kit as a reference for navigation, responsive layout, typography, shape, state, and accessibility across the app.

The supplied reference archive is `Android & Material UI Kit (Community).fig.zip`. SHA-256: `30badc8d8a9923885783ce45b1dd107279d490ab5170d9ac7abe0916ec108422`.

## Applicable asset inventory

The supplied archive contains an editable canvas and 191 raster images (131 PNG and 60 JPEG). The canvas names Material Symbols Rounded, app bars, cards, lists, filter chips, outlined fields, dialogs, sheets, search, navigation rails, progress indicators, and snackbars. The raster images are pending provenance and intended-use review.

| Kit role | Tempo surface | Adoption |
| --- | --- | --- |
| Material Symbols Rounded · Share | Profile, Stats, History | Unfilled action icon with each screen’s existing localized label |
| Material Symbols Rounded · Settings | Profile, Home | Unfilled glyph on the existing Settings action |
| Material Symbols Rounded · Search | Album track search, Stats, History | Unfilled glyph, decorative where the field supplies the label |
| Material Symbols Rounded · Home, Leaderboard, History | Bottom bar, rail | Home and Leaderboard fill on selection. History uses one glyph because the source paths are identical. |
| Top app bar, tonal icon button, section headings | Profile, Home | Compose controls and Tempo theme |
| Outlined fields, modal dialog, feedback | Album metadata | Existing fields, busy progress, live lookup and save feedback, and theme error roles |
| List groups and radio selection | Settings | Compose headings and selectable radio rows |

The symbols use Google's Apache-2.0 source SVGs at revision [10ecc147](https://github.com/google/material-design-icons/tree/10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7/symbols/web). Tempo's drawables preserve the source paths and translate their viewport to Android's coordinate convention. The license and attribution are included under `app/src/main/assets/licenses`.

## Remaining destination checks

| Destination | Kit reference and next visual check |
| --- | --- |
| Appearance | Grouped lists and selection controls. Check preview and selected state for each theme option. |
| Launcher Logo Picker | Selectable cards. Check labels and selected state for each Tempo icon. |
| Update Center | Progress and status. Check update availability, progress, and failure messages. |
| Backup & Restore | Lists, confirmation dialog, and progress. Check action hierarchy and interruptible states. |
| Supported Apps | Lists, switches, and dialogs. Check app names and toggle semantics. |
| Background Protection | Settings rows. Check instructions and Android permission handoff. |
| Last.fm Import | Text fields, progress, and validation. Check idle, running, and failure states. |
| Spotify JSON Import | File action and progress. Check picker return, progress, and completion feedback. |
| Deezer Import | Text fields and feedback. Check validation and retry. |
| Apple Music Import | File action and progress. Check picker return and import status. |
| YouTube Music Import | File action and progress. Check picker return and import status. |
| Musicolet Import | File action and progress. Check picker return and import status. |
| Extension Import | File action and progress. Check picker return and import status. |
| Desktop Link | Fields and confirmation. Check entry, pairing progress, and failure. |
| Enrichment Report | Lists and progress. Check scan and aggregate status readability. |
| Your Data | Grouped list and destructive confirmation. Check action labels and confirmation hierarchy. |
| Song Details | App bar and cards. Check artwork fallback, primary action, and accessibility heading order. |
| Artist Details | App bar and lists. Check artwork fallback and navigation to albums and songs. |
| Spotlight | Cards and progress. Check motion preference and readable story controls. |
| Share Canvas | Toolbar and bottom sheets. Check editor controls and asset-picker selection. |

The checks above are a source audit follow-up. Adaptive rendering, focus, TalkBack, and large-text behavior require device verification.
