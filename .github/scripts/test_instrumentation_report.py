import unittest
from instrumentation_report import report


def event(code, name="example", current=1, total=1, extra=""):
    return (
        f"INSTRUMENTATION_STATUS: class=ExampleTest\n"
        f"INSTRUMENTATION_STATUS: test={name}\n"
        f"INSTRUMENTATION_STATUS: current={current}\n"
        f"INSTRUMENTATION_STATUS: numtests={total}\n"
        f"{extra}INSTRUMENTATION_STATUS_CODE: {code}\n"
    )


FINAL = "INSTRUMENTATION_RESULT: stream=\nOK (1 test)\nINSTRUMENTATION_CODE: -1\n"


class InstrumentationReportTest(unittest.TestCase):
    def test_success(self):
        suite, failed = report(event(1) + event(0) + FINAL, 0)
        self.assertFalse(failed)
        self.assertEqual(suite.get("tests"), "1")

    def test_assertion_even_when_adb_succeeds(self):
        suite, failed = report(event(1) + event(-2, extra="INSTRUMENTATION_STATUS: stack=AssertionError\nmore\n") + FINAL, 0)
        self.assertTrue(failed)
        self.assertEqual(suite.get("failures"), "1")
        self.assertIn("more", suite[0].find("failure").text)

    def test_ignored_and_assumption(self):
        raw = event(-3, "ignored", 1, 2) + event(1, "assumption", 2, 2) + event(-4, "assumption", 2, 2) + FINAL
        suite, failed = report(raw, 0)
        self.assertFalse(failed)
        self.assertEqual(suite.get("skipped"), "2")

    def test_crash_and_no_results(self):
        for raw, status in [("", 0), (FINAL, 0), (event(1) + FINAL, 0), (event(1) + event(0) + FINAL, 124), (event(1) + event(0) + "INSTRUMENTATION_CODE: 0\n", 0)]:
            with self.subTest(raw=raw, status=status):
                self.assertTrue(report(raw, status)[1])

    def test_required_and_excluded_test_selection(self):
        raw = event(1) + event(0) + FINAL
        self.assertFalse(report(raw, 0, required=["ExampleTest#example"], excluded=["ExampleTest#other"])[1])
        self.assertTrue(report(raw, 0, required=["ExampleTest#other"])[1])
        self.assertTrue(report(raw, 0, excluded=["ExampleTest#example"])[1])

    def test_required_test_cannot_be_skipped(self):
        self.assertTrue(report(event(-3) + FINAL, 0, required=["ExampleTest#example"])[1])

    def test_quarantine_selection_is_exact(self):
        raw = event(1) + event(0) + FINAL
        self.assertFalse(report(raw, 0, only="ExampleTest#example")[1])
        self.assertTrue(report(raw, 0, only="ExampleTest#other")[1])
        extra = event(1, total=2) + event(0, total=2) + event(1, "other", 2, 2) + event(0, "other", 2, 2) + FINAL
        self.assertTrue(report(extra, 0, only="ExampleTest#example")[1])

    def test_incomplete_suite(self):
        self.assertTrue(report(event(1, total=2) + event(0, total=2) + FINAL, 0)[1])

    def test_duplicate_or_unmatched_terminal(self):
        for raw in [event(0), event(1) + event(0) + event(0), event(1) + event(0, name="different")]:
            self.assertTrue(report(raw + FINAL, 0)[1])


if __name__ == "__main__":
    unittest.main()
