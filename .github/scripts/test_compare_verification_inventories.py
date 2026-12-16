import contextlib
import csv
import io
import sys
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from check_verification_candidate import write_inventory
from compare_verification_inventories import compare, main, read_inventory


HEADER = "group\tmodule\tversion\tartifact\tsha256\n"
A = "a" * 64
B = "b" * 64


def row(name, checksum=A):
    return f"example\tlibrary\t1.0\t{name}\t{checksum}\n"


class CompareInventoriesTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.path = Path(self.directory.name) / "inventory.tsv"

    def read(self, content):
        self.path.write_text(content, encoding="utf-8")
        return read_inventory(self.path)

    def test_identical_hashes_case_insensitive(self):
        dry = self.read(HEADER + row("a.jar"))
        task = self.read(HEADER + row("a.jar", A.upper()))
        self.assertEqual(list(compare(dry, task)), [])

    def test_differences_are_sorted_and_include_both_hashes(self):
        dry = self.read(HEADER + row("z.jar") + row("b.jar") + row("a.jar"))
        task = self.read(HEADER + row("c.jar") + row("b.jar", B))
        self.assertEqual(list(compare(dry, task)), [
            ("example", "library", "1.0", "a.jar", "dry-run-only", A, ""),
            ("example", "library", "1.0", "b.jar", "hash-mismatch", A, B),
            ("example", "library", "1.0", "c.jar", "task-only", "", A),
            ("example", "library", "1.0", "z.jar", "dry-run-only", A, ""),
        ])

    def test_rejects_malformed_inventories(self):
        for content in [
            "", "wrong\theader\n", HEADER, HEADER + "\n",
            HEADER + "example\tlibrary\t1.0\ta.jar\n",
            HEADER + row("a.jar").rstrip("\n") + "\textra\n",
            HEADER + row(""), HEADER + row(" a.jar"),
            HEADER + row("a.jar", "not-a-hash"),
            HEADER + row("a.jar", "g" * 64),
            HEADER + '"unterminated\n',
        ]:
            with self.subTest(content=content), self.assertRaises((ValueError, csv.Error)):
                self.read(content)

    def test_accepts_quoted_identities_from_candidate_writer(self):
        expected = {
            ("example", "library", "1.0", "a\tb.jar"): A,
            ("example", "library", "1.0", "c\nd.jar"): B,
        }
        write_inventory(expected, self.path)
        self.assertEqual(read_inventory(self.path), expected)

    def test_rejects_duplicate_identity_even_with_different_hash(self):
        with self.assertRaisesRegex(ValueError, "duplicate artifact"):
            self.read(HEADER + row("a.jar") + row("a.jar", B))

    def test_cli_emits_tsv_and_unverified_warning(self):
        dry = self.path
        task = dry.with_name("task.tsv")
        dry.write_text(HEADER + row("a.jar"), encoding="utf-8")
        task.write_text(HEADER + row("b.jar"), encoding="utf-8")
        stdout, stderr = io.StringIO(), io.StringIO()
        with patch.object(sys, "argv", ["compare", str(dry), str(task)]), \
                contextlib.redirect_stdout(stdout), contextlib.redirect_stderr(stderr):
            main()
        self.assertEqual(stdout.getvalue(),
                         "group\tmodule\tversion\tartifact\tstatus\t"
                         "unverified_dry_run_sha256\tunverified_task_sha256\n"
                         f"example\tlibrary\t1.0\ta.jar\tdry-run-only\t{A}\t\n"
                         f"example\tlibrary\t1.0\tb.jar\ttask-only\t\t{A}\n")
        self.assertIn("Hashes are unverified", stderr.getvalue())

    def test_cli_rejects_invalid_input_without_partial_report(self):
        self.path.write_text(HEADER + row("a.jar"), encoding="utf-8")
        invalid = self.path.with_name("invalid.tsv")
        invalid.write_text(HEADER + row("a.jar") * 2, encoding="utf-8")
        stdout, stderr = io.StringIO(), io.StringIO()
        with patch.object(sys, "argv", ["compare", str(self.path), str(invalid)]), \
                contextlib.redirect_stdout(stdout), contextlib.redirect_stderr(stderr), \
                self.assertRaises(SystemExit) as result:
            main()
        self.assertEqual(result.exception.code, 1)
        self.assertEqual(stdout.getvalue(), "")
        self.assertIn("duplicate artifact", stderr.getvalue())


if __name__ == "__main__":
    unittest.main()
