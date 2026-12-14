# Stats adoption

Restores the responsive connected-choice extraction from #146; narrow widths and font scale >= 1.5 use one column, and localized text may wrap. Selection remains caller-owned. Existing Today and other periods are preserved. Share artwork retains its exact existing medal colors and geometry via named export tokens, independent of app appearance. Ratchets: StatsShareCard raw colors 6 → 0, raw shapes 4 → 0. Instrumentation and layout tests restored, not run locally. Remaining Stats controls, cards, visual testing and CI validation are pending.

## Recovery validation

Run 49359634607 passed formatting and compilation through Compose report generation, then failed the design-system budget (3 non-skippable restartable composables, limit 1). Replace generic List<Pair<T, String>> and selection T with a defensively copied immutable label snapshot and integer selection, and use indexed rows. This is a targeted hypothesis, not proof that the compiler metrics will pass. No budget increase, skip annotation or guardrail changes. Existing responsive layout/semantics preserved; added snapshot ownership test.
