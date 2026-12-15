# Supported apps shape adoption

Reference main: `21356ed`. Migrate the content override row (10dp → 8dp), add-app search container (12dp unchanged) and app selection row (8dp unchanged) to shared shape tokens. The 10dp snap follows the documented policy. No changes to app filtering, persistence, duration rules or click behavior.

Raw shape count: 386 → 383. Existing CI and CodeQL must pass. Targeted screenshots and local Android Gradle are unavailable; the 10dp → 8dp visual change remains unverified on device.

Formatter commit `1dfba60` retained (133 changed lines before this note). Bot-triggered CI 49657860680 and CodeQL 49657860287 required approval and did not run. Fresh validation requested on the same branch.
