# Artist edit dialog shapes

Reference main: `8426252`. Four shape replacements in rename and split dialogs: 12dp, 4dp, 8dp unchanged; 10dp snaps to 8dp. Explicit imports and default root modifiers added. Existing named callers remain compatible. No changes to rename, merge or split operations.

Raw shape count: 383 → 379 after #195 merged. Existing CI and CodeQL validation required. Targeted screenshots and local Android Gradle unavailable.

Formatter commit `3065c9f` preserved. Bot-triggered CI 49659149273 and CodeQL 49659149269 required approval and did not run. Fresh validation requested on the updated main base.
