import io
import json
import unittest
from contextlib import redirect_stdout
from unittest.mock import patch

from gradle_ci import run_gradle, should_retry

from repository_telemetry import RepositoryTelemetry


def event(connection, message, direction=">>", logger="org.apache.http.headers"):
    return f"09:00:00.000 [DEBUG] [{logger}] http-outgoing-{connection} {direction} {message}"


class RepositoryTelemetryTest(unittest.TestCase):
    def test_interleaved_requests_redirect_and_retry(self):
        telemetry = RepositoryTelemetry()
        for line in [
            event(1, "GET /private/path?token=secret HTTP/1.1"),
            event(2, "HEAD /metadata HTTP/1.1"),
            event(1, "Host: repo.maven.apache.org:443"),
            event(2, "Host: dl.google.com"),
            event(1, "HTTP/1.1 302 Found", "<<"),
            event(1, "GET /redirect HTTP/1.1"),
            event(1, "Host: maven-central.storage-download.googleapis.com"),
            event(1, "HTTP/1.1 429 Too Many Requests", "<<"),
            event(1, "GET /retry HTTP/1.1"),
            event(1, "Host: maven-central.storage-download.googleapis.com"),
            event(1, "HTTP/1.1 200 OK", "<<"),
            event(2, "HTTP/1.1 200 OK", "<<"),
        ]:
            telemetry.feed(line)
        result = telemetry.report(0)
        self.assertEqual(result["status"], "observed")
        self.assertEqual(result["get_head_attempts"], 4)
        self.assertEqual(result["requests"]["central"], 1)
        self.assertEqual(result["requests"]["central_mirror"], 2)
        self.assertEqual(result["requests"]["google"], 1)
        self.assertEqual(result["responses_429"]["central_mirror"], 1)
        self.assertNotIn("secret", json.dumps(result))
        self.assertNotIn("/private", json.dumps(result))

    def test_ignore_wire_duplicates_and_connect(self):
        telemetry = RepositoryTelemetry()
        for line in [
            event(0, "CONNECT repo.maven.apache.org:443 HTTP/1.1"),
            event(0, "Host: repo.maven.apache.org:443"),
            event(0, "GET /file HTTP/1.1", logger="org.apache.http.wire"),
            event(0, "Host: repo.maven.apache.org", logger="org.apache.http.wire"),
            event(0, "GET /file HTTP/1.1"),
            event(0, "Host: repo.maven.apache.org"),
            event(0, "Authorization: private-token"),
            event(0, "Host: repo.maven.apache.org"),
        ]:
            telemetry.feed(line)
        result = telemetry.report(0)
        self.assertEqual(result["get_head_attempts"], 1)
        self.assertEqual(result["requests"]["central"], 1)
        self.assertNotIn("private-token", json.dumps(result))

    def test_unknown_and_missing_host(self):
        telemetry = RepositoryTelemetry()
        for line in [
            event(0, "GET /file HTTP/1.1", logger="org.apache.hc.client5.http.headers"),
            event(0, "Host: private.example", logger="org.apache.hc.client5.http.headers"),
            event(1, "HEAD /file HTTP/1.1"),
            event(1, "GET /again HTTP/1.1"),
        ]:
            telemetry.feed(line)
        result = telemetry.report(1)
        self.assertEqual(result["get_head_attempts"], 3)
        self.assertEqual(result["unattributed"], 2)
        self.assertEqual(result["requests"]["other"], 1)
        self.assertEqual(result["status"], "partial")
        self.assertNotIn("private.example", json.dumps(result))

    def test_empty_or_unsupported_output_is_not_verified_zero(self):
        telemetry = RepositoryTelemetry()
        telemetry.feed("Received status code 429 from server: Too Many Requests")
        self.assertEqual(telemetry.report(1)["status"], "no_request_events")

    @patch.dict("os.environ", {"TEMPO_REPOSITORY_TELEMETRY": "1"})
    @patch("gradle_ci.subprocess.Popen")
    def test_wrapper_never_echoes_sensitive_output(self, popen):
        process = popen.return_value.__enter__.return_value
        process.stdout = [
            event(0, "GET /sensitive-path?token=secret HTTP/1.1"),
            event(0, "Host: repo.maven.apache.org"),
            event(0, "Authorization: Basic private-credential"),
            event(0, "HTTP/1.1 429 Too Many Requests", "<<"),
            "09:00:00.000 [ERROR] [logger] Received status code 429 from server",
            "arbitrary raw secret line",
        ]
        process.wait.return_value = 1
        output = io.StringIO()
        with redirect_stdout(output):
            code, evidence = run_gradle(["help"])
        self.assertEqual(code, 1)
        self.assertTrue(should_retry(evidence))
        self.assertEqual(popen.call_args.args[0][-3:], ["--debug", "--console=plain", "--no-scan"])
        logged = output.getvalue()
        for forbidden in ("sensitive-path", "token=secret", "private-credential", "arbitrary raw", "repo.maven.apache.org"):
            self.assertNotIn(forbidden, logged)
        record = json.loads(logged.split("REPOSITORY_TELEMETRY ", 1)[1])
        self.assertEqual(record["requests"]["central"], 1)
        self.assertEqual(record["responses_429"]["central"], 1)

    @patch.dict("os.environ", {"TEMPO_REPOSITORY_TELEMETRY": "0"})
    @patch("gradle_ci.subprocess.Popen")
    def test_ordinary_ci_logging_is_unchanged(self, popen):
        process = popen.return_value.__enter__.return_value
        process.stdout = ["ordinary output\n"]
        process.wait.return_value = 0
        output = io.StringIO()
        with redirect_stdout(output):
            code, _ = run_gradle(["help"])
        self.assertEqual(code, 0)
        self.assertEqual(output.getvalue(), "ordinary output\n")
        self.assertEqual(popen.call_args.args[0], ["bash", "./gradlew", "help"])


if __name__ == "__main__":
    unittest.main()
