import unittest

from changelog import notes


class ChangelogTest(unittest.TestCase):
    def test_breaking_changes_take_priority_and_keep_commit_identity(self):
        result = notes([
            ("1111111111", "fix(auth): handle cancellation", ""),
            ("2222222222", "feat(sync)!: update pairing", ""),
            ("3333333333", "fix: handle cancellation", "Details\nBREAKING CHANGE: old format"),
            ("4444444444", "Keep legacy history", ""),
        ])
        self.assertEqual(result, """## Breaking changes

- update pairing (`2222222222`)
- handle cancellation (`3333333333`)

## Fixes

- handle cancellation (`1111111111`)

## Other changes

- Keep legacy history (`4444444444`)""")

    def test_empty_range(self):
        self.assertEqual(notes([]), "")
