# Settings shape evidence

Actual ContentOverrideItem before #195 (`21356ed`) and after (`59f3939`), rendered using the same Roborazzi fixture, SDK 35, 360dp width, fixed dark/light tones and reduced motion. [Capture run 49665397545](https://github.com/matchalattewithbanana/Tempo/actions/runs/49665397545), artifact 16938618865.

| Tone | Dimensions before/after | Changed pixels |
| --- | --- | ---: |
| Dark | 360 × 168 | 188/60480 (0.311%) |
| Light | 360 × 168 | 106/60480 (0.175%) |

Independent PNG comparison and visual review found all changed pixels confined to the outer 10px strips of the row bounds, consistent with the intended 10dp→8dp radius adjustment. No changes to text, icons or interiors. The subtle light-theme row fill predates the migration.

Reviewed after-image SHA-256:
- Dark: `c69bdddf8070ac96ed3ac25abf0b21258b6e823bf1db6ef0621367f37efea184`
- Light: `f1b65cc9b9f1d0a0200c22403489563698a37aa7d7bf309d8a3170094d98a387`

Both checksum-verified PNGs were imported in `b547ac0`. This revision moves the fixture into the existing Roborazzi suite, preserves both imported blobs, and removes the temporary workflow. CI must verify both references against the actual control before merge. No new required check or automatic reference approval.
