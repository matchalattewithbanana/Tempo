# Desktop link control shapes

Reference main: `128f23e`. Migrate the desktop download button (12dp) and manual connection text field (8dp) to identical fixed shape tokens. Expand legacy wildcard imports and wrap long lines. Preserve pairing, authentication, clipboard and navigation behavior.

Raw shape count: 374 → 372. Existing CI and CodeQL validation pending; targeted desktop-link screenshots unavailable. No new checks or release changes.

Formatter commit `2b04154` preserved. Bot-triggered CI 49681559159 and CodeQL 49681559014 required approval and did not execute. Rebased after #198 without overlapping files; fresh validation required.
