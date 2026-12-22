package me.avinas.tempo.data.importexport

import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import kotlinx.coroutines.runBlocking
import me.avinas.tempo.data.local.entities.Album
import me.avinas.tempo.data.local.entities.Artist
import me.avinas.tempo.data.local.entities.ArtistRole
import me.avinas.tempo.data.local.entities.ListeningEvent
import me.avinas.tempo.data.local.entities.ScrobbleArchive
import me.avinas.tempo.data.local.entities.Track
import me.avinas.tempo.data.local.entities.TrackArtist
import me.avinas.tempo.data.local.entities.UserPreferences
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * Round-trip integrity tests for the streaming backup codec — the format that
 * carries a user's entire listening history across devices and reinstalls.
 *
 * The wire contract under test:
 *  - every bounded table survives write→read byte-for-byte (structural equality),
 *  - the two unbounded tables (listening events, scrobble archive) stream through
 *    the [TempoExportJsonCodec.StreamHandlers] row by row without loss,
 *  - documents written by NEWER app versions (higher version field, unknown
 *    top-level fields) parse gracefully instead of failing the restore,
 *  - truncated/corrupt documents fail loudly instead of yielding partial data
 *    that a restore would silently apply.
 */
class TempoExportJsonCodecRoundTripTest {

    private val moshi = buildImportExportMoshi()
    private val codec = TempoExportJsonCodec(moshi)

    private fun sampleShell() = TempoExportData(
        appVersion = "4.8.4",
        schemaVersion = 52,
        userName = "Avinash",
        userProfileImagePath = null,
        appearance =
        """{"settings":"{\"version\":2,\"tone\":\"LIGHT\"}","looks":{"Night":"{\"version\":2,\"tone\":\"DARK\"}"}}""",
        tracks = listOf(
            Track(
                id = 1,
                title = "Song A",
                artist = "Artist One",
                album = "Album X",
                duration = 200_000L,
                albumArtUrl = "https://example.com/a.jpg",
                spotifyId = "sp1",
                musicbrainzId = null
            ),
            Track(
                id = 2, title = "Song B", artist = "Artist Two", album = null,
                duration = null, albumArtUrl = null,
                spotifyId = null, youtubeId = "yt2", musicbrainzId = "mb2"
            )
        ),
        artists = listOf(
            Artist(
                name = "Artist One",
                imageUrl = null,
                genres = listOf("jazz"),
                musicbrainzId = null,
                spotifyId = null
            ),
            Artist(
                name = "Artist Two",
                imageUrl = "file:///data/art.jpg",
                genres = emptyList(),
                musicbrainzId = "mb-artist",
                spotifyId = "sp-artist"
            )
        ),
        albums = listOf(
            Album(id = 5, title = "Album X", artistId = 1, releaseYear = 2020, artworkUrl = null)
        ),
        trackArtists = listOf(
            TrackArtist(trackId = 1, artistId = 1),
            TrackArtist(trackId = 1, artistId = 2, role = ArtistRole.FEATURED, creditOrder = 1)
        ),
        userPreferences = UserPreferences(theme = "dark", lastfmUsername = "avinash"),
        localImageManifest = mapOf("img_0_art.jpg" to "file:///data/art.jpg"),
        hotlinkedUrls = listOf("https://example.com/a.jpg")
    )

    private fun event(page: Int, index: Int) = ListeningEvent(
        id = (page * 10 + index).toLong(),
        track_id = 1L,
        timestamp = 1_700_000_000_000L + page * 100_000L + index,
        playDuration = 180_000L,
        completionPercentage = 95,
        source = "com.spotify.music",
        endTimestamp = 1_700_000_180_000L
    )

