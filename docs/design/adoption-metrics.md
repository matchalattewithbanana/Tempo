# Design-system adoption metrics

Reference: main `1bcd80c`. Candidate baseline derived from the committed TSV and inspected source; confirm with the existing architecture JVM test before merging.

| Metric | Previous | Corrected candidate |
| --- | ---: | ---: |
| Raw hexadecimal colors | 1085 | 235 |
| Raw rounded shapes | 428 | 428 |
| Raw tween motion | 80 | 61 |

Color correction removes 850 occurrences from an explicit file allowlist: palette definitions, fixed export art, Spotlight story/card art and canvas background/swatch palettes. Ordinary editor controls (CanvasCard, CanvasText, InlineTextEditor), other UI, and all other ratchets remain counted. Do not add general-purpose UI files to this list. If ordinary controls are introduced into an exempt art file, separate the palette into a dedicated art file.

Motion correction removes 19 direct `infiniteRepeatable(tween(...))` animation arguments, including named arguments and qualified calls; finite transitions remain counted. This does not change animation behavior.

## Migration sequence

- Appearance #183 has landed. Keep #185 draft until the corrected baseline is validated.
- Correct and verify this baseline before category-wide migrations.
- Shapes, typography, effects motion, semantic colors, then shared components. Preserve fixed dimensions and chart-specific type.
- Keep a maximum of two open PRs, one queued; aim for <=250 changed lines per new PR, with same-branch corrections and verified goldens/diffs.
- Run `./gradlew spotlessApply detekt :app:compileDebugKotlin` locally where possible; otherwise use draft formatter and existing CI. No additional gates.
- Report actual before/after counters, CI IDs and screenshot diffs per PR.
