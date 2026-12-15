# Last.fm shape adoption

Reference main: `b7fdefc`. Replace the 12dp connect button and recommended-tier badge with the identical `TempoShapes.radius12` token. Use explicit imports instead of legacy theme wildcards. No behavior, sizing, copy or geometry change intended.

Raw shape count: 399 → 397 on the reference revision. Reconcile with other merged shape batches. Existing CI verifies compilation and architecture; targeted screenshots remain outstanding. No additional gates.

Formatter commit `9bef2f0` preserved; bot-triggered CI 49606051766 and CodeQL 49606051318 required approval. Rebased onto merged Shapes II; fresh CI and CodeQL requested. Formatting expanded the diff beyond 250 lines.
