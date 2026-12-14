# Design-system adoption ledger

Owner adoption sequence: settings → appearance → home → stats → history →
details → profile → onboarding → spotlight. No new guardrail PRs until the
adoption counters have declined by at least 25%; existing checks remain active.
No release workflow, schema change or version change is authorized.

## Settings — initial adoption

Baseline: main `54dce6c`. Static source comparison of changed
settings files, counting direct call spellings (not comments-aware lint):

| Counter | Before | After | Change |
| --- | ---: | ---: | ---: |
| RoundedCornerShape calls | 19 | 0 | -19 |
| Direct Text("…") occurrences | 7 | 3 | -4 |
| contentDescription = null | 21 | 17 | -4 |
| Color(0x…) calls | 0 | 0 | 0 |
| tween calls | 0 | 0 | 0 |
| inline fontSize | 0 | 0 | 0 |
| collectAsState() | 0 | 0 | 0 |

The three remaining direct Text string expressions in changed files interpolate
dynamic percentages; they are counted conservatively. Decorative icons
legitimately retain null descriptions. These are changed-file counts, not
a new global audit or an assertion that every Settings screen is fully migrated.

Architecture ratchet (repository-wide, lexer-backed committed baseline):
raw rounded shape 437 → 418;
raw hex color 1092 → 1092;
raw tween motion 80 → 80;
non-lifecycle collection 32 → 32.
All 19 settings raw-rounded-shape baseline occurrences removed. Other baseline
entries retained. No existing lint suppression added.

Adopted shared action/icon, input/search, modal sheet, confirmation, filter
chip, switch, card and progress controls. The settings query adds an optional
localized individual-options-only filter (default remains all results);
installed-app picker uses the shared modal sheet. Shared action priorities and
icon actions enforce the 48dp minimum before caller modifiers (subject to parent
layout constraints). Added instrumentation tests for search routing and action
minimum sizes. Validation pending CI; no local Gradle/emulator execution.

Remaining legacy settings controls/localization are not claimed as complete.
Appearance is next after the settings PR is validated; the global 25% target
has not yet been achieved.
