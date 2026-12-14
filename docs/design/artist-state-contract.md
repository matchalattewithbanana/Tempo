# P2: Artist request boundaries

Explicit artist loads cancel the preceding job, invalidate its generation, and clear previous identity, percentile and editor UI. Duplicate active loads are ignored. Percentile failures no longer replace primary load success; stale quiet image reloads cannot overwrite a newer artist. Cancellation propagates. One state regression test added. Existing rename/split/metadata mutations are unchanged and full Android concurrency tests remain pending.
