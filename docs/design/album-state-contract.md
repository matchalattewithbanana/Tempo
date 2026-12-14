# P2: Album detail refresh and shared retry notice

Separate initial loading from refresh of an existing album. Ignore duplicate explicit refreshes, but let successful edits and membership mutations supersede earlier reads. Keep edit state on refresh, clear stale errors on success, display lightweight refresh progress. Prevent hidden or busy add dialogs from launching searches. Shared retry notices support disabling the action and explicit 48dp minimum dimensions. A focused state test is included; full Android build, formatter and visual checks pending. No data, schema or release changes.

## Shared failure surfaces

The initial Album load failure now uses a reusable TempoFailurePanel with theme contrast, wrapped text, polite accessibility announcement, and the shared retry action. Existing content still uses LoadErrorNotice. Preserve the notice's existing call signature (including trailing lambdas). Fix TempoActionButton to actually apply its precomputed 48dp minimum dimensions to all three variants, with an instrumentation test. Album raw rounded shape count drops 1→0. No new core composables or CI budget changes. Formatter and Android test execution pending.

## Artist and song failure surfaces

Artist and Song details use the same blocking failure panel, retain their existing retry callbacks and navigation behavior, and collect screen/preview state with lifecycle awareness. Existing content layout, audio preview disposal and metadata editing are unchanged. Raw rounded shapes drop by 2 across the two screens; non-lifecycle collections drop from 5 to 0. Dynamic skeleton shapes remain. Android and formatter validation pending.
