import unittest

from gradle_ci import should_retry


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


if __name__ == "__main__":
    unittest.main()