    private fun archiveRow(page: Int, index: Int) = ScrobbleArchive(
        id = (page * 10 + index).toLong(),
        trackHash = "hash-$page-$index",
        trackTitle = "Archived $page-$index",
        artistName = "Old Artist",
        artistNameNormalized = "old artist",
        timestampsBlob = ByteArray(8) { it.toByte() },
        playCount = page * 10 + index,
        firstScrobble = 1_600_000_000_000L,
        lastScrobble = 1_650_000_000_000L,
        importId = 7L
    )

    /** Writes a full document: shell + 2 pages of events (17 rows) + 1 page of archive (3 rows). */
    private suspend fun writeDocument(shell: TempoExportData = sampleShell()): Buffer {
        var eventPage = 0
        var archivePage = 0
        val buffer = Buffer()
        val writer = JsonWriter.of(buffer)
        codec.write(
            writer = writer,
            shell = shell,
            eventPages = {
                when (eventPage++) {
                    0 -> List(10) { event(0, it) }
                    1 -> List(7) { event(1, it) }
                    else -> null
                }
            },
            archivePages = {
                when (archivePage++) {
                    0 -> List(3) { archiveRow(0, it) }
                    else -> null
                }
            }
        )
        writer.close()
        return buffer
    }

    @Test
    fun `full backup retains explicit null release overrides and v9 refuses them`() = runBlocking {
        val full = sampleShell().let { shell ->
            shell.copy(
                albums = shell.albums.map {
                    it.copy(
                        releaseYear = null,
                        releaseYearManuallySet = true,
                        releaseTypeManuallySet = true
                    )
                }
            )
        }
        assertTrue(
            runCatching {
                writeDocument(BackupExportFormat.UPSTREAM_V9.prepare(full))
            }.isFailure
        )
        val decoded = codec.read(
            JsonReader.of(writeDocument(full)),
            TempoExportJsonCodec.StreamHandlers()
        )
        assertEquals(full.albums, decoded.albums)
    }

    @Test
    fun `manual track and artist choices round trip including empty values`() = runBlocking {
        val base = sampleShell()
        val full = base.copy(
            tracks = base.tracks.map { it.copy(duration = null, durationManuallySet = true) },
            artists = base.artists.map {
                it.copy(
                    genres = emptyList(),
                    country = null,
                    genresManuallySet = true,
                    countryManuallySet = true,
                    artistTypeManuallySet = true
                )
            }
        )
        val decoded = codec.read(
            JsonReader.of(writeDocument(full)),
            TempoExportJsonCodec.StreamHandlers()
        )
        assertEquals(full.tracks, decoded.tracks)
        assertEquals(full.artists, decoded.artists)
        assertTrue(runCatching { writeDocument(full.copy(version = 13)) }.isFailure)
        assertTrue(
            runCatching {
                writeDocument(BackupExportFormat.UPSTREAM_V9.prepare(full))
            }.isFailure
        )
    }

    @Test
    fun `album aliases round trip and reject compatibility exports`() = runBlocking {
        val alias = me.avinas.tempo.data.local.entities.AlbumAlias(1, "Old Title", 5, "old-release")
        val full = sampleShell().copy(albumAliases = listOf(alias))
        val decoded = codec.read(
            JsonReader.of(writeDocument(full)),
            TempoExportJsonCodec.StreamHandlers()
        )
        assertEquals(listOf(alias), decoded.albumAliases)
        assertTrue(runCatching { writeDocument(full.copy(version = 12)) }.isFailure)
        assertTrue(
            runCatching {
                writeDocument(BackupExportFormat.UPSTREAM_V9.prepare(full))
            }.isFailure
        )
        val older = codec.read(
            JsonReader.of(writeDocument(sampleShell().copy(version = 12))),
            TempoExportJsonCodec.StreamHandlers()
        )
        assertTrue(older.albumAliases.isEmpty())
    }

