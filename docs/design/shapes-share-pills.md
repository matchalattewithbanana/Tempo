# Share artwork pill adoption

Reference main: `ff51ee4`. Replace five identical 50% rounded shapes in milestone and song share cards with `TempoShapes.pill`. Preserve artwork-specific radii, dimensions, palette and behavior. Expand layout wildcard imports explicitly.

Raw shape baseline: 391 → 386 on the reference revision; reconcile after other batches merge. Existing CI and CodeQL must pass. Targeted screenshots and local Gradle unavailable.

Formatter commit `a863f19` retained. Bot-triggered CI 49641672811 and CodeQL 49641672677 required approval and did not execute. Fresh validation requested on the same branch; no quality rules changed.

CI 49642398073 and CodeQL 49642398178 passed on the previous base. Rebased after Audio Features merged; the only overlapping file was the baseline ledger. Five replacements preserved; fresh validation required. Formatting expanded the diff beyond the preferred size.
