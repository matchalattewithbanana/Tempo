# Spotlight adoption — preparation

Place the period selector in Scaffold's bottomBar so its actual measured height (including navigation insets and wrapped rows) determines content clearance instead of a fixed 120dp guess. Preserve Week/Month/Year/All, story overlays and loading/empty behavior. The selector has an opaque theme surface rather than floating above the feed. Use a circular period pill and appearance-aware artwork corners. Lazy feed content types reflect card types. Raw shape calls 3→0; remaining shared card migration and second distinct ratchet still pending. Compilation, large-font/inset verification and formatting pending.

## Motion follow-up

The circadian clock now uses shared spatial motion, removes its fixed startup delay, and immediately renders the actual peak angle in reduced-motion mode. The optical tunnel uses a neutral scale and zero rotation under reduced motion; its existing motion-aware repeating decoration has no animation clock then. Preserve its two intentional loop durations (20s rotation, 2s pulse), rather than turn finite spring specs into repeating motion. Spotlight card corners use active theme shapes; across these two files raw rounded shapes drop 6→0 and raw tween calls 3→2. Existing card content and share actions retained. Android compilation, formatting and reduced-motion visual verification pending.