    @Test
    fun `lossless archive backup requires version eleven`() = runBlocking {
        val timestamps = listOf(1000L, 1500L)
        val blob = me.avinas.tempo.data.local.ArchiveTimestampCodec.compress(timestamps)
        val row = archiveRow(0, 1).copy(
            timestampsBlob = blob,
            playCount = 2,
            firstScrobble = 1000L,
            lastScrobble = 1500L
        )
        suspend fun encode(version: Int): Buffer {
            val buffer = Buffer()
            var sent = false
            JsonWriter.of(buffer).use { writer ->
                codec.write(
                    writer,
                    sampleShell().copy(version = version),
                    eventPages = { null },
                    archivePages = { if (sent) null else listOf(row).also { sent = true } }
                )
            }
            return buffer
        }
        assertTrue(runCatching { encode(9) }.isFailure)
        assertTrue(runCatching { encode(10) }.isFailure)
        val restored = mutableListOf<ScrobbleArchive>()
        val shell = codec.read(
            JsonReader.of(encode(11)),
            TempoExportJsonCodec.StreamHandlers(onScrobbleArchiveRow = { restored.add(it) })
        )
        assertEquals(11, shell.version)
        assertEquals(row, restored.single())
    }

    @Test
    fun `upstream export writes v9 without appearance and preserves streamed rows`() = runBlocking {
        val full = sampleShell()
        assertEquals(14, BackupExportFormat.FULL.prepare(full).version)
        assertEquals(full, BackupExportFormat.FULL.prepare(full))

        val document = writeDocument(BackupExportFormat.UPSTREAM_V9.prepare(full))
        assertTrue(!document.clone().readUtf8().contains("\"appearance\":"))
        val events = mutableListOf<ListeningEvent>()
        val archive = mutableListOf<ScrobbleArchive>()
        val decoded = codec.read(
            JsonReader.of(document),
            TempoExportJsonCodec.StreamHandlers(
                onListeningEvent = { events.add(it) },
                onScrobbleArchiveRow = { archive.add(it) }
            )
        )

        assertEquals(full.copy(version = 9, appearance = null), decoded)
        assertEquals(List(10) { event(0, it) } + List(7) { event(1, it) }, events)
        assertEquals(List(3) { archiveRow(0, it).trackHash }, archive.map { it.trackHash })
    }

    @Test
    fun `round trip preserves bounded tables and streamed rows`() = runBlocking {
        val expectedShell = sampleShell()
        val events = mutableListOf<ListeningEvent>()
        val archive = mutableListOf<ScrobbleArchive>()

        val data = codec.read(
            JsonReader.of(writeDocument()),
            TempoExportJsonCodec.StreamHandlers(
                onListeningEvent = { events.add(it) },
                onScrobbleArchiveRow = { archive.add(it) }
            )
        )

        assertEquals(expectedShell.tracks, data.tracks)
        assertEquals(expectedShell.artists, data.artists)
        assertEquals(expectedShell.albums, data.albums)
        assertEquals(expectedShell.trackArtists, data.trackArtists)
        assertEquals(expectedShell.userPreferences, data.userPreferences)
        assertEquals(expectedShell.appearance, data.appearance)
        assertEquals(expectedShell.localImageManifest, data.localImageManifest)
        assertEquals(expectedShell.hotlinkedUrls, data.hotlinkedUrls)

        // Streamed rows arrive complete and in order.
        assertEquals(17, events.size)
        assertEquals(event(0, 0), events.first())
        assertEquals(event(1, 6), events.last())

        assertEquals(3, archive.size)
        assertEquals("hash-0-0", archive.first().trackHash)
        assertEquals("hash-0-2", archive.last().trackHash)
        assertTrue(
            "timestamps blob must survive the round trip byte-for-byte",
            archive.last().timestampsBlob.contentEquals(archiveRow(0, 2).timestampsBlob)
        )

        // The shell never materializes the unbounded tables.
        assertTrue(data.listeningEvents.isEmpty())
        assertTrue(data.scrobbleArchive.isEmpty())
    }

