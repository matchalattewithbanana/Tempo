# Last.fm completion and glass modifier shapes

Reference main: `59f3939`. Five exact-radius replacements: four in Last.fm completion/connected cards and one in the shared glass blur default. Preserve 36dp and 40dp circular artwork geometry, import behavior, colors and blur policy. Expand theme wildcard imports and wrap legacy long expressions.

Raw shape count: 379 → 374 after #196 merged. Existing CI and CodeQL validation required. Targeted screenshots and local Android Gradle unavailable.

Line-length fix `a4e1902` preserved. Rebased after artist dialog adoption; only the baseline ledger overlapped. Fresh validation required. Original CI 49663373465 failed formatting; no check was relaxed.

Formatter commit `b8698c3` preserved after CI 49664699409. Fresh validation requested on the formatted head.
