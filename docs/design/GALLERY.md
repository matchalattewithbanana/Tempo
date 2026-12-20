# Debug component gallery

Open `GalleryPreview` in Android Studio with the debug variant. Use interactive mode
to edit a query, change selections and open the sheet or confirmation dialog on
the feedback page. The gallery uses sample data and reduced motion.

## Screenshot review

On a CI runner, record one preset and tone at a time. Routine test runs exclude
the gallery to keep the render cost bounded.

```sh
./gradlew :app:recordRoborazziDebug --tests 'me.avinas.tempo.gallery.DesignSystemGalleryTest' \
  -Ptempo.gallery=ABYSS -Ptempo.galleryTone=DARK --max-workers=1
```

Use an exact `AppearancePreset` enum name and one of `DARK`, `LIGHT`, `SYSTEM` or
`OLED`. System tone follows the test device. Each batch renders five pages at
100%, 130% and 200% font scale into `app/src/test/screenshots/gallery/<preset>/<tone>/`.
Review the 15 images for clipping, contrast, selected and disabled states and
text wrapping before accepting baselines. Use `:app:verifyRoborazziDebug` with
the same options to compare. The screenshots capture initial states only.
Check modal windows and state transitions interactively.
