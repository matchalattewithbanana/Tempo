import json
import unittest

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


if __name__ == "__main__":
    unittest.main()
