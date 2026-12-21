# 0004. Keep compatibility with older Musicolet imports

Accepted during [the legacy import review](https://github.com/matchalattewithbanana/Tempo/pull/245).

## Context

A listener may have only an older Musicolet backup. Removing the legacy reader
would block recovery of that listening history. The source application chose the
file format. Tempo cannot change how an existing archive was written.

## Decision

Keep the legacy format confined to reading user-selected Musicolet files.
Never use its encoding to create Tempo backups or store credentials. Treat
decoded content as untrusted. A recognized SQLite header identifies a candidate
database and provides no evidence of who created it.

[MusicoletArchiveReader](../../app/src/main/java/me/avinas/tempo/data/musicolet/MusicoletArchiveReader.kt)
recognizes the song log and period files. It constructs local filenames from
recognized fields so directory names supplied by the ZIP cannot choose the
destination. It limits ZIP processing to 4,000 entries and 1 GiB of expanded
data, including skipped entries. Each selected database has a 256 MiB limit.
Keep these checks in the streaming reader so they also apply before parsing.

## Consequences

Imported plays remain reconstructed history. Repeat imports of the same
evidence must reconstruct the same timestamps. When changing the reader, run
the [Musicolet tests](../../app/src/test/java/me/avinas/tempo/data/musicolet),
especially MusicoletArchiveReaderTest for path containment and skipped entries,
MusicoletCryptoTest for plain, legacy and invalid inputs, and
MusicoletImportPipelineTest for repeatable reconstruction. Revisit compatibility
if those protections can no longer be maintained.
