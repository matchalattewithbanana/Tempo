# Audio features shape adoption

Reference main: `28fc6a7`. Replace six fixed 4dp and 16dp constructors across audio feature summary, tags, progress bars and period insight cards with identical shared tokens. Preserve the existing 30dp circular geometry, all colors, text and layout. Expand the two legacy wildcard imports explicitly; formatting may expand the diff.

Raw shape count: 397 → 391. Existing CI and CodeQL must validate. Targeted screenshot capture and local Android Gradle are unavailable.

Formatter commit `39198c4` retained (122 changed lines before this note). Its CI 49622245049 and CodeQL 49622245161 runs required approval and did not execute. Revalidate this formatted revision through a normal contributor commit.
