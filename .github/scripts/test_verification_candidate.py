import tempfile
import unittest
from pathlib import Path

from check_verification_candidate import NS, read_candidate, write_inventory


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
