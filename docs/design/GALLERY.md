# Debug component gallery

Open `GalleryPreview` in Android Studio with the debug variant. Use interactive mode
to edit a query, change selections and open the sheet or confirmation dialog on
the feedback page. The gallery uses sample data and reduced motion.

## Screenshot review

For pull requests that change the gallery or its tests, CI captures the 24 ABYSS
dark samples with one worker. Download `tempo-gallery-review` to inspect them.
These images stay under the build directory. CI never accepts new references.

For a separate review batch, record one preset and tone at a time. The gallery
property restricts the run to gallery tests. Omit it for normal verification.

```sh
./gradlew :app:recordRoborazziDebug \
  -Ptempo.gallery=ABYSS -Ptempo.galleryTone=DARK --max-workers=1
```

Use an exact `AppearancePreset` enum name and one of `DARK`, `LIGHT`, `SYSTEM` or
`OLED`. System tone follows the test device. Each batch renders five pages plus the open sheet, confirmation and busy dialog at
100%, 130% and 200% font scale into `app/src/test/screenshots/gallery/<preset>/<tone>/`.
Review the 24 images for clipping, contrast, selected and disabled states and
text wrapping before accepting baselines. Use `:app:verifyRoborazziDebug` with
the same options to compare. Check transitions, back behavior and focus return interactively.
