import unittest
from unittest.mock import call, patch

from gradle_ci import main, should_retry


class GradleCiTest(unittest.TestCase):
    def test_previously_resolvable_dependency(self):
        self.assertTrue(should_retry(["Could not find dev.detekt:detekt-cli:2.0.0-alpha.1."]))

    def test_plugin_resolution(self):
        self.assertTrue(should_retry(["Plugin [id: 'com.google.devtools.ksp'] was not found"]))

    def test_http_rate_limit(self):
        self.assertTrue(should_retry(["Received status code 429 from server"]))

    def test_no_retry_on_code_failures(self):
        for line in [
            "The following files had format violations:",
            "There were 1 lint error(s), they must be fixed or suppressed.",
            "There were failing tests.",
            "e: Unresolved reference",
            "Dependency verification failed",
            "checksum mismatch",
        ]:
            with self.subTest(line=line):
                self.assertFalse(should_retry(["Could not resolve all files", line]))

    def test_unknown_error_is_not_retried(self):
        self.assertFalse(should_retry(["Execution failed for task ':app:testDebugUnitTest'."]))

    @patch("gradle_ci.random.randint", return_value=5)
    @patch("gradle_ci.time.sleep")
    @patch("gradle_ci.run_gradle")
    def test_transport_backoff_preserves_cache(self, run, sleep, jitter):
        error = (1, ["Received status code 429 from server"])
        run.side_effect = [error, error, (0, [])]
        args = ["spotlessCheck"]
        self.assertEqual(main(args), 0)
        self.assertEqual(run.call_args_list, [call(args), call(args), call(args)])
        self.assertEqual(sleep.call_args_list, [call(65), call(125)])

    @patch("gradle_ci.random.randint", return_value=0)
    @patch("gradle_ci.time.sleep")
    @patch("gradle_ci.run_gradle")
    def test_transport_retry_stops_on_test_failure(self, run, sleep, jitter):
        run.side_effect = [
            (1, ["Received status code 429 from server"]),
            (1, ["There were failing tests."]),
        ]
        self.assertEqual(main(["test"]), 1)
        self.assertEqual(run.call_count, 2)
        sleep.assert_called_once_with(60)

    @patch("gradle_ci.random.randint", return_value=0)
    @patch("gradle_ci.time.sleep")
    @patch("gradle_ci.run_gradle")
    def test_transport_retries_are_bounded(self, run, sleep, jitter):
        run.return_value = (1, ["Received status code 503 from server"])
        self.assertEqual(main(["lint"]), 1)
        self.assertEqual(run.call_count, 3)
        self.assertEqual(sleep.call_args_list, [call(60), call(120)])

    @patch("gradle_ci.random.randint", return_value=0)
    @patch("gradle_ci.time.sleep")
    @patch("gradle_ci.run_gradle")
    def test_missing_artifact_preserves_cache(self, run, sleep, jitter):
        run.side_effect = [(1, ["Could not find artifact"]), (0, [])]
        self.assertEqual(main(["help"]), 0)
        self.assertEqual(run.call_args_list, [call(["help"]), call(["help"])])
        sleep.assert_called_once_with(60)

    def test_successful_tests_do_not_block_transport_retry(self):
        self.assertTrue(should_retry([
            "4 tests completed, 0 failed",
            "Received status code 429 from server",
        ]))


if __name__ == "__main__":
    unittest.main()
