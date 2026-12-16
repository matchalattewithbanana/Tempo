# Compose screenshot testing

Roborazzi renders the Settings group with fixed appearance conditions. The first
light and dark reference images were reviewed from successful CI run
[49137191951](https://github.com/matchalattewithbanana/Tempo/actions/runs/49137191951),
artifact 16685494872. Both are 360 × 154 pixels.

CI verifies the references instead of recording replacements. Run
`./gradlew :app:verifyRoborazziDebug` locally to check changes. For an intentional
visual change, record using `./gradlew :app:recordRoborazziDebug`, review the image
diff, and commit the new references explicitly. Do not auto-approve visual
changes. The initial two screenshots cover a single Settings group; full-screen,
preset, font-scale and locale matrices remain to be added.

The verified import in run [49140038392](https://github.com/matchalattewithbanana/Tempo/actions/runs/49140038392) retained the exact reviewed blobs in commit `20e94c4e39333e923380f9213fea756203d46f3d`. The temporary import workflow was removed.

## Reference inventory

The test reference directory contains `settings-about-light.png` and
`settings-about-dark.png`, rendered by `SettingsGroupScreenshotTest`, plus
`content-override-light.png` and `content-override-dark.png`, rendered by
`ContentOverrideScreenshotTest`. The latter pair uses checksum-verified reviewed
images from [capture run 49665397545](https://github.com/matchalattewithbanana/Tempo/actions/runs/49665397545).
`ShareCardsScreenshotTest` adds six references under `components/` for artist,
badge, and song share cards in light/SOFT and dark/SHARP. They were imported
from the after-images of [capture run 49773901688](https://github.com/matchalattewithbanana/Tempo/actions/runs/49773901688),
with the artifact checksums verified before import. The reminder-dialog images
from that run are review evidence only, not CI-verified references.
See [Settings shape evidence](../design/settings-shape-evidence.md).
The repository tree at the P0 plan's starting revision (`0330f16`) contains
no older image-based test references. The eight images under `Screenshots/`
are app documentation images. `SpotlightShareSnapshotTest` and the backup and
migration snapshot tests assert data behavior and continue to run in their
existing suites.
