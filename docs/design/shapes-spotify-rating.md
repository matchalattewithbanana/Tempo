# Shape adoption: Spotify and rating controls

Reference main `9be89bd`. Batch 15 exact geometry replacements: Spotify login 4, Spotify settings 5, app rating sheet 6. Keep non-token and asymmetric shapes unchanged. Explicit imports, default root modifiers and legacy formatting cleanup; no intended changes to actions or appearance.

Raw shape count 372 → 357 after #199 merged. Existing CI and CodeQL validation required. No targeted image verification yet; local Android Gradle unavailable.

Automatic formatter corrections in `575394b` retained (317 changed lines in total). Initial CI 49690605498 failed formatting; formatter-triggered CI 49690879917 and CodeQL 49690879888 required approval and did not execute. Fresh validation requested; no checks relaxed.

CI 49691159554 and CodeQL 49691159581 passed on `8299997`. Rebased with only the architecture ledger overlapping; fresh validation required.
