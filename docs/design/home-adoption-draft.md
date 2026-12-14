# Home design-system adoption — preparation

Partial P1 work, intentionally not a pull request until an adoption slot is free.

- Now Playing: shared progress, expressive while playing and advancing, flat with reduced motion, when paused or completed. Existing playback accounting and lifecycle handling are unchanged. JVM policy tests added (not run).
- Spotlight indicator: uses theme and semantic color roles, preserving multi-tone ring and existing interaction. Its fixed color palette becomes appearance-aware (visual verification pending).
- HomeComponents raw hexadecimal Color calls: 5 → 0, architecture baseline lowered accordingly. A second counter reduction and full Home component adoption are still required before opening the adoption PR.
- No release, schema or guardrail changes. Kotlin formatting, compilation and visual verification remain pending.
