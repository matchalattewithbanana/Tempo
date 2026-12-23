import json
from pathlib import Path
import tempfile
import unittest

from tracking_coverage import report


class TrackingCoverageTest(unittest.TestCase):
    def test_missing_and_truncated_evidence_never_passes(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "trace.jsonl").write_text('{"version":1,"dropped":1}\n')
            (root / "plays.jsonl").write_text('{"expected_ms":30000,"observed_ms":[30000]}\n')
            (root / "measurements.jsonl").write_text('{"detection_ms":1000}\n')
            run = dict(player="Spotify", player_version="1", oem="test", android_version="16",
                       power_state="battery", trace="trace.jsonl", reference="plays.jsonl",
                       measurements="measurements.jsonl")
            manifest = root / "manifest.json"
            manifest.write_text(json.dumps(dict(version=1, runs=[run])))
            self.assertEqual("invalid_trace", report(manifest)["runs"][0]["status"])
            (root / "trace.jsonl").write_text('{"version":1,"dropped":0}\n')
            self.assertEqual("incomplete", report(manifest)["runs"][0]["status"])
            (root / "plays.jsonl").unlink()
            with self.assertRaises(OSError):
                report(manifest)

    def test_empty_manifest_claims_no_coverage(self):
        with tempfile.TemporaryDirectory() as directory:
            manifest = Path(directory) / "manifest.json"
            manifest.write_text('{"version":1,"runs":[]}')
            self.assertEqual([], report(manifest)["runs"])


if __name__ == "__main__":
    unittest.main()
