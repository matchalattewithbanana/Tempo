"""Exercise the actual selector against commits in an isolated temporary repo."""

import os
from pathlib import Path
import subprocess
import tempfile
import unittest


SCRIPT = Path(__file__).resolve().with_name("sbom_required.sh")


class SbomRequiredTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.repo = Path(self.temp.name) / "repo"
        self.repo.mkdir()
        self.output = Path(self.temp.name) / "output"
        self.git("init", "-q")
        self.git("config", "user.email", "test@example.invalid")
        self.git("config", "user.name", "CI test")
        self.git("commit", "--allow-empty", "-qm", "base")
        self.base = self.git("rev-parse", "HEAD").strip()

    def git(self, *args):
        return subprocess.check_output(
            ["git", *args], cwd=self.repo, text=True, stderr=subprocess.DEVNULL
        )

    def select(self, event="pull_request", base=None):
        self.output.write_text("")
        result = subprocess.run(
            ["bash", str(SCRIPT)],
            cwd=self.repo,
            env={
                **os.environ,
                "EVENT": event,
                "PR_BASE": self.base if base is None else base,
                "GITHUB_OUTPUT": str(self.output),
            },
            capture_output=True,
            text=True,
        )
        return result, self.output.read_text().strip()

    def change(self, path):
        self.git("reset", "--hard", self.base)
        file = self.repo / path
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text("fixture")
        self.git("add", "--", path)
        self.git("commit", "-qm", "change")

    def test_paths(self):
        required = (
            "settings.gradle.kts",
            "build.gradle",
            "gradle.properties",
            "app/build.gradle.kts",
            "gradle/libs.versions.toml",
            "gradle/wrapper/gradle-wrapper.properties",
            "gradlew",
            "app/gradle.lockfile",
            "build-logic/dependencies.lockfile",
            "package.json",
            "browser-extension/package-lock.json",
            "browser-extension/.npmrc",
            ".github/workflows/supply-chain.yml",
            ".github/scripts/report_sbom_licenses.py",
            ".github/scripts/sbom_required.sh",
            ".github/scripts/test_sbom_required.py",
            "config/quality/sbom.init.gradle",
        )
        unrelated = (
            "README.md",
            "app/src/main/java/Foo.kt",
            "browser-extension/src/app.ts",
            "app/src/main/res/drawable/foo.xml",
        )
        for expected, paths in ((True, required), (False, unrelated)):
            for path in paths:
                with self.subTest(path=path):
                    self.change(path)
                    result, output = self.select()
                    self.assertEqual(result.returncode, 0, result.stderr)
                    self.assertEqual(output, f"required={str(expected).lower()}")

    def test_deleted_and_renamed_paths(self):
        (self.repo / "package-lock.json").write_text("fixture")
        (self.repo / "notes.txt").write_text("notes")
        self.git("add", ".")
        self.git("commit", "-qm", "seed paths")
        self.base = self.git("rev-parse", "HEAD").strip()
        cases = (
            (("rm", "package-lock.json"), "true"),
            (("mv", "package-lock.json", "lock.txt"), "true"),
            (("mv", "notes.txt", "gradle.properties"), "true"),
            (("mv", "notes.txt", "other.txt"), "false"),
        )
        for operation, expected in cases:
            with self.subTest(operation=operation):
                self.git("reset", "--hard", self.base)
                self.git(*operation)
                self.git("commit", "-qm", "move or delete")
                result, output = self.select()
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertEqual(output, f"required={expected}")

    def test_non_pr_triggers(self):
        for event in ("push", "schedule", "workflow_dispatch"):
            with self.subTest(event=event):
                result, output = self.select(event, base="")
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertEqual(output, "required=true")

    def test_merge_group_uses_combined_base_range(self):
        for path, expected in (("app/build.gradle.kts", "true"), ("README.md", "false")):
            with self.subTest(path=path):
                self.change(path)
                result, output = self.select("merge_group")
                self.assertEqual(result.returncode, 0, result.stderr)
                self.assertEqual(output, f"required={expected}")
        result, output = self.select("merge_group", base="invalid-ref")
        self.assertNotEqual(result.returncode, 0)
        self.assertEqual(output, "")

    def test_invalid_base_fails_closed(self):
        result, output = self.select(base="invalid-ref")
        self.assertNotEqual(result.returncode, 0)
        self.assertEqual(output, "")


if __name__ == "__main__":
    unittest.main()