    @Test
    fun `manual album decisions survive backup including explicit absence`() = runBlocking {
        val shell = sampleShell().let {
            it.copy(
                tracks = it.tracks.map { track ->
                    track.copy(albumManuallySet = true)
                }
            )
        }
        val decoded = codec.read(
            JsonReader.of(writeDocument(shell)),
            TempoExportJsonCodec.StreamHandlers()
        )
        assertEquals(shell.tracks, decoded.tracks)
        assertTrue(decoded.tracks.all { it.albumManuallySet })
        assertEquals(null, decoded.tracks.last().album)
    }

    @Test
    fun `legacy track without membership flag defaults to automatic management`() {
        val track = moshi.adapter(Track::class.java).fromJson(
            """{"id":1,"title":"Old Song","artist":"Artist","album":"Album","duration":null,"albumArtUrl":null,"spotifyId":null,"musicbrainzId":null}"""
        )
        assertEquals("Album", track?.album)
        assertEquals(false, track?.albumManuallySet)
    }

    @Test
    fun `document from a newer app version parses with unknown fields skipped`() = runBlocking {
        val raw = writeDocument().readUtf8()
        val mutated = raw.replaceFirst(
            "\"version\":${TempoExportData.CURRENT_VERSION}",
            "\"version\":${TempoExportData.CURRENT_VERSION + 3}," +
                "\"someFutureField\":{\"nested\":[1,2]}"
        )
        assertTrue("mutation target not found in serialized document", mutated != raw)

        val events = mutableListOf<ListeningEvent>()
        val data = codec.read(
            JsonReader.of(Buffer().writeUtf8(mutated)),
            TempoExportJsonCodec.StreamHandlers(onListeningEvent = { events.add(it) })
        )

        assertEquals(TempoExportData.CURRENT_VERSION + 3, data.version)
        assertEquals(2, data.tracks.size)
        assertEquals(17, events.size)
    }

    @Test
    fun `truncated document fails loudly instead of yielding partial data`() {
        val raw = runBlocking { writeDocument().readUtf8() }
        val truncated = raw.substring(0, raw.length / 2)

        try {
            runBlocking {
                codec.read(
                    JsonReader.of(Buffer().writeUtf8(truncated)),
                    TempoExportJsonCodec.StreamHandlers()
                )
            }
        } catch (expected: Exception) {
            return
        }
        fail("Reading a truncated backup document must throw, not return partial data")
    }

    @Test
    fun `null handlers skip streamed arrays so the shell alone can be inspected`() = runBlocking {
        val data = codec.read(
            JsonReader.of(writeDocument()),
            TempoExportJsonCodec.StreamHandlers()
        )
        assertEquals(2, data.tracks.size)
        assertTrue(data.listeningEvents.isEmpty())
        assertTrue(data.scrobbleArchive.isEmpty())
    }

    @Test
    fun `legacy and malformed appearance fields preserve the library data`() = runBlocking {
        for (document in listOf(
            """{"version":9,"userName":"Listener"}""",
            """{"version":10,"appearance":{"settings":false},"userName":"Listener"}"""
        )) {
            val data = codec.read(
                JsonReader.of(Buffer().writeUtf8(document)),
                TempoExportJsonCodec.StreamHandlers()
            )
            assertEquals("Listener", data.userName)
            assertEquals(null, data.appearance)
        }
    }

    @Test
    fun `legacy double-wrapped hotlinkedUrls arrays are flattened on read`() = runBlocking {
        // Backups from older versions nested URLs as [["a", "b"], ["c"]] instead of flat strings.
        val legacy = """
            {"version":${TempoExportData.CURRENT_VERSION},
             "hotlinkedUrls":[["https://a.jpg","https://b.jpg"],["https://c.jpg"]]}
        """.trimIndent().replace(System.lineSeparator(), "")
        val data = codec.read(
            JsonReader.of(Buffer().writeUtf8(legacy)),
            TempoExportJsonCodec.StreamHandlers()
        )
        assertEquals(
            listOf("https://a.jpg", "https://b.jpg", "https://c.jpg"),
            data.hotlinkedUrls
        )
    }

