"""Regression tests for the lint-baseline ratchet."""

import unittest
from check_lint_baseline import counts_by_rule, increases, read_baseline


def issue(rule="NonObservableLocale", path="A.kt", line=1, message="message"):
    return (f'<issue id="{rule}" message="{message}">'
            f'<location file="{path}" line="{line}" column="1"/>'
            '</issue>')


def baseline(*issues):
    return read_baseline("<issues>" + "".join(issues) + "</issues>")


class BaselineRatchetTest(unittest.TestCase):
    def test_line_movement_and_removal_allowed(self):
        before = baseline(issue(), issue(path="B.kt"))
        after = baseline(issue(line=100))
        self.assertFalse(increases(before, after))

    def test_new_rule_or_path_rejected_even_when_total_unchanged(self):
        before = baseline(issue())
        for new in (issue(rule="NewRule"), issue(path="B.kt"), issue(message="new")):
            self.assertEqual(sum(increases(before, baseline(new)).values()), 1)

    def test_duplicate_suppression_rejected(self):
        self.assertEqual(sum(increases(baseline(issue()), baseline(issue(), issue())).values()), 1)

    def test_counts_per_rule_include_duplicates(self):
        self.assertEqual(counts_by_rule(baseline(issue(), issue(), issue(rule="Other"))),
                         {"NonObservableLocale": 2, "Other": 1})

    def test_malformed_or_locationless_entry_rejected(self):
        with self.assertRaises(ValueError):
            read_baseline("<other/>")
        with self.assertRaises(ValueError):
            baseline('<issue id="A" message="B"/>')


if __name__ == "__main__":
    unittest.main()
