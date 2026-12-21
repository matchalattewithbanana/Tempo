# Import Lab baseline

The first fixtures characterize current parsing behavior. All names and plays
are synthetic. Real account exports, credentials, and device identifiers do
not belong in the repository.

| Provider | Current baseline | Fixture status |
| --- | --- | --- |
| Apple Music | Legacy and recent CSV activity and daily aggregate detection | CSV fixtures with reviewed expected rows |
| Spotify | UTC timestamp conversion across supported precisions | Seeded timestamp test |
| Deezer | Workbook columns, date systems, and malformed row counts | Workbooks built by the tests |
| YouTube Music | Archive recognition and subtitle roles | Mixed Takeout JSON and expected rows |
| Last.fm | Archive page selection, cursor behavior, and reported counts | In-memory cases |
| Musicolet | Backup member accounting, deterministic reconstruction | Generated fixture archives and databases |
| Extension | Streamed row limits and record validation | Seeded record tests |

The Apple Music fixtures live under
`app/src/test/resources/import-lab/apple-music`. The golden columns retain
timestamps, source durations, offset, and playback classification separately.
A blank means the input field is absent. A classified row is distinct from a
committed event. These tests characterize the CSV reader and cannot establish
import idempotency or count parity after database reconciliation.

The YouTube Music fixture is passed through the real Takeout ZIP parser.
It preserves both classic and newer subtitle layouts in one member.

Run `./gradlew :app:testDebugUnitTest --tests '*AppleMusicFixtureTest'` in CI.
Only update a golden after reviewing the before and after rows against the
provider's source data and documenting the reason. Provider-wide goldens and a
baseline measurement of row accounting are still open.
