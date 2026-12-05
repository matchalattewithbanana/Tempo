# Tempo follow-up audit · December 5, 2026

Audited GitHub `main` at `c2846e0f5e2b37fe9600a9ab06bb9d76e79a45ab` against 31 open issues. This pass reviewed the open-issue inventory, existing audit reports and the source paths named below. The issue table records remaining acceptance work. A source change and its device verification can have different status.

## Source findings and changes

- The Spotify cursor compare-and-set protects the cursor save itself. Ordinary preference writes in Settings, Spotlight, walkthroughs and Last.fm could still replace its row with a stale snapshot. They now update a fresh row inside a Room transaction. The Spotify callback uses the targeted mode setter and replaces any obsolete immediate polling request after OAuth. The backup restore path can still explicitly clear the cursor and timestamp, and history content corrections already perform their read and write in one transaction.
- Seven Last.fm import and onboarding number formatters remembered the process locale indefinitely. They now observe Compose configuration and recreate the formatter on language change. Other locale reads and the existing lint baseline still require review.
- The remaining Spotify lifecycle boundary includes OAuth follow-up work after token exchange and invalidation at the Room commit boundary. Test disconnect during callback follow-up and a write already entering commit, then verify the actual WorkManager schedule and new account cursor.

## Open work and acceptance

| Existing issues | Evidence at the audited head | Remaining work |
|---|---|---|
| #85, #110 | The performance protocol and paired host query runner exist. Browser queue paging and desktop ingest batching have source changes. | Run comparable physical-device and extension workloads for startup, frames, heap, import overlap, offline replay, wakeups and transport backoff. Inspect database work alongside user-visible latency. |
| #100, #101 | Cache invalidation rejects stale producers. Activity and period queries have raw/grouped parity checks. The Room rollup candidate is opt-in and falls back to authoritative events. | Establish an authoritative date-change feed before narrowing history invalidation. Verify Room rollup recovery, trigger lifecycle, writer contention, disk cost and exact parity before activation. |
| #102, #104 | Artist rankings separate artwork retrieval from numerical ordering and batch-load image data for the requested page. | Extend safe artwork-only updates to tracks and albums. Verify aliases and collaborations, duration/count order, stable paging boundaries and query cost. |
| #103, #105 | Home has independent section publishers. Mood reads use bounded keyset paging with cancellation checks. | Verify first usable Home metrics, partial errors, stale-section behavior and fan-out. Exercise reducer parity and concurrent mutations on Room. Profile the other insight queries. |
| #106, #107, #108 | Gamification work is coalesced and XP writes are transactional. Browsing and widget changes have source coverage, including a per-instance render fingerprint. | Exercise refresh during open search, selection and pagination. Measure profile/worker contention, widget launcher updates, artwork retry, resize and midnight refresh. |
| #75, #76, #82, #87, #109 | Snapshot and shutdown paths have source fixes. Diagnostics reads quarantine status. The application defers pending crash reporting. | Verify sidecars and migration failure, process termination before checkpoint, offline dedup and safe payload recovery, and absent/corrupt/valid crash records. Review remaining recovery actions with backed-up fixtures. |
| #95 | Source includes account-owned Spotify cursors, common event reconciliation and explicit cleanup safeguards. | Run mixed-provider overlap and repeat ZIP restore fixtures against Room. Confirm no count growth or downgrade on repeat restore. Review genuinely ambiguous historical matches with backed-up, previewable evidence. |
| #16, #96 | CI and debug builds are manually dispatched. The source has extension smoke entry points and Android regression fixtures. | Run authorized compile, lint, smoke, unit, Room and visual checks with matching artifacts and signing review before any release acceptance. |
| #5, #68, #74, #93, #94, #98 | Source audits and follow-ups cover navigation clearance, Profile hierarchy, Material roles, compact layouts, motion and chart accuracy. | Reproduce the original screenshots on a device. Check font scaling, TalkBack, display sizes, IME, theme variants and each navigation style. Keep visual status open until rendered evidence is recorded. |
| #28, #92 | Some screens use observable locale state. The lint baseline and source still contain locale follow-ups. | Migrate remaining composable locale reads and untranslated strings. Verify locale-switch behavior, then run lint before editing or clearing the baseline. |
| #89, #90, #99 | Existing code has several extracted responsibilities, including Home query loading and backup restore components. These issues overlap. | Stage remaining ownership changes for tracking, stats, Profile, Settings and appearance against behavioral fixtures. Track product and documentation follow-ups in the existing maintenance issue. |
| #7 | Desktop/browser authentication has its own tracker and verification requirements. | Verify authenticated control and compatibility across supported clients before closing. Keep this review independent of queue performance tuning. |

## Checks executed

- Host SQLite 3.54.1 mood query parity passed across five ranges on a 100,000-event fixture. The largest result contained 41,000 samples in 81 pages, with at most 512 rows per page.
- The 100,000-event rollup prototype passed 360 comparisons across five stages, including mutation, rollback and clear-history cases. One duration edit rebuilt one day.
- The period query passed 90 comparisons across 1,000, 25,000 and 100,000 events, with five paired timing repetitions per size. At 100,000 events the host medians were 46.855 ms for the prior four reads and 32.839 ms for the current statement. The query plan used two covering-index range searches. These are synthetic host results.
- The Room regression added in this pass covers a preference edit after an intervening cursor save and a subsequent explicit reset. Android and extension builds, Android tests, CI, visual checks and physical-device profiling require separate execution. The optional R report requires an R runtime, which was unavailable on this host.
