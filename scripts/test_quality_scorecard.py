import tempfile
import unittest
from pathlib import Path

from quality_scorecard import coverage


class TranslationInventoryTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.res = Path(directory.name)

    def write(self, directory, resources, name="strings.xml"):
        target = self.res / directory / name
        target.parent.mkdir(exist_ok=True)
        target.write_text(f"<resources>{resources}</resources>", encoding="utf-8")

    def test_counts_translatable_keys_across_files_by_resource_type(self):
        self.write("values", """
            <string name="title">Tempo</string>
            <string translatable="false" name="protocol">v1</string>
            <plurals name="plays"><item quantity="other">%1$d plays</item></plurals>
            <color name="accent">#123456</color>
        """)
        self.write("values", '<string-array name="labels"/>', "arrays.xml")
        self.write("values", '<string-array name="certificates"/>', "font_certs.xml")
        self.write("values-fr", '<string name="plays">Lectures</string>')
        self.write("values-fr", '<string name="title">Tempo</string>', "titles.xml")
        self.assertEqual(list(coverage(self.res)), [
            ("fr", 3, [("plurals", "plays"), ("string-array", "labels")])
        ])

    def test_locale_rows_are_sorted_and_keep_region_and_script_variants(self):
        for suffix in ("", "-car", "-night", "-v31", "-pt-rBR", "-b+sr+Latn", "-de"):
            self.write(f"values{suffix}", '<string name="action">OK</string>')
        self.assertEqual(list(coverage(self.res)), [
            ("b+sr+Latn", 1, []), ("de", 1, []), ("pt-rBR", 1, [])
        ])

    def test_missing_defaults_cannot_report_full_coverage(self):
        self.write("values-de", '<string name="title">Tempo</string>')
        with self.assertRaisesRegex(ValueError, "No default resources"):
            list(coverage(self.res))
