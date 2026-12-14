import subprocess
import sys
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).with_name("check_compose_stability.py")
REPORT = """package,name,composable,skippable,restartable,isLambda
tempo,TempoCard,true,true,true,false
tempo,TempoAction,true,false,true,false
tempo,InlineContent,true,false,true,true
tempo,TempoLabel,true,false,false,false
"""


class ComposeStabilityTest(unittest.TestCase):
    def test_declaration_budget_reports_the_named_offender(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            metrics = root / "module.json"
            metrics.write_text('{"restartableComposables": 3, "skippableComposables": 1}')
            declarations = root / "composables.csv"
            declarations.write_text(REPORT)
            command = [sys.executable, str(SCRIPT), "--budget", "1", str(metrics)]

            aggregate = subprocess.run(command, capture_output=True, text=True)
            self.assertEqual(aggregate.returncode, 1)
            named = subprocess.run(
                [*command, "--declarations", str(declarations)], capture_output=True, text=True
            )
            self.assertEqual(named.returncode, 0, named.stderr)
            self.assertIn("Non-skippable declaration: tempo.TempoAction", named.stdout)
            self.assertNotIn("InlineContent", named.stdout)

            declarations.write_text(REPORT.replace("TempoCard,true,true", "TempoCard,true,false"))
            regression = subprocess.run(
                [*command, "--declarations", str(declarations)], capture_output=True, text=True
            )
            self.assertEqual(regression.returncode, 1)
            self.assertIn("Non-skippable declaration: tempo.TempoCard", regression.stdout)

    def test_invalid_declaration_report_fails(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            metrics = root / "module.json"
            metrics.write_text('{"restartableComposables": 1, "skippableComposables": 1}')
            declarations = root / "composables.csv"
            declarations.write_text("name,skippable\nTempoCard,true\n")
            invalid = subprocess.run(
                [sys.executable, str(SCRIPT), str(metrics), "--declarations", str(declarations)],
                capture_output=True,
                text=True,
            )
            self.assertEqual(invalid.returncode, 1)
            self.assertIn("Unexpected Compose declarations schema", invalid.stderr)


if __name__ == "__main__":
    unittest.main()
