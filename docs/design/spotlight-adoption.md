# Spotlight adoption — preparation

Place the period selector in Scaffold's bottomBar so its actual measured height (including navigation insets and wrapped rows) determines content clearance instead of a fixed 120dp guess. Preserve Week/Month/Year/All, story overlays and loading/empty behavior. The selector has an opaque theme surface rather than floating above the feed. Use a circular period pill and appearance-aware artwork corners. Lazy feed content types reflect card types. Raw shape calls 3→0; remaining shared card migration and second distinct ratchet still pending. Compilation, large-font/inset verification and formatting pending.

## Motion follow-up

The circadian clock now uses shared spatial motion, removes its fixed startup delay, and immediately renders the actual peak angle in reduced-motion mode. The optical tunnel uses a neutral scale and zero rotation under reduced motion; its existing motion-aware repeating decoration has no animation clock then. Preserve its two intentional loop durations (20s rotation, 2s pulse), rather than turn finite spring specs into repeating motion. Spotlight card corners use active theme shapes; across these two files raw rounded shapes drop 6→0 and raw tween calls 3→2. Existing card content and share actions retained. Android compilation, formatting and reduced-motion visual verification pending.

## Story transitions

Shared finite motion specs replace hardcoded story entry, hold overlay, background color and listening-count transitions. Reduced-motion/capture backgrounds render exact colors and neutral blob positions; captured/revisited/reduced-motion listening totals display the original exact formatted number immediately. Story audio state is lifecycle-aware. Preserve the linear 15-second auto-advance timer and the intentional ambient loops, rather than alter their duration. Story overlay shapes use theme tokens or CircleShape. Across the four story files: finite/raw tween count drops 15→7, screen raw rounded shapes 5→0 and non-lifecycle collections 1→0. Full compilation, format and visual/export tests remain pending.