    @Test
    fun `flat and null hotlinkedUrls still parse after the legacy fix`() = runBlocking {
        val flat =
            """{"version":${TempoExportData.CURRENT_VERSION},"hotlinkedUrls":["https://a.jpg"]}"""
        val flatData = codec.read(
            JsonReader.of(Buffer().writeUtf8(flat)),
            TempoExportJsonCodec.StreamHandlers()
        )
        assertEquals(listOf("https://a.jpg"), flatData.hotlinkedUrls)

        val nullUrls = """{"version":${TempoExportData.CURRENT_VERSION},"hotlinkedUrls":null}"""
        val nullData = codec.read(
            JsonReader.of(Buffer().writeUtf8(nullUrls)),
            TempoExportJsonCodec.StreamHandlers()
        )
        assertTrue(nullData.hotlinkedUrls.isEmpty())
    }

    @Test fun `version twelve streams evidence with its owning event and rejects lossy export`() =
        runBlocking {
            val original = event(1, 2)
            val observation = BackupListeningObservation(
                2,
                "fm.last.import",
                original.timestamp,
                0,
                null,
                null
            )
            suspend fun encode(version: Int): Buffer {
                val buffer = Buffer()
                var emitted = false
                JsonWriter.of(buffer).use { writer ->
                    codec.write(
                        writer,
                        sampleShell().copy(version = version),
                        eventPages = {
                            if (emitted) null else listOf(original).also { emitted = true }
                        },
                        archivePages = { null },
                        observationPage = { ids ->
                            assertEquals(listOf(original.id), ids)
                            mapOf(original.id to listOf(observation))
                        }
                    )
                }
                return buffer
            }
            assertTrue(runCatching { encode(9) }.isFailure)
            assertTrue(runCatching { encode(11) }.isFailure)
            val decoded = mutableListOf<Pair<ListeningEvent, List<BackupListeningObservation>>>()
            val shell = codec.read(
                JsonReader.of(encode(12)),
                TempoExportJsonCodec.StreamHandlers(onListeningEventWithEvidence = {
                        event,
                        evidence
                    ->
                    decoded.add(event to evidence)
                })
            )
            assertEquals(12, shell.version)
            assertEquals(listOf(original to listOf(observation)), decoded)
            assertTrue(
                runCatching {
                    codec.read(
                        JsonReader.of(encode(12)),
                        TempoExportJsonCodec.StreamHandlers(onListeningEvent = {
                        })
                    )
                }.isFailure
            )
        }

    @Test
    fun `full backup round trips provenance alongside legacy plays`() = runBlocking {
        val legacy = event(1, 1)
        val tracked = event(1, 2).copy(
            trackingCapturePath = "media_session",
            trackingDurationMethod = "elapsed_playback",
            trackingConfidence = "player_reported"
        )
        val buffer = Buffer()
        var emitted = false
        JsonWriter.of(buffer).use { writer ->
            codec.write(
                writer = writer,
                shell = sampleShell(),
                eventPages = {
                    if (emitted) null else listOf(legacy, tracked).also { emitted = true }
                },
                archivePages = { null }
            )
        }

        val actual = mutableListOf<ListeningEvent>()
        codec.read(
            JsonReader.of(buffer),
            TempoExportJsonCodec.StreamHandlers(onListeningEvent = { actual.add(it) })
        )

        assertEquals(listOf(legacy, tracked), actual)
    }

    @Test fun `legacy rows are delivered with empty evidence to the new handler`() = runBlocking {
        val events = mutableListOf<ListeningEvent>()
        codec.read(
            JsonReader.of(writeDocument(sampleShell().copy(version = 11))),
            TempoExportJsonCodec.StreamHandlers(onListeningEventWithEvidence = {
                    event,
                    observations
                ->
                assertTrue(observations.isEmpty())
                events.add(event)
            })
        )
        assertEquals(17, events.size)
    }
}
