# Merge search dialog shape adoption

Rebased onto `76a094c`. Migrate 16 shapes in album, artist and track merge search dialogs: preserve exact 4/8/12dp, snap 14→12 and 10→8 per adoption table. Keep selection, search, confirmation and merge callbacks unchanged. Explicit imports and optional root modifiers. TrackSearchItem becomes internal within the app module.

Independent baseline 357→341. Reconcile against current main before submitting. GitHub Actions validation and targeted before/after screenshots required; not yet verified.

Restored delegated-state imports and split long warning text. Spotless formatter commit `0fd9191` retained; bot-triggered runs 49731810843 and 49731810814 did not execute (action required). Fresh maintainer-triggered validation requested.
