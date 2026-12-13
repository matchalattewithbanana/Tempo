import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from report_sbom_licenses import component_rows, main


class LicenseReportTest(unittest.TestCase):
    def test_spdx_expression_named_license_and_missing(self):
        rows = dict(component_rows([
            {"purl": "pkg:a", "licenses": [{"expression": "MIT OR Apache-2.0"}]},
            {"purl": "pkg:b", "licenses": [{"license": {"name": "Custom"}}]},
            {"purl": "pkg:c"},
        ]))
        self.assertEqual(rows, {
            "pkg:a": "MIT OR Apache-2.0", "pkg:b": "Custom", "pkg:c": "UNKNOWN"
        })

    def test_nested_components_are_included(self):
        self.assertEqual(list(component_rows([
            {"purl": "pkg:a", "components": [{"purl": "pkg:b"}]}
        ])), [("pkg:a", "UNKNOWN"), ("pkg:b", "UNKNOWN")])

    def test_invalid_or_empty_document_rejected(self):
        with TemporaryDirectory() as folder:
            source = Path(folder) / "bom.json"
            dest = Path(folder) / "licenses.tsv"
            for document in ({}, {"bomFormat": "CycloneDX", "components": []}):
                source.write_text(json.dumps(document), encoding="utf-8")
                with self.assertRaises(ValueError):
                    main(source, dest)

    def test_reports_declared_license_id(self):
        with TemporaryDirectory() as folder:
            source = Path(folder) / "bom.json"
            dest = Path(folder) / "licenses.tsv"
            source.write_text(json.dumps({"bomFormat": "CycloneDX", "components": [
                {"purl": "pkg:a", "licenses": [{"license": {"id": "MIT"}}]}
            ]}), encoding="utf-8")
            main(source, dest)
            self.assertEqual(dest.read_text(encoding="utf-8"),
                             "component\tdeclared_licenses\npkg:a\tMIT\n")


if __name__ == "__main__":
    unittest.main()
