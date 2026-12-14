"""Validate live Gradle header telemetry against a loopback-only Maven fixture."""

from collections import Counter
from contextlib import redirect_stdout
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from io import BytesIO, StringIO
import json
import os
from pathlib import Path
import tempfile
from threading import Lock, Thread
from uuid import uuid4
from zipfile import ZipFile

from gradle_ci import run_gradle


def main():
    version = "1.0-" + uuid4().hex
    prefix = f"/tempo/probe/fixture/{version}/fixture-{version}"
    pom = (
        "<project><modelVersion>4.0.0</modelVersion>"
        "<groupId>tempo.probe</groupId><artifactId>fixture</artifactId>"
        f"<version>{version}</version></project>"
    ).encode()
    buffer = BytesIO()
    with ZipFile(buffer, "w") as archive:
        archive.writestr("fixture.txt", "synthetic repository telemetry fixture")
    files = {prefix + ".pom": pom, prefix + ".jar": buffer.getvalue()}
    counts = Counter()
    lock = Lock()

    class Handler(BaseHTTPRequestHandler):
        def log_message(self, *_):
            pass

        def respond(self, body):
            with lock:
                counts[self.command] += 1
                if self.path in files:
                    counts["fixture_hits"] += 1
            content = files.get(self.path, b"")
            self.send_response(200 if self.path in files else 404)
            self.send_header("Content-Length", str(len(content)))
            self.end_headers()
            if body and content:
                self.wfile.write(content)

        def do_GET(self):
            self.respond(True)

        def do_HEAD(self):
            self.respond(False)

    with tempfile.TemporaryDirectory(prefix="tempo-http-probe-") as directory:
        with ThreadingHTTPServer(("127.0.0.1", 0), Handler) as server:
            thread = Thread(target=server.serve_forever, daemon=True)
            thread.start()
            try:
                project = Path(directory)
                (project / "settings.gradle").write_text("rootProject.name = 'telemetry-probe'\n")
                (project / "build.gradle").write_text(
                    "repositories { maven { "
                    f"url = uri('http://127.0.0.1:{server.server_port}/'); "
                    "allowInsecureProtocol = true; metadataSources { mavenPom() } } }\n"
                    "configurations { probe }\n"
                    f"dependencies {{ probe 'tempo.probe:fixture:{version}' }}\n"
                    "tasks.register('resolveProbe') { doLast { "
                    "assert configurations.probe.files.size() == 1 } }\n"
                )
                os.environ["TEMPO_REPOSITORY_TELEMETRY"] = "1"
                captured = StringIO()
                # Never forward subprocess diagnostics. The wrapper itself emits
                # only fixed-category aggregate JSON in this mode.
                with redirect_stdout(captured):
                    code, _ = run_gradle([
                        "-p", directory, "resolveProbe", "--no-daemon",
                        "--no-configuration-cache", "--no-build-cache",
                    ])
            finally:
                server.shutdown()
                thread.join()
        records = [
            json.loads(line.removeprefix("REPOSITORY_TELEMETRY "))
            for line in captured.getvalue().splitlines()
            if line.startswith("REPOSITORY_TELEMETRY ")
        ]
        expected = counts["GET"] + counts["HEAD"]
        record = records[0] if len(records) == 1 else {}
        observed = record.get("get_head_attempts", 0)
        other = record.get("requests", {}).get("other", 0)
        result = {
            "server_get": counts["GET"],
            "server_head": counts["HEAD"],
            "fixture_hits": counts["fixture_hits"],
            "collector_attempts": observed,
            "collector_other": other,
            "collector_status": record.get("status", "missing"),
            "gradle_exit_code": code,
        }
        print("REPOSITORY_PROBE " + json.dumps(result, sort_keys=True), flush=True)
        # Require real successful artifact resolution, not merely logger output.
        # No redirects, retries or real Maven endpoints are introduced by the probe.
        if not (
            code == 0 and expected >= 2 and counts["fixture_hits"] >= 2
            and record.get("status") == "observed"
            and expected == observed == other
        ):
            raise SystemExit("Repository telemetry probe did not match independent server counts.")


if __name__ == "__main__":
    main()
