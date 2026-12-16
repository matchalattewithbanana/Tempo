#!/usr/bin/env python3
"""Tests for the UI debt report's color counter."""
import re
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

import debt_report


class ColorCounterTest(unittest.TestCase):
    def test_whitespace_and_case(self):
        source = """Color(0xff) Color (0xff) Color( 0xff)
Color\n(\n  0xff) Color \t( \n0xff)
color(0xff) COLOR(0xff) Color(0Xff) Color(other)
"""
        self.assertEqual(len(re.findall(debt_report.PATTERNS["color"], source)), 5)

    def test_art_and_palette_exclusions_in_report(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            ui = root / debt_report.UI
            paths = [
                "appearance/AppearancePalette.kt",
                "theme/Color.kt",
                "components/ShareTheme.kt",
                "profile/ProfileBadges.kt",
                "spotlight/nested/Artwork.kt",
                "components/Regular.kt",
            ]
            for path in paths:
                file = ui / path
                file.parent.mkdir(parents=True, exist_ok=True)
                file.write_text("Color(0xff)\nColor \n( \n0xff)", encoding="utf-8")
            result = subprocess.run(
                [sys.executable, str(Path(debt_report.__file__).resolve()), "--markdown"],
                cwd=root, capture_output=True, text=True, check=True,
            )
        self.assertIn("Excluded fixed art/palette color literals: 10", result.stdout)
        self.assertIn("| components | 2 |", result.stdout)
        self.assertIn("| **total** | **2** |", result.stdout)


if __name__ == "__main__":
    unittest.main()
