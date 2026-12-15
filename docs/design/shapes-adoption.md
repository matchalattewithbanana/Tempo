# Shape migration

Prepared first category batch, based on main `11cf677`. Rebased onto the verified corrected metrics baseline. Explicit fixed tokens preserve the semantics of existing literal shapes apart from the documented snapping; adaptive `TempoShapes.resolve` and `MaterialTheme.shapes` remain unchanged.

| Literal | Token |
| --- | --- |
| 4dp | radius4 |
| 6/8/10dp | radius8 |
| 12/14dp | radius12 |
| 16dp | radius16 |
| 22/24dp | radius24 |
| 50 percent | pill |

Leave `dimens.*`, asymmetric shapes, dynamic/animated geometry and unreviewed radii untouched. A 50dp radius is not 50 percent. The first mergeable batch replaces literal constructors in CoachMark, TempoMenu and SettingsDialogs. The remaining 55 replacements are preserved in the ancestor commit `9df4ebc` for follow-up batches; their legacy wildcard imports and import comments must be corrected without weakening formatting rules. Dynamic and unreviewed radii stay unchanged. Do not change adaptive shapes to fixed shapes.

Baseline: 424 → 413 raw rounded-shape calls on the reference revision. Verify after rebasing. Run existing quality/compile and Roborazzi checks, re-record affected goldens and review light/dark diffs before landing. No new CI checks.

The category exceeds 250 changed lines if migrated at once; use small same-category batches to respect the PR budget. Do not open while the queue is full.

## Validation record

The draft formatter generated commit `6458e71`. Bot-triggered run 49585099999 requires approval and did not execute validation. This documentation update requests normal PR validation on the formatted source; existing checks remain mandatory. Existing Settings About screenshots do not cover the migrated controls. Targeted light/dark screenshots have not been captured.

- CI 49585825251 passed all required checks on the prior base. Rebased after Stats landed; 11 shape reductions preserved, fresh CI required. No targeted screenshot diff was produced.
