# P2: Album detail refresh and shared retry notice

Separate initial loading from refresh of an existing album. Ignore duplicate explicit refreshes, but let successful edits and membership mutations supersede earlier reads. Keep edit state on refresh, clear stale errors on success, display lightweight refresh progress. Prevent hidden or busy add dialogs from launching searches. Shared retry notices support disabling the action and explicit 48dp minimum dimensions. A focused state test is included; full Android build, formatter and visual checks pending. No data, schema or release changes.
