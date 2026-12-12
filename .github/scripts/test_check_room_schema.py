import json
from pathlib import Path
import subprocess
import tempfile
import unittest
from check_room_schema import check, SCHEMAS, SOURCE


class RoomSchemaCheckTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.git('init', '-q')
        self.git('config', 'user.email', 'fixture@example.invalid')
        self.git('config', 'user.name', 'Fixture')
        self.source = self.root / SOURCE
        self.source.parent.mkdir(parents=True)
        self.source.write_text('@Database(version = 59, exportSchema = true)\nconst val VERSION = 59\n')
        self.export = self.root / SCHEMAS / '59.json'
        self.export.parent.mkdir(parents=True)
        self.export.write_text(json.dumps({'database': {'version': 59, 'identityHash': 'fixture', 'entities': [{}]}}))
        self.git('add', '.')
        self.git('commit', '-qm', 'fixture')

    def git(self, *args):
        subprocess.run(['git', *args], cwd=self.root, check=True, capture_output=True)

    def test_committed_export(self):
        self.assertEqual(59, check(self.root))

    def test_missing_export(self):
        self.export.unlink()
        with self.assertRaisesRegex(ValueError, 'Missing'):
            check(self.root)

    def test_changed_export(self):
        self.export.write_text(self.export.read_text() + '\n')
        with self.assertRaisesRegex(ValueError, 'differs from HEAD'):
            check(self.root)

    def test_staged_export(self):
        self.export.write_text(self.export.read_text() + '\n')
        self.git('add', '.')
        with self.assertRaisesRegex(ValueError, 'differs from HEAD'):
            check(self.root)

    def test_version_disagreement(self):
        self.source.write_text(self.source.read_text().replace('VERSION = 59', 'VERSION = 58'))
        with self.assertRaisesRegex(ValueError, 'must agree'):
            check(self.root)

    def test_other_schema_changed(self):
        (self.export.parent / '58.json').write_text('{}')
        with self.assertRaisesRegex(ValueError, 'Unexpected changes'):
            check(self.root)

    def test_new_uncommitted_export(self):
        self.git('rm', str(self.export.relative_to(self.root)))
        self.git('commit', '-qm', 'remove export')
        self.export.parent.mkdir(parents=True, exist_ok=True)
        self.export.write_text(json.dumps({'database': {'version': 59, 'identityHash': 'fixture', 'entities': [{}]}}))
        with self.assertRaisesRegex(ValueError, 'differs from HEAD'):
            check(self.root)


if __name__ == '__main__':
    unittest.main()
