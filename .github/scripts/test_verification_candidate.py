import tempfile
import unittest
from pathlib import Path

from check_verification_candidate import NS, read_candidate, write_inventory, write_review_delta


def candidate(artifacts):
    return f"""<verification-metadata xmlns="{NS[1:-1]}">
        <configuration>
            <verify-metadata>true</verify-metadata>
            <verify-signatures>false</verify-signatures>
        </configuration>
        <components>
            <component group="example" name="library" version="1.0">
                {artifacts}
            </component>
        </components>
    </verification-metadata>"""


class VerificationCandidateTest(unittest.TestCase):
    def test_inventory(self):
        hashes = read_candidate(candidate(
            f'<artifact name="b.jar"><sha256 value="{"A" * 64}"/></artifact>'
            f'<artifact name="a.pom"><sha256 value="{"b" * 64}"/></artifact>'
        ))
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory) / "inventory.tsv"
            write_inventory(hashes, output)
            lines = output.read_text().splitlines()
        self.assertEqual(lines[1], f'example\tlibrary\t1.0\ta.pom\t{"b" * 64}')
        self.assertEqual(lines[2], f'example\tlibrary\t1.0\tb.jar\t{"a" * 64}')

    def test_missing_and_invalid_hashes(self):
        for artifact in [
            '<artifact name="a.jar"/>',
            '<artifact name="a.jar"><sha256 value="not-a-hash"/></artifact>',
            f'<artifact name="a.jar"><sha256 value="{"a" * 64}"/>'
            f'<sha256 value="{"b" * 64}"/></artifact>',
            f'<artifact name="a.jar"><sha256 value="{"a" * 64}">'
            '<also-trust value="other"/></sha256></artifact>',
        ]:
            with self.subTest(artifact=artifact), self.assertRaises(ValueError):
                read_candidate(candidate(artifact))

    def test_duplicate_artifacts(self):
        artifact = f'<artifact name="a.jar"><sha256 value="{"a" * 64}"/></artifact>'
        with self.assertRaises(ValueError):
            read_candidate(candidate(artifact * 2))

    def test_empty_candidate(self):
        with self.assertRaises(ValueError):
            read_candidate(candidate(""))

    def test_review_delta_includes_artifacts_unique_to_either_run(self):
        shared = ("example", "library", "1.0", "same.pom")
        dry_only = ("example", "library", "1.0", "dry-run.pom")
        task_only = ("example", "library", "1.0", "runtime.jar")
        dry_run = {shared: "a" * 64, dry_only: "b" * 64}
        task_run = {shared: "a" * 64, task_only: "c" * 64}

        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory) / "delta.tsv"
            write_review_delta(dry_run, task_run, output)
            self.assertEqual(output.read_text().splitlines(), [
                "inventory\tgroup\tmodule\tversion\tartifact\tsha256",
                f'dry-run-only\texample\tlibrary\t1.0\tdry-run.pom\t{"b" * 64}',
                f'task-only\texample\tlibrary\t1.0\truntime.jar\t{"c" * 64}',
            ])

    def test_review_delta_rejects_conflicting_shared_checksums(self):
        shared = ("example", "library", "1.0", "library.jar")
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory) / "delta.tsv"
            with self.assertRaisesRegex(ValueError, r"example:library:1\.0:library\.jar"):
                write_review_delta({shared: "a" * 64}, {shared: "b" * 64}, output)
            self.assertFalse(output.exists())

    def test_trust_exceptions_and_disabled_metadata(self):
        artifact = f'<artifact name="a.jar"><sha256 value="{"a" * 64}"/></artifact>'
        valid = candidate(artifact)
        for invalid in [
            valid.replace("</configuration>", "<trusted-artifacts/></configuration>"),
            valid.replace("<verify-metadata>true", "<verify-metadata>false"),
        ]:
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                read_candidate(invalid)


if __name__ == "__main__":
    unittest.main()
