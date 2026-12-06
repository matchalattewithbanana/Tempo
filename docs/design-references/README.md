# Design references

Use the [Android & Material UI Kit](https://www.figma.com/community/file/1520550877582063019/android-material-ui-kit) as the design reference for Tempo. Apply the kit wherever it fits Tempo’s workflows and existing Compose components, starting with Profile and album metadata editing. Use the kit as a reference for navigation, responsive layout, typography, shape, state, and accessibility across the app.

The supplied reference archive is `Android & Material UI Kit (Community).fig.zip`. SHA-256: `30badc8d8a9923885783ce45b1dd107279d490ab5170d9ac7abe0916ec108422`.

## Applicable asset inventory

The supplied archive contains an editable canvas and 191 raster images (131 PNG and 60 JPEG). The canvas names Material Symbols Rounded, app bars, cards, lists, filter chips, outlined fields, dialogs, sheets, search, navigation rails, progress indicators, and snackbars. A visual pass reviewed all 191 raster entries. See the raster audit below for which groups fit Tempo and what needs source verification.

| Kit role | Tempo surface | Adoption |
| --- | --- | --- |
| Material Symbols Rounded · Share | Profile, Stats, History, Song and Artist Details, Spotlight, Share Canvas | Unfilled action icon with each screen’s existing localized label |
| Material Symbols Rounded · Settings | Profile, Home | Unfilled glyph on the existing Settings action |
| Material Symbols Rounded · Search | Album and merge search, Stats, History, Settings, Supported Apps | Unfilled glyph, decorative where the field supplies the label |
| Material Symbols Rounded · Filter List (upstream companion glyph) | History | Filter action reuses the existing active-state styling and accessibility description |
| Material Symbols Rounded · Home, Leaderboard, History | Bottom bar, rail | Home and Leaderboard fill on selection. History uses one glyph because the source paths are identical. |
| Top app bar, tonal icon button, section headings | Profile, Home | Compose controls and Tempo theme |
| Outlined fields, modal dialog, feedback | Album metadata | Keyboard progression between fields, shared busy progress, live lookup and save feedback, and theme error roles |
| Selection cards, buttons, and retry | Album cover picker | Grouped provider choices, distinct retry semantics, and shared progress. Confirmation remains the point that applies a cover. |
| Segmented choices and labeled switch | History filters | Scrollable filter sheet, grouped time ranges, a single skip switch target, and an accessible applied-filter state |
| Period selection | Home, Stats, Spotlight | Home and Stats use a single Material menu with the selected period in the button. Spotlight uses connected choices. |
| Material Symbols Rounded · Expand More and Check | Home and Stats period menus | Official 24 px Google Fonts vectors mark the menu and selected option. [Expand More](https://fonts.gstatic.com/s/i/short-term/release/materialsymbolsrounded/expand_more/default/24px.svg) · [Check](https://fonts.gstatic.com/s/i/short-term/release/materialsymbolsrounded/check/default/24px.svg) |
| Filter chips and progress | Profile | Wrapping badge categories and determinate progress semantics |
| Search and feedback | Stats | Persistent field label and polite load-error feedback |
| List groups and radio selection | Settings | Compose headings and selectable radio rows |

The symbols use Google's Apache-2.0 source SVGs at revision [10ecc147](https://github.com/google/material-design-icons/tree/10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7/symbols/web). Tempo's drawables preserve the source paths and translate their viewport to Android's coordinate convention. The license and attribution are included under `app/src/main/assets/licenses`.

## Raster audit

The 191 entries were reviewed as four contact sheets, in ZIP order. They include multiple sizes of the same artwork.

| Group | Finding for Tempo |
| --- | --- |
| Illustrated avatars | Could fit an opt-in avatar gallery. Tempo already uses a user photo or an initial, and this kit export does not identify the illustrator or a separate asset license. |
| Neutral placeholders | The geometric placeholders are possible empty-image references. Tempo already has content-specific artwork fallbacks that follow the theme. |
| Album and podcast examples | The sample covers are examples of media content. Tempo displays the artwork for the user's actual library. |
| News, payment, and product logos | These examples illustrate branded use cases outside Tempo's current screens. |
| Photos, wallpapers, maps, screenshots, and QR examples | These demonstrate content or platform UI. Tempo's share canvas uses its own backgrounds and artwork, and Desktop Link generates its own pairing codes. |

The editable canvas links the inspected representative avatar to `3d_avatar_2` and two neutral placeholders to `placeholder-1`. Those layer names make the examples findable without copying the raster files into the app.

The archive provides hashed raster filenames and a canvas, but no separate raster attribution manifest. Figma documents a general CC BY 4.0 policy for free Community files. The creator and terms for the exact listing and the embedded examples could not be confirmed from the accessible listing, so this pass did not add raster resources. [Figma Community licensing](https://help.figma.com/hc/en-us/articles/360042296374-Figma-Community-copyright-and-licensing)

## Remaining destination checks

| Destination | Kit reference and next visual check |
| --- | --- |
| Appearance | Grouped lists and selection controls. Expandable section titles expose heading semantics. Check preview and selected state for each theme option on device. |
| Launcher Logo Picker | Selectable cards. The grid exposes a selection group, and each card reports its selected state. A snackbar reports failed changes. Check labels and selection with TalkBack. |
| Update Center | Progress and status. Download progress stays in context, and errors stay visible below the scroll content in a polite live region. Check announcements on device. |
| Backup & Restore | Active local and Drive operations use Tempo’s shared progress indicators. Check action hierarchy and interruptible states on device. |
| Supported Apps | Lists, switches, and dialogs. Duration and content choices use one selectable radio row per option. Check app names, focus order, and toggle semantics on device. |
| Background Protection | Setup step labels expose headings. Check instructions and Android permission handoff on device. |
| Last.fm Import | Text fields, progress, and validation. Check idle, running, and failure states. Import errors use a polite live region. |
| Spotify JSON Import | File action and progress. Check picker return, progress, and completion feedback. Import errors use a polite live region. |
| Deezer Import | Text fields and feedback. Check validation and retry. Import errors use a polite live region. |
| Apple Music Import | File action and progress. Check picker return and import status. Import errors use a polite live region. |
| YouTube Music Import | File action and progress. Check picker return and import status. Import errors use a polite live region. |
| Musicolet Import | File action and progress. Check picker return and import status. Import errors use a polite live region. |
| Extension Import | File action and progress. Check picker return and import status. Import errors use a polite live region. |
| Desktop Link | Pairing uses shared progress and marks connection errors for polite announcements. Check scanner, manual pairing, and paired-session feedback on device. |
| Enrichment Report | Active scans show indeterminate progress until a track total is available. Coverage remains determinate. Check cancel and completion announcements on device. |
| Your Data | Expandable cards expose state and a button role. Diagnostics use shared loading and polite failure feedback. Check expansion and confirmation hierarchy on device. |
| Song Details | App bar and cards. Check artwork fallback, primary action, and accessibility heading order. |
| Artist Details | App bar and lists. Check artwork fallback and navigation to albums and songs. |
| Spotlight | Cards and progress. Check motion preference and readable story controls. |
| Share Canvas | Toolbar and bottom sheets. Check editor controls and asset-picker selection. |

The checks above are a source audit follow-up. Adaptive rendering, focus, TalkBack, and large-text behavior require device verification.
