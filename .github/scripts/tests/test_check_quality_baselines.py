import importlib.util
from collections import Counter
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location(
    "quality_baselines", Path(__file__).parents[1] / "check_quality_baselines.py"
)
baselines = importlib.util.module_from_spec(spec)
spec.loader.exec_module(baselines)


class BaselineComparisonTests(unittest.TestCase):
    def test_trailing_parameter_comma_is_equivalent(self):
        before = 'ModifierMissing:Screen.kt:@Composable fun Screen( value: Int, )'
        after = 'ModifierMissing:Screen.kt:@Composable fun Screen( value: Int )'
        self.assertEqual(baselines.canonical_detekt_id(before), baselines.canonical_detekt_id(after))

    def test_string_and_character_literals_are_not_changed(self):
        for value in ('"value, )"', "'\\\"'", '"""value, )"""', "'a'"):
            finding = f'Rule:File.kt:fun call(value = {value})'
            self.assertEqual(baselines.canonical_detekt_id(finding), finding)

    def test_comments_are_not_changed(self):
        for value in ('/* value, ) */', '// value, )'):
            finding = f'Rule:File.kt:fun f() {value}'
            self.assertEqual(baselines.canonical_detekt_id(finding), finding)

    def test_new_or_changed_findings_and_duplicate_occurrences_are_rejected(self):
        previous = Counter({'Rule:File.kt:fun f(a: Int, )': 1})
        current = Counter({'Rule:File.kt:fun f(a: Int )': 2, 'Rule:File.kt:fun g(a: Int )': 1})
        added = baselines.comparable_findings(baselines.DETEKT, current) - baselines.comparable_findings(baselines.DETEKT, previous)
        self.assertEqual(sum(added.values()), 2)

    def test_lint_baselines_are_not_normalized(self):
        counts = Counter({('Rule', 'message, )', ('File.kt',)): 1})
        self.assertEqual(baselines.comparable_findings(baselines.ANDROID_LINT, counts), counts)


if __name__ == '__main__':
    unittest.main()
