#!/usr/bin/env python3
"""Tests for the architecture baseline compaction script."""
import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).with_name("prune_architecture_baseline.py").resolve()


class PruneBaselineTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.baseline = self.root / "app/src/test/resources/architecture-baseline.tsv"
        self.findings = self.root / "app/build/architecture-findings.tsv"
        self.baseline.parent.mkdir(parents=True)
        self.findings.parent.mkdir(parents=True)
        self.original = "# baseline\n3\trule\ta.kt\n1\trule\tb.kt\n"
        self.baseline.write_text(self.original, encoding="utf-8")

    def run_prune(self):
        return subprocess.run(
            [sys.executable, str(SCRIPT)], cwd=self.root, capture_output=True, text=True
        )

    def test_compacts_and_is_idempotent(self):
        self.findings.write_text("2\trule\ta.kt\n", encoding="utf-8")
        result = self.run_prune()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertEqual(self.baseline.read_text(encoding="utf-8"), "# baseline\n2\trule\ta.kt\n")
        result = self.run_prune()
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("already minimal", result.stdout)

    def test_refuses_to_raise_count(self):
        self.findings.write_text("4\trule\ta.kt\n", encoding="utf-8")
        result = self.run_prune()
        self.assertEqual(result.returncode, 1)
        self.assertIn("refusing to raise", result.stderr)
        self.assertEqual(self.baseline.read_text(encoding="utf-8"), self.original)

    def test_new_finding_blocks_pruning_even_when_old_counts_shrink(self):
        self.findings.write_text("2\trule\ta.kt\n1\trule\tc.kt\n", encoding="utf-8")
        result = self.run_prune()
        self.assertEqual(result.returncode, 1)
        self.assertIn("refusing to prune with new finding: rule\tc.kt", result.stderr)
        self.assertEqual(self.baseline.read_text(encoding="utf-8"), self.original)

    def test_missing_findings_leave_baseline_unchanged(self):
        result = self.run_prune()
        self.assertEqual(result.returncode, 2)
        self.assertEqual(self.baseline.read_text(encoding="utf-8"), self.original)


if __name__ == "__main__":
    unittest.main()
