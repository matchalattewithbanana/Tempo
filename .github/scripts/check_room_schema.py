"""Check the Room export after compilation, before a publishable build."""
import json
from pathlib import Path
import re
import subprocess
import sys

SCHEMAS = Path('app/schemas/me.avinas.tempo.data.local.AppDatabase')
SOURCE = Path('app/src/main/java/me/avinas/tempo/data/local/AppDatabase.kt')


def check(root):
    source = (root / SOURCE).read_text(encoding='utf-8')
    annotation = re.search(r'\bversion\s*=\s*(\d+)\s*,', source)
    constant = re.search(r'\bconst val VERSION\s*=\s*(\d+)\b', source)
    if not annotation or not constant or annotation[1] != constant[1]:
        raise ValueError('Room annotation and VERSION constant must agree')
    version = int(constant[1])
    path = SCHEMAS / f'{version}.json'
    export = root / path
    if not export.is_file():
        raise ValueError(f'Missing compiler export: {path}')
    database = json.loads(export.read_text(encoding='utf-8'))['database']
    if database['version'] != version or not database.get('identityHash') or not database.get('entities'):
        raise ValueError(f'Invalid compiler export: {path}')
    # Check HEAD rather than the staging index: an uncommitted schema is not
    # part of the source revision being published, even if it has been staged.
    result = subprocess.run(['git', 'show', f'HEAD:{path.as_posix()}'], cwd=root,
                            capture_output=True, check=False)
    if result.returncode or result.stdout != export.read_bytes():
        raise ValueError(f'Generated {path} differs from HEAD; review and commit the compiler export')
    status = subprocess.check_output(['git', 'status', '--porcelain', '--untracked-files=all', '--', 'app/schemas'], cwd=root, text=True)
    if status.strip():
        raise ValueError('Unexpected changes in Room schema exports:\n' + status)
    return version


if __name__ == '__main__':
    try:
        print(f'Room schema {check(Path.cwd())} matches HEAD')
    except (ValueError, OSError, KeyError, subprocess.CalledProcessError) as exc:
        print(f'Room schema check failed: {exc}', file=sys.stderr)
        sys.exit(1)
