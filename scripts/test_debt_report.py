#!/usr/bin/env python3
"""Tests for the UI debt report and its Phase 0 exclusions."""
import re
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

import debt_report


class DebtReportTest(unittest.TestCase):
    def test_whitespace_and_case(self):
        source = """Color(0xff) Color (0xff) Color( 0xff)
Color\n(\n  0xff) Color \t( \n0xff)
color(0xff) COLOR(0xff) Color(0Xff) Color(other)
"""
        self.assertEqual(len(re.findall(debt_report.PATTERNS["color"], source)), 5)

    def test_direct_tween_arguments_only(self):
        cases = [
            ('anim.animateTo(value(1, ","), tween(100, easing = makeEasing(1, 2)), 0f)', "animate_to"),
            ("anim.animateTo(\n animationSpec = tween(100),\n targetValue = 1f,\n)", "animate_to"),
            ("anim.animateTo(run { values[1, 2] }, tween (100))", "animate_to"),
            ("anim.animateTo(1f, tween(100) { it })", None),
            ("anim.animateTo(1f, tween(100).also { log(it) })", None),
            ("anim.animateTo(1f, tween(100) ?: fallback)", None),
            ("anim.animateTo(1f, animationSpec = wrap(tween(100)))", None),
            ("anim.animateTo(1f, initialVelocity = tween(100))", None),
            ("anim.animateTo(1f, spec, tween(100))", None),
            ("anim.animateTo(tween(100), spec)", None),
            ("anim.animateTo(value(1, tween(100)), spec)", None),
            ("otherAnimateTo(1f, tween(100))", None),
            ("animateTo(1f, tween(100))", None),
            ("anim?.animateTo(1f, tween(100))", "animate_to"),
            ("animateFloatAsState(1f, animationSpec = tween(100))", None),
            ("infiniteRepeatable(tween(100), repeatMode = RepeatMode.Reverse)", "infinite_repeat"),
            ("infiniteRepeatable(\n animation = tween(100),\n)", "infinite_repeat"),
            ("infiniteRepeatable(animation = wrap(tween(100)))", None),
            ("infiniteRepeatable(animation = tween(100).also { log(it) })", None),
            ("repeatable(2, animation = tween(100))", None),
        ]
        for source, category in cases:
            with self.subTest(source=source):
                expected = {} if category is None else {source.index("tween"): category}
                self.assertEqual(debt_report.excluded_tweens(source), expected)

    def test_report_exclusion_counts_and_exact_art_scope(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            ui = root / debt_report.UI
            paths = [
                "youtube/TakeoutTutorialOptions.kt",
                "onboarding/OnboardingMockups.kt",
                "components/ShareTheme.kt",
                "home/components/InsightFeatureVisualizers.kt",
                "youtube/nested/TakeoutTutorialOptions.kt",
                "other/ui/components/ShareTheme.kt",
                "appearance/AppearancePalette.kt",
                "theme/Color.kt",
                "profile/ProfileBadges.kt",
                "spotlight/nested/Artwork.kt",
                "spotlight/SpotlightStoryScreen.kt",
                "spotlight/nested/SpotlightStoryScreen.kt",
                "components/Regular.kt",
            ]
            for path in paths:
                file = ui / path
                file.parent.mkdir(parents=True, exist_ok=True)
                file.write_text(
                    'Color(0xff)\nColor \n( \n0xff)\n'
                    'RoundedCornerShape(50,)\nRoundedCornerShape ( percent = 50, )\n'
                    'RoundedCornerShape(50.dp)\nRoundedCornerShape(50.0)\nRoundedCornerShape(percent = 49)\n'
                    'anim.animateTo(1f, tween(100))\ninfiniteRepeatable(tween(100))\ntween(100)\n'
                    'Text("Label", fontSize = 10.sp)\ncontentDescription = null\ncollectAsState()\n',
                    encoding="utf-8",
                )
            command = [sys.executable, str(Path(debt_report.__file__).resolve())]
            plain = subprocess.check_output(command, cwd=root, text=True)
            markdown = subprocess.check_output(command + ["--markdown"], cwd=root, text=True)
        for output in (plain, markdown):
            self.assertIn("Excluded color literals in exact art and palette paths: 16", output)
            self.assertIn("Excluded shape literals in exact art paths: 20", output)
            self.assertIn("Excluded 50% rounded corners outside art paths: 18", output)
            self.assertIn("Excluded direct animateTo tweens: 13", output)
            self.assertIn("Excluded direct infinite-repeat tweens: 13", output)
        self.assertIn("| onboarding | 0 | 0 | 1 | 1 | 1 | 1 | 1 | 1 |", markdown)
        self.assertIn("| spotlight | 4 | 9 | 3 |", markdown)
        self.assertIn("| **total** | **10** | **27** | **13** | **13** | **13** | **13** | **13** | **13** |", markdown)
        totals = next(line for line in plain.splitlines() if line.startswith("TOTAL"))
        self.assertEqual(totals.split(), ["TOTAL", "10", "27"] + ["13"] * 6)


if __name__ == "__main__":
    unittest.main()
